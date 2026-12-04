package dev.ysd.genshinplan.data

import org.json.JSONObject

/** 界面文案，来自 assets 下的 locales 语言包，与网页端共用同一份。 */
class Localizer(private val messages: JSONObject, val lang: String) {

    fun t(key: String, vars: Map<String, String> = emptyMap()): String {
        // 文案可以带 {name} 占位符，替换为运行时参数；找不到 key 时原样返回，便于定位缺项。
        val raw = resolve(key) ?: return key
        if (vars.isEmpty()) return raw
        var out = raw
        for ((name, value) in vars) out = out.replace("{$name}", value)
        return out
    }

    /** 按点号路径逐层取文案；路径不存在或最终不是字符串时返回 null。 */
    private fun resolve(key: String): String? {
        var node: Any? = messages
        for (part in key.split('.')) {
            val obj = node as? JSONObject ?: return null
            if (!obj.has(part)) return null
            node = obj.opt(part)
        }
        return node as? String
    }

    companion object {
        const val ZH = "zh-CN"
        const val EN = "en-US"
        val SUPPORTED = listOf(ZH, EN)

        fun load(assets: android.content.res.AssetManager, lang: String): Localizer {
            // 语言包与 data 一样由 syncWebAssets 复制进 APK；缺失或损坏时回退中文。
            val requested = if (SUPPORTED.contains(lang)) lang else ZH
            for (name in listOf(requested, ZH).distinct()) {
                try {
                    val text = assets.open("locales/$name.json").bufferedReader().use { it.readText() }
                    val messages = JSONObject(text)
                    if (messages.length() > 0) return Localizer(messages, name)
                } catch (error: Exception) {
                    // 继续尝试中文包；两个都失败时由调用方显示加载错误。
                }
            }
            throw IllegalStateException("Missing locale assets: $requested")
        }
    }
}
