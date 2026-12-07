package com.nandaprian.clipit.core

import org.json.JSONObject

const val PROTOCOL_VERSION = 1
const val PORT = 47823
const val SERVICE_TYPE = "_clipit._tcp"
const val PLATFORM = "android"

/** Wire messages (see PROTOCOL.md). Encoded as JSON text frames. */
sealed class Msg {
    data class Hello(val id: String, val name: String, val platform: String, val pub: String) : Msg()
    data object PairAccept : Msg()
    data object PairReject : Msg()
    data class Clip(val nonce: String, val ct: String) : Msg()

    fun toJson(): String = when (this) {
        is Hello -> JSONObject().put("type", "hello").put("v", PROTOCOL_VERSION)
            .put("id", id).put("name", name).put("platform", platform).put("pub", pub)
        PairAccept -> JSONObject().put("type", "pair_accept")
        PairReject -> JSONObject().put("type", "pair_reject")
        is Clip -> JSONObject().put("type", "clip").put("nonce", nonce).put("ct", ct)
    }.toString()

    companion object {
        fun parse(text: String): Msg? = try {
            val o = JSONObject(text)
            when (o.getString("type")) {
                "hello" -> Hello(o.getString("id"), o.optString("name", "Unknown"), o.optString("platform", "?"), o.getString("pub"))
                "pair_accept" -> PairAccept
                "pair_reject" -> PairReject
                "clip" -> Clip(o.getString("nonce"), o.getString("ct"))
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}

data class ClipPayload(val id: String, val text: String, val ts: Long) {
    fun toJson(): String = JSONObject().put("id", id).put("text", text).put("ts", ts).toString()

    companion object {
        fun parse(json: String): ClipPayload? = try {
            val o = JSONObject(json)
            ClipPayload(o.getString("id"), o.getString("text"), o.optLong("ts"))
        } catch (_: Exception) {
            null
        }
    }
}
