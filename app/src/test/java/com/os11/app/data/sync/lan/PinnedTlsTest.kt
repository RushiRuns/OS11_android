package com.os11.app.data.sync.lan

import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate

class PinnedTlsTest {
    private val desktop = HeldCertificate.Builder().commonName("os11-desktop").build().certificate
    private val other = HeldCertificate.Builder().commonName("os11-desktop").build().certificate
    private val fingerprint = PinnedTls.fingerprintOf(desktop)

    private fun chain(vararg certs: X509Certificate) = arrayOf(*certs)

    @Test
    fun `the fingerprint is the sha-256 of the certificate as lowercase hex`() {
        val expected = MessageDigest.getInstance("SHA-256").digest(desktop.encoded).joinToString("") {
            "%02x".format(it)
        }
        assertEquals(expected, fingerprint)
        assertEquals(64, fingerprint.length)
    }

    @Test
    fun `exactly the pinned certificate is trusted`() {
        PinnedTrustManager(fingerprint).checkServerTrusted(chain(desktop), "RSA")
        PinnedTrustManager(fingerprint.uppercase()).checkServerTrusted(chain(desktop), "RSA")
        PinnedTrustManager(fingerprint.chunked(2).joinToString(":")).checkServerTrusted(chain(desktop), "RSA")
    }

    @Test
    fun `another certificate, even one with the same name, is refused`() {
        assertThrows(PinMismatchException::class.java) {
            PinnedTrustManager(fingerprint).checkServerTrusted(chain(other), "RSA")
        }
    }

    @Test
    fun `a chain is judged by its first certificate only, and an empty chain is refused`() {
        // The pinned certificate must be the one presented first; a pinned certificate hidden deeper does not count.
        assertThrows(PinMismatchException::class.java) {
            PinnedTrustManager(fingerprint).checkServerTrusted(chain(other, desktop), "RSA")
        }
        assertThrows(CertificateException::class.java) {
            PinnedTrustManager(fingerprint).checkServerTrusted(chain(), "RSA")
        }
        assertThrows(CertificateException::class.java) {
            PinnedTrustManager(fingerprint).checkServerTrusted(null, "RSA")
        }
    }

    @Test
    fun `no client certificates and no issuers are accepted`() {
        val trust = PinnedTrustManager(fingerprint)
        assertThrows(CertificateException::class.java) { trust.checkClientTrusted(chain(desktop), "RSA") }
        assertTrue(trust.acceptedIssuers.isEmpty())
    }

    @Test
    fun `a malformed fingerprint is refused up front`() {
        listOf("", "abcd", "zz".repeat(32), fingerprint.dropLast(2)).forEach {
            assertThrows(it, IllegalArgumentException::class.java) { PinnedTrustManager(it) }
        }
    }

    @Test
    fun `the client uses no proxy, no redirects and only modern tls`() {
        val client = PinnedTls.clientFor(fingerprint)
        assertEquals(java.net.Proxy.NO_PROXY, client.proxy)
        assertTrue(!client.followRedirects && !client.followSslRedirects && !client.retryOnConnectionFailure)
        assertTrue(client.connectionSpecs.all { it.isTls })
        assertEquals(20_000, client.pingIntervalMillis)
    }

    @Test
    fun `a computer that does not answer is given up on after 4 s, a slow one still gets 15 s to shake hands`() {
        val client = PinnedTls.clientFor(fingerprint)
        assertEquals("a dead address costs 4 s, not 10", 4_000, client.connectTimeoutMillis)
        assertEquals("connect, TLS and the upgrade together", 15_000, client.callTimeoutMillis)
        assertEquals(1_500, PinnedTls.clientFor(fingerprint, connectTimeoutMs = 1_500).connectTimeoutMillis)
    }

    @Test
    fun `the manifest allows no cleartext traffic and adds no network security exception`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(!manifest.contains("usesCleartextTraffic=\"true\""))
        assertTrue(!manifest.contains("networkSecurityConfig"))
        assertTrue(
            File("src/main/res/xml").listFiles().orEmpty().none {
                it.readText().contains("cleartextTrafficPermitted=\"true\"")
            },
        )
    }
}
