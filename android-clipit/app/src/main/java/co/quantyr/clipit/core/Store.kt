package co.quantyr.clipit.core

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.util.UUID

/** Connection log entries expire after a day. */
const val EVENT_TTL_MS = 24L * 60 * 60 * 1000

data class TrustedPeer(val id: String, val name: String, val platform: String, val pub: String)

/**
 * This device's identity + paired devices, in SharedPreferences. The private key is
 * stored encrypted with a Keystore key (see [KeyWrapper]), under "priv_wrapped".
 */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("clipit", Context.MODE_PRIVATE)

    val id: String
    val name: String
    val privateKey: ECPrivateKey
    val publicB64: String

    init {
        val loaded = loadIdentity()
        if (loaded != null) {
            id = loaded.first
            privateKey = loaded.second
            publicB64 = prefs.getString("pub", null)!!
        } else {
            val kp = Crypto.generate()
            id = UUID.randomUUID().toString().lowercase()
            privateKey = kp.private as ECPrivateKey
            publicB64 = Crypto.b64(Crypto.encodePublic(kp.public as ECPublicKey))
            prefs.edit()
                .putString("id", id)
                .putPrivateKey(Crypto.privateToBytes(privateKey))
                .putString("pub", publicB64)
                .remove("trusted") // pairings were made with the old key
                .apply()
        }
        name = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            ?.takeIf { it.isNotBlank() } ?: "${Build.MANUFACTURER} ${Build.MODEL}"
    }

    /** Returns (id, key), migrating a plaintext key from older versions; null if none usable. */
    private fun loadIdentity(): Pair<String, ECPrivateKey>? {
        val savedId = prefs.getString("id", null) ?: return null
        if (prefs.getString("pub", null) == null) return null

        prefs.getString("priv_wrapped", null)?.let { wrapped ->
            return try {
                savedId to Crypto.privateFromBytes(KeyWrapper.unwrap(Crypto.unb64(wrapped)))
            } catch (e: Exception) {
                // Keystore key gone (e.g. data restored to another device): start over.
                Log.w("ClipIt", "could not unwrap private key, creating a new identity", e)
                null
            }
        }

        // Older versions kept the raw key in "priv": encrypt it and drop the plaintext.
        val legacy = prefs.getString("priv", null) ?: return null
        val raw = Crypto.unb64(legacy)
        prefs.edit().putPrivateKey(raw).commit()
        return savedId to Crypto.privateFromBytes(raw)
    }

    /**
     * Stores the key encrypted under "priv_wrapped". If the Keystore fails (some
     * devices have broken implementations) it keeps the plaintext "priv" so the app
     * still works, and tries again on the next launch.
     */
    private fun android.content.SharedPreferences.Editor.putPrivateKey(raw: ByteArray) = apply {
        try {
            putString("priv_wrapped", Crypto.b64(KeyWrapper.wrap(raw)))
            remove("priv")
        } catch (e: Exception) {
            Log.w("ClipIt", "Keystore unavailable, keeping private key unencrypted", e)
            putString("priv", Crypto.b64(raw))
        }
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

    /** Known devices the user disconnected on purpose: not dialed, and refused if they dial us. */
    @Synchronized
    fun paused(): Set<String> = prefs.getStringSet("paused", emptySet())!!.toSet()

    @Synchronized
    fun setPaused(peerId: String, paused: Boolean) {
        val next = if (paused) paused() + peerId else paused() - peerId
        prefs.edit().putStringSet("paused", next).apply()
    }

    /** Connection log, kept for [EVENT_TTL_MS] so it survives the app being killed. */
    @Synchronized
    fun events(now: Long = System.currentTimeMillis()): List<HistoryItem> {
        val arr = runCatching { JSONArray(prefs.getString("events", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            HistoryItem("info", o.getString("text"), o.getString("device"), o.getLong("ts"))
        }.filter { now - it.ts < EVENT_TTL_MS }
    }

    @Synchronized
    fun saveEvents(list: List<HistoryItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("text", it.text).put("device", it.device).put("ts", it.ts)) }
        prefs.edit().putString("events", arr.toString()).apply()
    }

    /** Clips older than this many days are deleted. */
    var retentionDays: Int
        get() = Retention.clamp(prefs.getInt("retention_days", Retention.DEFAULT_DAYS))
        set(value) { prefs.edit().putInt("retention_days", Retention.clamp(value)).apply() }

    private fun save(list: List<TrustedPeer>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("platform", it.platform).put("pub", it.pub))
        }
        prefs.edit().putString("trusted", arr.toString()).apply()
    }
}
