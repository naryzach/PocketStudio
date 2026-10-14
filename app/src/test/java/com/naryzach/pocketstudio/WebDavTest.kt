package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.data.backup.BackupException
import com.naryzach.pocketstudio.data.backup.WebDavDestination
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebDavTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer().also { it.start() } }
    @After fun stop() { server.shutdown() }

    private fun dest() = WebDavDestination(server.url("/dav/").toString(), "ryan", "s3cret", "PocketStudio")

    private val listing = """<?xml version="1.0"?>
        <D:multistatus xmlns:D="DAV:">
          <D:response><D:href>/dav/PocketStudio/audio/</D:href><D:propstat><D:prop><D:resourcetype><D:collection/></D:resourcetype></D:prop></D:propstat></D:response>
          <D:response><D:href>/dav/PocketStudio/audio/a%20take%20%281%29.wav</D:href><D:propstat><D:prop>
            <D:getcontentlength>1152044</D:getcontentlength><D:getlastmodified>Tue, 13 Oct 2026 20:15:00 GMT</D:getlastmodified><D:resourcetype/></D:prop></D:propstat></D:response>
          <D:response><D:href>/dav/PocketStudio/audio/c%2B%2B.wav</D:href><D:propstat><D:prop><D:getcontentlength>10</D:getcontentlength></D:prop></D:propstat></D:response>
          <D:response><D:href>/dav/PocketStudio/audio/.pocketstudio-write-test</D:href><D:propstat><D:prop><D:getcontentlength>2</D:getcontentlength></D:prop></D:propstat></D:response>
        </D:multistatus>"""

    @Test
    fun listingKeepsFilesWithTheirSizesAndSkipsFoldersAndTheProbeFile() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(207).setBody(listing))
        val files = dest().list("audio")

        assertEquals(listOf("a take (1).wav", "c++.wav"), files.map { it.name })
        assertEquals(1152044L, files[0].size)
        assertTrue("a modified time was read", files[0].modifiedAt > 0)
        val req = server.takeRequest()
        assertEquals("PROPFIND", req.method)
        assertEquals("/dav/PocketStudio/audio/", req.path)
        assertEquals("1", req.getHeader("Depth"))
        assertNotNull(req.getHeader("Authorization"))
    }

    @Test
    fun anEmptyOrMissingFolderListsAsEmptyInsteadOfFailing() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertTrue(dest().list("audio").isEmpty())
    }

    @Test
    fun uploadingCreatesTheFoldersOnceThenReusesThem() = runBlocking {
        val file = tmp.newFile("take.wav").apply { writeBytes(ByteArray(2048) { it.toByte() }) }
        val d = dest()
        // first upload: two folders (PocketStudio, PocketStudio/audio) then the file
        repeat(3) { server.enqueue(MockResponse().setResponseCode(201)) }
        d.upload("audio", "take.wav", file, "audio/x-wav")
        assertEquals("MKCOL /dav/PocketStudio/", server.takeRequest().let { "${it.method} ${it.path}" })
        assertEquals("MKCOL /dav/PocketStudio/audio/", server.takeRequest().let { "${it.method} ${it.path}" })
        val put = server.takeRequest()
        assertEquals("PUT /dav/PocketStudio/audio/take.wav", "${put.method} ${put.path}")
        assertEquals(2048L, put.bodySize)

        // second upload to the same folder: straight to the PUT
        server.enqueue(MockResponse().setResponseCode(204))
        d.upload("audio", "take2.wav", file, "audio/x-wav")
        assertEquals("PUT /dav/PocketStudio/audio/take2.wav", server.takeRequest().let { "${it.method} ${it.path}" })
    }

    @Test
    fun aFolderThatAlreadyExistsIsNotAnError() = runBlocking {
        val file = tmp.newFile("t.json").apply { writeText("{}") }
        server.enqueue(MockResponse().setResponseCode(405)) // MKCOL on an existing collection
        server.enqueue(MockResponse().setResponseCode(405))
        server.enqueue(MockResponse().setResponseCode(201))
        dest().upload("library", "library-1.json", file, "application/json")
        assertEquals(3, server.requestCount)
    }

    @Test
    fun downloadingWritesTheBytesToTheTarget() = runBlocking {
        val payload = ByteArray(5000) { (it % 251).toByte() }
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(payload)))
        val target = tmp.newFile("down.wav")
        dest().download("audio", "a take.wav", target)
        assertTrue(payload.contentEquals(target.readBytes()))
        assertEquals("/dav/PocketStudio/audio/a%20take.wav", server.takeRequest().path)
    }

    @Test
    fun aWrongPasswordIsReportedAsAnAuthenticationProblem() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        try {
            dest().list("audio")
            fail("expected an exception")
        } catch (e: BackupException) {
            assertEquals(BackupException.Kind.AUTH, e.kind)
            assertTrue(e.message!!.contains("password", ignoreCase = true))
        }
    }

    @Test
    fun theConnectionTestWritesAndRemovesAProbeFile() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(207).setBody("<d:multistatus xmlns:d=\"DAV:\"/>")) // PROPFIND on the server root
        server.enqueue(MockResponse().setResponseCode(201)) // MKCOL PocketStudio
        server.enqueue(MockResponse().setResponseCode(201)) // PUT probe
        server.enqueue(MockResponse().setResponseCode(204)) // DELETE probe
        val message = dest().test()
        assertTrue(message.contains("can write"))
        val methods = generateSequence { server.takeRequest(100, java.util.concurrent.TimeUnit.MILLISECONDS) }.map { it.method }.toList()
        assertTrue(methods.contains("PUT"))
        assertTrue(methods.contains("DELETE"))
        assertFalse(methods.isEmpty())
    }

    @Test
    fun anAddressWithoutAProtocolGetsHttps() {
        assertEquals("https", WebDavDestination.normalize("nas.local:5006/dav").scheme)
        assertEquals("http", WebDavDestination.normalize("http://192.168.1.5:5005/").scheme)
    }
}
