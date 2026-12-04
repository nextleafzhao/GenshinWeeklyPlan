package dev.ysd.genshinplan.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** 已选角色的本地存档，结构与网页端一致：{"version":1,"characters":[...]}。 */
class SelectionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("genshin-weekly-plan", Context.MODE_PRIVATE)

    data class Result(val characters: List<String>, val restored: Boolean, val repaired: Boolean)

    fun load(validKeys: Set<String>): Result {
        // 目录为空通常意味着数据加载失败，此时不要用空集合清洗存档。
        if (validKeys.isEmpty()) return Result(emptyList(), false, false)
        val raw = try {
            prefs.getString(KEY, null)
        } catch (error: Exception) {
            return Result(emptyList(), false, true)
        } ?: return Result(emptyList(), false, false)

        val parsed = try {
            JSONObject(raw)
        } catch (error: Exception) {
            clear()
            return Result(emptyList(), false, true)
        }

        if (parsed.optInt("version", -1) != SCHEMA_VERSION) {
            // 版本不匹配直接清空，避免旧结构被反序列化成脏数据。
            clear()
            return Result(emptyList(), false, true)
        }

        val array = parsed.optJSONArray("characters")
        if (array == null) {
            clear()
            return Result(emptyList(), false, true)
        }

        val kept = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        var dropped = 0
        // 去重并剔除数据里已不存在的角色；有丢弃时回写修复后的列表。
        for (index in 0 until array.length()) {
            val key = array.opt(index)
            if (key !is String) {
                dropped++
                continue
            }
            if (!seen.add(key) || !validKeys.contains(key)) {
                dropped++
                continue
            }
            kept.add(key)
        }

        if (dropped > 0) save(kept)
        return Result(kept, kept.isNotEmpty(), dropped > 0)
    }

    /** 只存角色 key，不存完整数据；版本号用于以后升级存档结构。 */
    fun save(characters: List<String>) {
        val payload = JSONObject().apply {
            put("version", SCHEMA_VERSION)
            put("characters", JSONArray(characters))
        }
        // 存储不可用时保持内存态，不让一次写盘失败打断选角。
        try {
            prefs.edit().putString(KEY, payload.toString()).apply()
        } catch (error: Exception) {
            // 忽略写盘失败；内存中的选择仍然继续使用。
        }
    }

    fun clear() {
        try {
            prefs.edit().remove(KEY).apply()
        } catch (error: Exception) {
            // 清理失败时下次启动仍会重新校验存档。
        }
    }

    companion object {
        private const val KEY = "selection"
        private const val SCHEMA_VERSION = 1
    }
}
