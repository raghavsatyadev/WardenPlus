package io.github.raghavsatyadev.wardenplus

import org.json.JSONArray
import org.json.JSONObject

/** Android Settings namespaces covered by WRITE_SECURE_SETTINGS. */
enum class SettingTable { GLOBAL, SECURE }

/**
 * One custom system setting override: applied while a watched app is open,
 * then restored to the exact pre-session value captured in [Snapshot].
 */
data class CustomSettingRule(
    val table: SettingTable,
    val key: String,
    val label: String,
    val valueOnLaunch: String,
) {
    val id: String get() = "${table.name}:$key"
}

object CustomSettingPresets {
    val all: List<CustomSettingRule> = listOf(
        CustomSettingRule(
            table = SettingTable.GLOBAL,
            key = "stay_on_while_plugged_in",
            label = "Stay awake off",
            valueOnLaunch = "0",
        ),
        CustomSettingRule(
            table = SettingTable.GLOBAL,
            key = "verifier_verify_adb_installs",
            label = "Verify ADB installs on",
            valueOnLaunch = "1",
        ),
        CustomSettingRule(
            table = SettingTable.GLOBAL,
            key = "animator_duration_scale",
            label = "Animator scale 1x",
            valueOnLaunch = "1",
        ),
        CustomSettingRule(
            table = SettingTable.GLOBAL,
            key = "transition_animation_scale",
            label = "Transition scale 1x",
            valueOnLaunch = "1",
        ),
    )

    fun encodeRules(rules: List<CustomSettingRule>): String {
        val arr = JSONArray()
        for (r in rules) {
            arr.put(
                JSONObject()
                    .put("table", r.table.name)
                    .put("key", r.key)
                    .put("label", r.label)
                    .put("val", r.valueOnLaunch),
            )
        }
        return arr.toString()
    }

    fun decodeRules(raw: String?): List<CustomSettingRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                runCatching {
                    val o = arr.getJSONObject(i)
                    CustomSettingRule(
                        table = SettingTable.valueOf(o.getString("table")),
                        key = o.getString("key").trim(),
                        label = o.optString("label").ifBlank { o.getString("key") },
                        valueOnLaunch = o.getString("val"),
                    )
                }.getOrNull()
            }.filter { it.key.isNotEmpty() }.distinctBy { it.id }
        }.getOrDefault(emptyList())
    }

    fun encodeOriginals(map: Map<String, String?>): String {
        val o = JSONObject()
        for ((k, v) in map) {
            o.put(k, v ?: JSONObject.NULL)
        }
        return o.toString()
    }

    fun decodeOriginals(raw: String?): Map<String, String?>? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val out = linkedMapOf<String, String?>()
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = if (o.isNull(k)) null else o.getString(k)
            }
            out
        }.getOrNull()
    }
}
