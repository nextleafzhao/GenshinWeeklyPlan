package dev.ysd.genshinplan.data

import org.json.JSONObject

/** 双语字段，取 {zh, en} 结构。 */
data class Bilingual(val zh: String, val en: String) {
    /** 当前语言缺失时回退另一种语言，避免界面出现空名。 */
    fun pick(lang: String): String = if (lang.startsWith("en")) en.ifEmpty { zh } else zh.ifEmpty { en }
}

fun JSONObject.bilingual(name: String): Bilingual? {
    val node = optJSONObject(name) ?: return null
    val zh = node.optString("zh", "")
    if (zh.isEmpty()) return null
    return Bilingual(zh, node.optText("en"))
}

/** 取文本字段；JSON null 或缺失都返回空串，避免 org.json 把 null 读成 "null"。 */
internal fun JSONObject.optText(name: String): String =
    if (isNull(name)) "" else optString(name, "")

data class Character(
    val id: String,
    val key: String,
    val name: Bilingual,
    val element: String,
    val weaponType: String,
    val avatar: String,
    val regionSpecialty: Bilingual,
    val talentMaterial: Bilingual,
    val commonMaterial: Bilingual,
    val bossMaterial: Bilingual,
    val noteMaterial: Bilingual,
    val releaseDate: String,
) {
    val talentSeries: String get() = talentMaterial.zh

    /** 缺字段时返回缺失的字段名，供数据校验使用。 */
    val problems: List<String>
        get() = buildList {
            if (id.isEmpty()) add("id")
            if (key.isEmpty()) add("key")
            if (name.zh.isEmpty()) add("name")
            if (element.isEmpty()) add("element")
            if (weaponType.isEmpty()) add("weaponType")
            if (avatar.isEmpty()) add("avatar")
            if (regionSpecialty.zh.isEmpty()) add("regionSpecialty")
            if (talentMaterial.zh.isEmpty()) add("talentMaterial")
            if (commonMaterial.zh.isEmpty()) add("commonMaterial")
            if (bossMaterial.zh.isEmpty()) add("bossMaterial")
            if (noteMaterial.zh.isEmpty()) add("noteMaterial")
        }

    companion object {
        fun from(record: JSONObject): Character = Character(
            id = record.optString("id", ""),
            key = record.optString("key", ""),
            name = record.bilingual("name") ?: Bilingual("", ""),
            element = record.optString("element", ""),
            weaponType = record.optString("weaponType", ""),
            avatar = record.optString("avatar", ""),
            regionSpecialty = record.bilingual("regionSpecialty") ?: Bilingual("", ""),
            talentMaterial = record.bilingual("talentMaterial") ?: Bilingual("", ""),
            commonMaterial = record.bilingual("commonMaterial") ?: Bilingual("", ""),
            bossMaterial = record.bilingual("bossMaterial") ?: Bilingual("", ""),
            noteMaterial = record.bilingual("noteMaterial") ?: Bilingual("", ""),
            releaseDate = record.optString("releaseDate", ""),
        )
    }
}

data class DomainOfMastery(
    val name: Bilingual,
    val scheduleDays: List<Int>,
    val material: Bilingual,
    val entrance: DomainEntrance,
) {
    val problems: List<String>
        get() = buildList {
            if (scheduleDays.isEmpty()) add("scheduleDays")
            if (material.zh.isEmpty()) add("material")
        }
}

data class DomainEntrance(
    val key: String,
    val name: Bilingual,
    val domains: List<DomainOfMastery>,
) {
    val problems: List<String>
        get() = buildList {
            if (key.isEmpty()) add("key")
            if (name.zh.isEmpty()) add("name")
            if (domains.isEmpty()) add("domains")
            domains.forEach { if (it.problems.isNotEmpty()) add("domains[].${it.problems.joinToString(",")}") }
        }

    companion object {
        fun from(record: JSONObject): DomainEntrance {
            val key = record.optString("key", "")
            val name = record.bilingual("name") ?: Bilingual("", "")
            val entrance = DomainEntrance(key, name, emptyList())
            val array = record.optJSONArray("domains")
            val domains = buildList {
                for (index in 0 until (array?.length() ?: 0)) {
                    val node = array!!.optJSONObject(index) ?: continue
                    val days = node.optJSONArray("scheduleDays")
                    add(
                        DomainOfMastery(
                            name = node.bilingual("name") ?: Bilingual("", ""),
                            scheduleDays = buildList {
                                for (i in 0 until (days?.length() ?: 0)) add(days!!.optInt(i))
                            },
                            material = node.bilingual("material") ?: Bilingual("", ""),
                            entrance = entrance,
                        )
                    )
                }
            }
            return DomainEntrance(key, name, domains)
        }
    }
}

/** 区域：记录该区域特产清单，以及能在小地图显示这些特产的角色。 */
data class Region(
    val key: String,
    val name: Bilingual,
    val specialtyLocators: List<String>,
    val specialties: List<String>,
)

data class Meta(
    val version: String,
    val versionName: Bilingual,
    val dataUpdated: String,
)
