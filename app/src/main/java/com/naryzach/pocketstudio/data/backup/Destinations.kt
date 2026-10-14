package com.naryzach.pocketstudio.data.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.xml.parsers.DocumentBuilderFactory

class RemoteFile(val name: String, val size: Long, val modifiedAt: Long)

class BackupException(
    message: String,
    val kind: Kind = Kind.OTHER,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Kind { AUTH, NOT_FOUND, CERTIFICATE, NETWORK, OTHER }
}

/**
 * Somewhere the library can be copied to and read back from. The layout is the same everywhere:
 * `audio/<take file>` for the recordings and `library/library-<time>.json` for the lyrics, notes, markers and so on.
 */
interface SyncDestination {
    /** Short human description, e.g. the folder name or server host. */
    val description: String

    /** Verifies the destination works (reachable, credentials ok, writable). Returns a friendly detail line. */
    suspend fun test(): String

    /** The files directly inside [dir] ("audio" or "library"); empty when it doesn't exist yet. */
    suspend fun list(dir: String): List<RemoteFile>
    suspend fun upload(dir: String, name: String, file: File, mime: String)
    suspend fun download(dir: String, name: String, target: File)
    suspend fun delete(dir: String, name: String)
}

/**
 * WebDAV: works with Synology (WebDAV Server package), QNAP, TrueNAS, Unraid, OpenMediaVault,
 * Nextcloud / ownCloud (`https://host/remote.php/dav/files/USER/`), and any other WebDAV share.
 */
