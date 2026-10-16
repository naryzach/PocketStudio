package com.naryzach.pocketstudio.data.backup

import android.annotation.SuppressLint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.internal.tls.OkHostnameVerifier
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * NAS boxes commonly use self-signed certificates. Rather than switching certificate checks off, the user can pin ONE
 * specific certificate (by SHA-256 fingerprint) that they've looked at and approved; any other invalid certificate is still rejected.
 */
object PinnedTls {
    fun fingerprint(cert: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

    private fun systemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    @SuppressLint("CustomX509TrustManager") // checks with the system's own trust manager first; the pin only adds one certificate the user approved
    fun apply(builder: OkHttpClient.Builder, pinnedSha256: String) {
        if (pinnedSha256.isBlank()) return
        val system = systemTrustManager()
        val manager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = system.checkClientTrusted(chain, authType)
            override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                try {
                    system.checkServerTrusted(chain, authType)
                } catch (e: CertificateException) {
                    val leaf = chain.firstOrNull()
                    if (leaf == null || !fingerprint(leaf).equals(pinnedSha256, ignoreCase = true)) throw e
                }
            }
        }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(manager), null) }
        builder.sslSocketFactory(context.socketFactory, manager)
        builder.hostnameVerifier { host, session ->
            OkHostnameVerifier.verify(host, session) ||
                (session.peerCertificates.firstOrNull() as? X509Certificate)?.let { fingerprint(it).equals(pinnedSha256, ignoreCase = true) } == true
        }
    }

    /**
     * Connects to [url] and reports the server's leaf certificate fingerprint so the user can decide whether to trust it.
     *
     * Nothing is trusted and nothing is sent: the handshake is started, the certificate the server presents is written down, and it is
     * then refused, so the connection ends before any request, credential or data could cross it.
     */
    @SuppressLint("CustomX509TrustManager") // trusts nothing: it only writes the certificate down and then refuses it
    suspend fun fetchFingerprint(url: String): String = withContext(Dispatchers.IO) {
        if (!url.trim().startsWith("https", ignoreCase = true)) throw BackupException("That address isn't using HTTPS, so there is no certificate to trust.")
        var leaf: X509Certificate? = null
        val looker = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = throw CertificateException("Not used.")
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                leaf = chain.firstOrNull()
                throw CertificateException("Only looking at the certificate, not trusting it.")
            }
        }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(looker), null) }
        val client = OkHttpClient.Builder()
            .sslSocketFactory(context.socketFactory, looker)
            .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS)
            .build()
        val failure = try {
            client.newCall(Request.Builder().url(url.trim()).head().build()).execute().close()
            null
        } catch (e: Exception) {
            e // expected: the certificate is refused on purpose
        }
        val seen = leaf ?: throw BackupException("Couldn't reach that address to look at its certificate" + (failure?.message?.let { ": $it" } ?: "."))
        fingerprint(seen)
    }
}
