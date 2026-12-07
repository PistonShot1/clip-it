package com.nandaprian.clipit.core

import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPrivateKeySpec
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Protocol v1 crypto (see PROTOCOL.md): P-256 ECDH -> HKDF-SHA256 -> AES-256-GCM,
 * plus the 6-digit pairing code. Only uses java.security / javax.crypto, so it runs
 * on Android 8+ and in plain JVM unit tests.
 */
object Crypto {
    private val AAD = "clipit-v1".toByteArray()
    private val HKDF_INFO = "clipit-v1-session".toByteArray()
    private val random = SecureRandom()

    private val params: ECParameterSpec by lazy {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        (kpg.generateKeyPair().public as ECPublicKey).params
    }

    fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)

    fun generate(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), random)
        return kpg.generateKeyPair()
    }

    /** Raw 32-byte private scalar (what we persist). */
    fun privateToBytes(key: ECPrivateKey): ByteArray = fixed32(key.s)

    fun privateFromBytes(bytes: ByteArray): ECPrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, bytes), params)) as ECPrivateKey

    /** Uncompressed SEC1: 0x04 || X || Y (65 bytes). */
    fun encodePublic(key: ECPublicKey): ByteArray =
        byteArrayOf(0x04) + fixed32(key.w.affineX) + fixed32(key.w.affineY)

    fun decodePublic(bytes: ByteArray): ECPublicKey {
        require(bytes.size == 65 && bytes[0] == 0x04.toByte()) { "expected uncompressed P-256 point" }
        val x = BigInteger(1, bytes.copyOfRange(1, 33))
        val y = BigInteger(1, bytes.copyOfRange(33, 65))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), params)) as ECPublicKey
    }

    fun deriveKey(myPriv: ECPrivateKey, myId: String, peerId: String, peerPubB64: String): ByteArray {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(myPriv)
        ka.doPhase(decodePublic(unb64(peerPubB64)), true)
        val shared = ka.generateSecret()
        val (lo, hi) = if (myId < peerId) myId to peerId else peerId to myId
        return hkdf(shared, "$lo|$hi".toByteArray(), HKDF_INFO, 32)
    }

    fun pairingCode(myId: String, myPubB64: String, peerId: String, peerPubB64: String): String {
        val (a, b) = if (myId < peerId) myPubB64 to peerPubB64 else peerPubB64 to myPubB64
        val h = MessageDigest.getInstance("SHA-256").digest(unb64(a) + unb64(b))
        val n = ((h[0].toLong() and 0xff) shl 24) or ((h[1].toLong() and 0xff) shl 16) or
            ((h[2].toLong() and 0xff) shl 8) or (h[3].toLong() and 0xff)
        return "%06d".format(n % 1_000_000)
    }

    /** Returns (nonceB64, ciphertextWithTagB64). */
    fun seal(key: ByteArray, plaintext: ByteArray): Pair<String, String> {
        val nonce = ByteArray(12).also { random.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(AAD)
        return b64(nonce) to b64(c.doFinal(plaintext))
    }

    fun open(key: ByteArray, nonceB64: String, ctB64: String): ByteArray {
        val nonce = unb64(nonceB64)
        require(nonce.size == 12) { "bad nonce" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        c.updateAAD(AAD)
        return c.doFinal(unb64(ctB64))
    }

    // ---------- helpers ----------

    private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, len: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val out = ByteArray(len)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < len) {
            mac.update(t); mac.update(info); mac.update(counter.toByte())
            t = mac.doFinal()
            val n = minOf(t.size, len - pos)
            System.arraycopy(t, 0, out, pos, n)
            pos += n; counter++
        }
        return out
    }

    private fun fixed32(v: BigInteger): ByteArray {
        val raw = v.toByteArray()
        return when {
            raw.size == 32 -> raw
            raw.size > 32 -> raw.copyOfRange(raw.size - 32, raw.size) // strip sign byte
            else -> ByteArray(32 - raw.size) + raw
        }
    }
}
