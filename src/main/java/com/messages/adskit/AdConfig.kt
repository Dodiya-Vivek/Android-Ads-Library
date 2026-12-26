package com.messages.adskit

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import org.json.JSONObject

/** Individual Remote Config values take precedence over the optional JSON bundle. */
internal object AdConfig {
    fun value(remote: FirebaseRemoteConfig, key: String): String? {
        val direct = remote.getValue(key)
        if (direct.source == FirebaseRemoteConfig.VALUE_SOURCE_REMOTE) return direct.asString()
        val bundle = remote.getValue("final_config")
        if (bundle.source != FirebaseRemoteConfig.VALUE_SOURCE_REMOTE) return null
        return runCatching {
            val raw = bundle.asString()
            require(raw.length <= 128 * 1024)
            val root = JSONObject(raw)
            val entries = root.optJSONObject("parameters") ?: root
            val entry = entries.opt(key)
            val value = if (entry is JSONObject) when {
                entry.has("raw") -> entry.opt("raw")
                entry.has("value") -> entry.opt("value")
                else -> entry.optJSONObject("defaultValue")?.opt("value")
            } else entry
            value?.takeUnless { it == JSONObject.NULL }?.toString()
        }.getOrNull()
    }
}