class WebDavDestination(
    baseUrl: String,
    private val user: String,
    private val password: String,
    private val folder: String,
    trustedCertSha256: String = "",
    client: OkHttpClient? = null,
) : SyncDestination {

    private val base: HttpUrl = normalize(baseUrl)
    override val description: String get() = base.host + (if (folderSegments().isEmpty()) "" else "/" + folderSegments().joinToString("/"))

    private val http: OkHttpClient = client ?: OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .apply { PinnedTls.apply(this, trustedCertSha256) }
        .build()

    private val ensured = HashSet<String>()

    private fun segments(path: String) = path.split('/').map { it.trim() }.filter { it.isNotEmpty() && it != "." && it != ".." }
    private fun folderSegments() = segments(folder)

    /** [base] + extra path segments; [directory] adds the trailing slash WebDAV collections want. */
    private fun urlFor(segs: List<String>, directory: Boolean): HttpUrl =
        base.newBuilder().apply {
            segs.forEach { addPathSegment(it) }
            if (directory) addPathSegment("")
        }.build()

    private fun dirUrl(dir: String) = urlFor(folderSegments() + segments(dir), directory = true)
    private fun fileUrl(dir: String, name: String) = urlFor(folderSegments() + segments(dir) + name, directory = false)

    private fun request(url: HttpUrl, method: String, body: RequestBody? = null, depth: String? = null): Request =
        Request.Builder().url(url)
            .header("Authorization", Credentials.basic(user, password, Charsets.UTF_8))
            .apply { depth?.let { header("Depth", it) } }
            .method(method, body)
            .build()

    private suspend fun <T> call(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: BackupException) {
            throw e
        } catch (e: UnknownHostException) {
            throw BackupException("Can't find the server \"${base.host}\". Check the address and that you're on the right network.", BackupException.Kind.NETWORK, e)
        } catch (e: ConnectException) {
            throw BackupException("Couldn't connect to ${base.host}:${base.port}. Is the WebDAV service running?", BackupException.Kind.NETWORK, e)
        } catch (e: SocketTimeoutException) {
            throw BackupException("The server took too long to respond.", BackupException.Kind.NETWORK, e)
        } catch (e: SSLException) {
            throw BackupException("The server's certificate isn't trusted (${e.message?.take(80)}).", BackupException.Kind.CERTIFICATE, e)
        } catch (e: IOException) {
            throw BackupException("Network error: ${e.message ?: e.javaClass.simpleName}", BackupException.Kind.NETWORK, e)
        }
    }

    private fun expect(response: Response, vararg ok: Int) {
        if (response.code in ok) return
        val kind: BackupException.Kind
        val message = when (response.code) {
            401 -> { kind = BackupException.Kind.AUTH; "The server rejected the username or password." }
            403 -> { kind = BackupException.Kind.AUTH; "Access denied. Does this user have write permission on that folder?" }
            404 -> { kind = BackupException.Kind.NOT_FOUND; "That path wasn't found on the server. Check the URL." }
            405 -> { kind = BackupException.Kind.OTHER; "The server doesn't allow that WebDAV operation here (405). Is this a WebDAV address?" }
            409 -> { kind = BackupException.Kind.NOT_FOUND; "A parent folder is missing on the server (409)." }
            507 -> { kind = BackupException.Kind.OTHER; "The server is out of storage space." }
            else -> { kind = BackupException.Kind.OTHER; "The server answered ${response.code} ${response.message}." }
        }
        throw BackupException(message, kind)
    }

    /** Creates the backup folder and [dir] inside it (with their parents) if they don't exist yet. */
    private fun ensureDir(dir: String) {
        val all = folderSegments() + segments(dir)
        for (depth in 1..all.size) {
            val key = all.take(depth).joinToString("/")
            if (key in ensured) continue
            http.newCall(request(urlFor(all.take(depth), directory = true), "MKCOL")).execute().use { r ->
                // 201 created; 405 / 301 / 302 mean it already exists
                if (r.code !in listOf(200, 201, 204, 301, 302, 405)) expect(r)
            }
            ensured.add(key)
        }
    }

    override suspend fun test(): String = call {
        http.newCall(request(urlFor(emptyList(), directory = true), "PROPFIND", PROPFIND_BODY, depth = "0")).execute()
            .use { expect(it, 200, 207) }
        ensureDir("")
        val probe = fileUrl("", ".pocketstudio-write-test")
        http.newCall(request(probe, "PUT", "ok".toRequestBody("text/plain".toMediaType()))).execute().use { expect(it, 200, 201, 204) }
        http.newCall(request(probe, "DELETE")).execute().use { }
        "Connected to $description and can write there."
    }

    override suspend fun list(dir: String): List<RemoteFile> = call {
        http.newCall(request(dirUrl(dir), "PROPFIND", PROPFIND_BODY, depth = "1")).execute().use { r ->
            if (r.code == 404) emptyList()
            else {
                expect(r, 200, 207)
                parseMultiStatus(r.body?.string().orEmpty())
            }
        }
    }

    override suspend fun upload(dir: String, name: String, file: File, mime: String) {
        call {
            ensureDir(dir)
            http.newCall(request(fileUrl(dir, name), "PUT", file.asRequestBody(mime.toMediaType()))).execute()
                .use { expect(it, 200, 201, 204) }
        }
    }

    override suspend fun download(dir: String, name: String, target: File) {
        call {
            http.newCall(request(fileUrl(dir, name), "GET")).execute().use { r ->
                expect(r, 200)
                val body = r.body ?: throw BackupException("The server sent an empty response.")
                body.byteStream().use { src -> target.outputStream().use { src.copyTo(it) } }
            }
        }
    }

    override suspend fun delete(dir: String, name: String) {
        call { http.newCall(request(fileUrl(dir, name), "DELETE")).execute().use { expect(it, 200, 202, 204, 404) } }
    }

    internal fun parseMultiStatus(xml: String): List<RemoteFile> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        }
        val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
        val responses = doc.getElementsByTagNameNS("*", "response")
        val result = ArrayList<RemoteFile>()
        for (i in 0 until responses.length) {
            val el = responses.item(i) as? Element ?: continue
            val href = el.firstText("href") ?: continue
            if (el.getElementsByTagNameNS("*", "collection").length > 0) continue
            val name = java.net.URLDecoder.decode(href.trimEnd('/').substringAfterLast('/').replace("+", "%2B"), "UTF-8")
            if (name.isEmpty() || name.startsWith(".pocketstudio-")) continue
            val size = el.firstText("getcontentlength")?.trim()?.toLongOrNull() ?: 0L
            val modified = el.firstText("getlastmodified")?.let {
                runCatching { ZonedDateTime.parse(it.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
            } ?: 0L
            result.add(RemoteFile(name, size, modified))
        }
        return result
    }

    private fun Element.firstText(local: String): String? =
        getElementsByTagNameNS("*", local).item(0)?.textContent

    companion object {
        private val PROPFIND_BODY = (
            """<?xml version="1.0" encoding="utf-8"?>""" +
                """<d:propfind xmlns:d="DAV:"><d:prop><d:getcontentlength/><d:getlastmodified/><d:resourcetype/></d:prop></d:propfind>"""
            ).toRequestBody("application/xml".toMediaType())

        fun normalize(url: String): HttpUrl {
            val trimmed = url.trim().let { if (it.contains("://")) it else "https://$it" }
            val parsed = trimmed.toHttpUrlOrNull() ?: throw BackupException("That doesn't look like a valid server address.")
            // drop a trailing empty segment so folders can be appended cleanly
            return if (parsed.pathSegments.size > 1 && parsed.pathSegments.last().isEmpty())
                parsed.newBuilder().removePathSegment(parsed.pathSegments.lastIndex).build()
            else parsed
        }
    }
}

