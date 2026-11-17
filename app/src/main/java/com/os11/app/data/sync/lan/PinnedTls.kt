package com.os11.app.data.sync.lan

import com.os11.domain.logic.sync.DeviceAuth
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.net.Proxy
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/** The server's certificate is not the one whose fingerprint was in the pairing QR code. */
class PinMismatchException : CertificateException("The certificate is not the paired desktop's")

/**
 * Accepts exactly one certificate: the one whose SHA-256 fingerprint was in the pairing QR code (SYNC.md section 9).
 * It never consults the system trust store and never accepts a certificate chain on its own authority. Expiry is not
 * checked: the fingerprint says this is the very certificate the user scanned, and the phone's clock proves nothing
 * about it.
 */
internal class PinnedTrustManager(fingerprintHex: String) : X509TrustManager {
    private val expected: ByteArray = run {
        val hex = fingerprintHex.replace(":", "").lowercase()
        require(hex.length == FINGERPRINT_HEX_LENGTH && DeviceAuth.isHex(hex)) { "not a SHA-256 fingerprint" }
        DeviceAuth.fromHex(hex)
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?): Unit =
        throw CertificateException("This device does not accept client certificates")

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("The server sent no certificate")
        val actual = MessageDigest.getInstance("SHA-256").digest(leaf.encoded)
        if (!MessageDigest.isEqual(actual, expected)) throw PinMismatchException()
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    private companion object {
        const val FINGERPRINT_HEX_LENGTH = 64
    }
}

object PinnedTls {
    /**
     * How long the TCP connection to a desktop may take. A computer on the same Wi-Fi answers in milliseconds; one that
     * is asleep or off, or whose firewall drops the packets, never does, and every second here is a second of radio and
     * a second the Sync screen says "Syncing...". Seen on a phone: 10 s per address made a failed attempt take 19 s.
     */
    const val DEFAULT_CONNECT_TIMEOUT_MS = 4_000L
    const val DEFAULT_SETUP_TIMEOUT_MS = 15_000L

    /** Liveness: OkHttp pings the desktop and fails the socket if no pong comes back (every 20 s, SYNC.md 9). */
    private const val PING_SECONDS = 20L

    /** SHA-256 of the certificate's DER encoding as lowercase hex: the value the desktop puts in the QR code. */
    fun fingerprintOf(certificate: X509Certificate): String =
        DeviceAuth.toHex(MessageDigest.getInstance("SHA-256").digest(certificate.encoded))

    /**
     * A client for one paired desktop: TLS 1.2 or newer only, trusting just the pinned certificate, no proxy, no
     * redirects, no retry behind the caller's back. It is built per desktop and shared with nothing; the app's other
     * networking (there is none) and the system trust store are untouched. The host name is not checked because a
     * self-signed LAN certificate has no name worth checking: the pin is the identity.
     */
    fun clientFor(
        fingerprintHex: String,
        setupTimeoutMs: Long = DEFAULT_SETUP_TIMEOUT_MS,
        connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    ): OkHttpClient {
        val trust = PinnedTrustManager(fingerprintHex)
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), SecureRandom()) }
        return OkHttpClient.Builder()
            .sslSocketFactory(context.socketFactory, trust)
            .hostnameVerifier(HostnameVerifier { _, _ -> true })
            .connectionSpecs(listOf(ConnectionSpec.RESTRICTED_TLS))
            .protocols(listOf(Protocol.HTTP_1_1))
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
            // For a WebSocket the call timeout covers only the setup (connect, TLS handshake, upgrade), so a server
            // that accepts the connection and then says nothing cannot hang a sync attempt. After the upgrade the
            // pings below are what notice a dead peer.
            .callTimeout(setupTimeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(PING_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
