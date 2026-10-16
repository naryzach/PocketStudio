package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.data.backup.BackupException
import com.naryzach.pocketstudio.data.backup.PinnedTls
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** A NAS with a self-signed certificate: the user may pin that one certificate, and nothing else is trusted. */
class PinnedTlsTest {
    private val held = HeldCertificate.Builder().commonName("localhost").addSubjectAlternativeName("localhost").build()
    private val server = MockWebServer()

    @Before
    fun start() {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(held).build().sslSocketFactory(), false)
        server.enqueue(MockResponse().setBody("hello"))
        server.start()
    }

    @After
    fun stop() = server.shutdown()

    private fun address() = "https://localhost:${server.port}/"

    private fun client(pinned: String): OkHttpClient =
        OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).apply { PinnedTls.apply(this, pinned) }.build()

    private fun get(client: OkHttpClient): String =
        client.newCall(Request.Builder().url(address()).build()).execute().use { it.body!!.string() }

    @Test
    fun lookingAtTheCertificateReportsItsFingerprint_andSendsNothing() = runBlocking {
        val seen = PinnedTls.fetchFingerprint(address())
        assertEquals(PinnedTls.fingerprint(held.certificate), seen)
        // the connection was refused before any request could be made, so the server never saw one
        assertEquals(0, server.requestCount)
    }

    @Test
    fun anAddressWithoutHttpsHasNoCertificateToLookAt() = runBlocking {
        try {
            PinnedTls.fetchFingerprint("http://localhost:${server.port}/")
            fail("expected an error")
        } catch (e: BackupException) {
            assertTrue(e.message, e.message!!.contains("HTTPS"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun anAddressNobodyAnswersIsReportedAsUnreachable() = runBlocking {
        val port = server.port
        server.shutdown()
        try {
            PinnedTls.fetchFingerprint("https://localhost:$port/")
            fail("expected an error")
        } catch (e: BackupException) {
            assertTrue(e.message, e.message!!.startsWith("Couldn't reach"))
        }
    }

    @Test
    fun theCertificateTheUserApprovedIsTrusted() {
        assertEquals("hello", get(client(PinnedTls.fingerprint(held.certificate))))
    }

    @Test
    fun anyOtherCertificateIsStillRefused() {
        val other = HeldCertificate.Builder().commonName("other").build()
        try {
            get(client(PinnedTls.fingerprint(other.certificate)))
            fail("a certificate that was not approved must not be trusted")
        } catch (e: SSLException) {
            // refused, as it should be
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun withNothingPinnedASelfSignedCertificateIsRefused() {
        try {
            get(client(""))
            fail("a self-signed certificate must be refused when none is pinned")
        } catch (e: SSLException) {
            // refused, as it should be
        }
        assertEquals(0, server.requestCount)
    }
}