/**
 * Copies into any folder the user picked with the system file picker. Because Google Drive, Dropbox, OneDrive, Nextcloud,
 * and file-manager apps that mount SMB/NAS shares all expose themselves to that picker, this one destination covers
 * "cloud service" without the app needing any cloud-specific credentials.
 */
class FolderDestination(
    private val context: Context,
    private val treeUri: Uri,
    private val label: String,
) : SyncDestination {
    override val description: String get() = label.ifBlank { "Selected folder" }

    private fun root(): DocumentFile {
        val dir = DocumentFile.fromTreeUri(context, treeUri)
        if (dir == null || !dir.exists()) throw BackupException("The backup folder is no longer available. Pick it again.", BackupException.Kind.NOT_FOUND)
        if (!dir.canWrite()) throw BackupException("Pocket Studio no longer has permission to write to that folder. Pick it again.", BackupException.Kind.AUTH)
        return dir
    }

    private fun dir(path: String, create: Boolean): DocumentFile? {
        var current = root()
        for (segment in path.split('/').filter { it.isNotBlank() }) {
            val existing = current.findFile(segment)?.takeIf { it.isDirectory }
            current = existing ?: if (create) {
                current.createDirectory(segment) ?: throw BackupException("Couldn't create the folder \"$segment\" there.")
            } else return null
        }
        return current
    }

    override suspend fun test(): String = withContext(Dispatchers.IO) {
        val probe = root().createFile("application/octet-stream", ".pocketstudio-write-test")
            ?: throw BackupException("Couldn't create a file in that folder.")
        runCatching { probe.delete() }
        "Can write to \"$description\"."
    }

    override suspend fun list(dir: String): List<RemoteFile> = withContext(Dispatchers.IO) {
        dir(dir, create = false)?.listFiles().orEmpty()
            .filter { it.isFile && it.name?.startsWith(".pocketstudio-") == false }
            .map { RemoteFile(it.name!!, it.length(), it.lastModified()) }
    }

    override suspend fun upload(dir: String, name: String, file: File, mime: String) {
        withContext(Dispatchers.IO) {
            val folder = dir(dir, create = true)!!
            folder.findFile(name)?.delete()
            val doc = folder.createFile(mime, name) ?: throw BackupException("Couldn't create $name in that folder.")
            val out = context.contentResolver.openOutputStream(doc.uri, "w") ?: throw BackupException("Couldn't open $name for writing.")
            out.use { sink -> file.inputStream().use { it.copyTo(sink) } }
        }
    }

    override suspend fun download(dir: String, name: String, target: File) {
        withContext(Dispatchers.IO) {
            val doc = dir(dir, create = false)?.findFile(name) ?: throw BackupException("$name isn't in that folder.", BackupException.Kind.NOT_FOUND)
            val input = context.contentResolver.openInputStream(doc.uri) ?: throw BackupException("Couldn't open $name.")
            input.use { src -> target.outputStream().use { src.copyTo(it) } }
        }
    }

    override suspend fun delete(dir: String, name: String) {
        withContext(Dispatchers.IO) { dir(dir, create = false)?.findFile(name)?.delete() }
    }
}
