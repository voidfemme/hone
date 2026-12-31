package dev.voidfemme.hone.core.link

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

/** What the tablet shows to prove it is itself: a key made on it, which never leaves it. Nobody else vouches for it, so a computer keeps its [pin] from when they were paired. */
class Papers(private val key: PrivateKey, private val cert: X509Certificate) {
    /** The fingerprint of its key, as curl takes it. */
    val pin = "sha256//" + Base64.getEncoder().encodeToString(sha256(cert.publicKey.encoded))

    fun tls(): SSLContext {
        val none = CharArray(0)
        val store = KeyStore.getInstance("PKCS12").apply { load(null, none); setKeyEntry("hone", key, none, arrayOf(cert)) }
        val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(store, none) }
        return SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
    }

    companion object {
        fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)
        fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun random(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }

        /** The ones kept in [dir], or new ones. */
        fun of(dir: File): Papers {
            val k = File(dir, "key"); val c = File(dir, "cert")
            if (k.isFile && c.isFile) runCatching {
                return Papers(KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(k.readBytes())), read(c.readBytes()))
            }
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
            val der = certificate(pair.public.encoded) { m -> Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(m); sign() } }
            dir.mkdirs(); k.writeBytes(pair.private.encoded); c.writeBytes(der)
            return Papers(pair.private, read(der))
        }
        private fun read(der: ByteArray) = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate

        // Android has nothing to make a certificate with outside its key store, whose keys some tablets can't use for TLS: it is written out here
        private fun der(tag: Int, vararg parts: ByteArray): ByteArray {
            val body = parts.fold(ByteArray(0)) { a, b -> a + b }; val out = ByteArrayOutputStream()
            out.write(tag)
            if (body.size < 128) out.write(body.size) else { val n = BigInteger.valueOf(body.size.toLong()).toByteArray().dropWhile { it == 0.toByte() }.toByteArray(); out.write(0x80 or n.size); out.write(n) }
            out.write(body); return out.toByteArray()
        }
        private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
        private fun certificate(publicKey: ByteArray, sign: (ByteArray) -> ByteArray): ByteArray {
            val algorithm = der(0x30, der(0x06, hex("2a8648ce3d040302")))   // ecdsa-with-SHA256
            val name = der(0x30, der(0x31, der(0x30, der(0x06, hex("550403")), der(0x0c, "Hone".toByteArray()))))
            val valid = der(0x30, der(0x17, "200101000000Z".toByteArray()), der(0x18, "21200101000000Z".toByteArray()))
            val body = der(0x30, der(0xa0, der(0x02, byteArrayOf(2))), der(0x02, byteArrayOf(1) + random(8)), algorithm, name, valid, name, publicKey)
            return der(0x30, body, algorithm, der(0x03, byteArrayOf(0), sign(body)))
        }
    }
}
