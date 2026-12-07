package com.nandaprian.clipit

import com.nandaprian.clipit.core.ClipPayload
import com.nandaprian.clipit.core.Crypto
import com.nandaprian.clipit.core.Msg
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.interfaces.ECPublicKey

/** Same fixed vectors as tools/test_vectors.py and the Rust/Swift tests. */
class CryptoVectorsTest {
    private val aId = "11111111-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val bId = "22222222-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
    private val aPub = "BGD+1LolWp0xyWHrdMY1bWjASbiSO2H6bOZpYi5g8p+2eQP+EAi4vJmkGunpVii8ZPLxsgwtfp9Rd6PClNRGIpk="
    private val bPub = "BOJm3f3BJmjbMNTKPo93SUMsQWBE8tK4wQvz1AEq7/qKv6hkBKLp/+Z9R8WH73qXp/RWuGO00Cz8aSiXOrWxyzk="
    private val bPriv = hex("0f56db78ca460b055c500064824bed999a25aaf48ebb519ac201537b85479813")

    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun sessionKeyMatchesReference() {
        val key = Crypto.deriveKey(Crypto.privateFromBytes(bPriv), bId, aId, aPub)
        assertArrayEquals(hex("6ed41c176ac8601354432d50b000327f761213401b1e3c5629fbcda7c08c7285"), key)
    }

    @Test
    fun pairingCodeMatchesReference() {
        assertEquals("409611", Crypto.pairingCode(aId, aPub, bId, bPub))
        assertEquals("409611", Crypto.pairingCode(bId, bPub, aId, aPub))
    }

    @Test
    fun decryptsReferenceCiphertext() {
        val key = Crypto.deriveKey(Crypto.privateFromBytes(bPriv), bId, aId, aPub)
        val plain = Crypto.open(
            key, "AAECAwQFBgcICQoL",
            "mlaXO+G9MMkF+4C+Cp5MEYFwrQl+0/75Wwu0F73NlGQLHRhPCd5k3m4edg5Uhm4v+7M4Yw1Xk4kuIrNpYhLMbcrQCmwfONFtnyIAi9d1",
        )
        val payload = ClipPayload.parse(String(plain))!!
        assertEquals("hello from clip it", payload.text)
    }

    @Test
    fun publicKeyRoundTrips() {
        val kp = Crypto.generate()
        val enc = Crypto.encodePublic(kp.public as ECPublicKey)
        assertEquals(65, enc.size)
        assertArrayEquals(enc, Crypto.encodePublic(Crypto.decodePublic(enc)))
        assertArrayEquals(Crypto.unb64(bPub), Crypto.encodePublic(Crypto.decodePublic(Crypto.unb64(bPub))))
    }

    @Test
    fun sealOpenRoundTrip() {
        val a = Crypto.generate(); val b = Crypto.generate()
        val aPubB64 = Crypto.b64(Crypto.encodePublic(a.public as ECPublicKey))
        val bPubB64 = Crypto.b64(Crypto.encodePublic(b.public as ECPublicKey))
        val ka = Crypto.deriveKey(a.private as java.security.interfaces.ECPrivateKey, aId, bId, bPubB64)
        val kb = Crypto.deriveKey(b.private as java.security.interfaces.ECPrivateKey, bId, aId, aPubB64)
        assertArrayEquals(ka, kb)
        val (n, c) = Crypto.seal(ka, "hi".toByteArray())
        assertEquals("hi", String(Crypto.open(kb, n, c)))
    }

    @Test
    fun messagesParse() {
        val hello = Msg.parse("""{"type":"hello","v":1,"id":"x","name":"Mac","platform":"desktop","pub":"abc"}""")
        assertEquals(Msg.Hello("x", "Mac", "desktop", "abc"), hello)
        assertEquals(Msg.PairAccept, Msg.parse(Msg.PairAccept.toJson()))
        assertEquals(null, Msg.parse("""{"type":"nope"}"""))
    }
}
