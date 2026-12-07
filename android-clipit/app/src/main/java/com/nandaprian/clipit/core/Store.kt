package com.nandaprian.clipit.core

import android.content.Context
import android.os.Build
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.util.UUID

data class TrustedPeer(val id: String, val name: String, val platform: String, val pub: String)

/** This device's identity + paired devices, in SharedPreferences. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("clipit", Context.MODE_PRIVATE)

    val id: String
    val name: String
    val privateKey: ECPrivateKey
    val publicB64: String

    init {
        val savedPriv = prefs.getString("priv", null)
        val savedPub = prefs.getString("pub", null)
        if (savedPriv != null && savedPub != null && prefs.contains("id")) {
            id = prefs.getString("id", null)!!
            privateKey = Crypto.privateFromBytes(Crypto.unb64(savedPriv))
            publicB64 = savedPub
        } else {
            val kp = Crypto.generate()
            id = UUID.randomUUID().toString().lowercase()
            privateKey = kp.private as ECPrivateKey
            publicB64 = Crypto.b64(Crypto.encodePublic(kp.public as ECPublicKey))
            prefs.edit()
                .putString("id", id)
                .putString("priv", Crypto.b64(Crypto.privateToBytes(privateKey)))
                .putString("pub", publicB64)
                .apply()
        }
        name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}"
    }

    @Synchronized
    fun trusted(): List<TrustedPeer> {
        val arr = JSONArray(prefs.getString("trusted", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            TrustedPeer(o.getString("id"), o.getString("name"), o.getString("platform"), o.getString("pub"))
        }
    }

    /** Trusted only if both the id and the public key match what we paired with. */
    fun isTrusted(peerId: String, pub: String) = trusted().any { it.id == peerId && it.pub == pub }

    @Synchronized
    fun addTrusted(peer: TrustedPeer) = save(trusted().filter { it.id != peer.id } + peer)

    @Synchronized
    fun removeTrusted(peerId: String) = save(trusted().filter { it.id != peerId })

    private fun save(list: List<TrustedPeer>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("platform", it.platform).put("pub", it.pub))
        }
        prefs.edit().putString("trusted", arr.toString()).apply()
    }
}
