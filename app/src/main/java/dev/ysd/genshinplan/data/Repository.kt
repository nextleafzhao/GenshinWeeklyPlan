package dev.ysd.genshinplan.data

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject

/** 一次数据装载的产物，附带校验发现的问题。 */
class Repository(
    val characters: List<Character>,
    val entrances: List<DomainEntrance>,
    val materials: Map<String, Bilingual>,
    val regions: List<Region>,
    val meta: Meta,
    val issues: List<Issue>,
) {
    private val characterByKey = characters.associateBy { it.key }
    private val domainByMaterial = entrances
        .flatMap { it.domains }
        .filter { it.material.zh.isNotEmpty() }
        .associateBy { it.material.zh }
    private val regionBySpecialty = buildMap {
        // 特产中文名 → 区域；同一特产只归属第一个区域，避免多区域重复覆盖。
        for (region in regions) for (specialty in region.specialties) putIfAbsent(specialty, region)
    }

    /** 图鉴顺序：按实装时间由新到旧，同日保持数据顺序。 */
    val roster: List<Character> = sortByReleaseDate(characters)

    fun character(key: String): Character? = characterByKey[key]

    fun domainForSeries(series: String): DomainOfMastery? = domainByMaterial[series]

    fun regionForSpecialty(specialtyZh: String): Region? = regionBySpecialty[specialtyZh]

    fun specialtyLocators(specialtyZh: String): List<String> =
        regionBySpecialty[specialtyZh]?.specialtyLocators ?: emptyList()

    /** 敌人名解析：先精确匹配，再按“素材名包含系列名”的唯一匹配回退。 */
    fun resolveEnemy(materialZh: String): Pair<String, Bilingual>? {
        if (materialZh.isEmpty()) return null
        materials[materialZh]?.let { return materialZh to it }
        var matched: Pair<String, Bilingual>? = null
        for ((series, names) in materials) {
            if (!materialZh.contains(series)) continue
            // 包含匹配必须唯一：出现多个候选时宁可返回 null，也不把材料挂到错误敌人。
            if (matched != null) return null
            matched = series to names
        }
        return matched
    }

    fun configVersionLabel(lang: String): String {
        // 英文版本名加双引号，中文用书名号；版本名为空时只显示版本号。
        val name = meta.versionName.pick(lang)
        if (name.isEmpty()) return meta.version
        return if (lang.startsWith("en")) "${meta.version} \"$name\"" else "${meta.version}「$name」"
    }

    companion object {
        /** 实装时间由新到旧；同日保持数据顺序，保证结果稳定。 */
        fun sortByReleaseDate(list: List<Character>): List<Character> = list.withIndex()
            .sortedWith(compareByDescending<IndexedValue<Character>> { it.value.releaseDate }.thenBy { it.index })
            .map { it.value }

        fun load(assets: AssetManager): Repository = parse { path ->
            try {
                assets.open(path).bufferedReader().use { it.readText() }
            } catch (error: Exception) {
                null
            }
        }

        /** 从任意数据源解析，便于在 JVM 测试里用仓库中的 JSON 直接验证。 */
        fun parse(read: (String) -> String?): Repository {
            val issues = mutableListOf<Issue>()
            val characters = parseArray(read, "data/characters.json", issues, "characters")
                .mapNotNull { Character.from(it) }
            val entrances = parseArray(read, "data/domains.json", issues, "domains")
                .map { DomainEntrance.from(it) }
            val materials = parseObject(read, "data/materials.json", issues, "materials")
                .let { root ->
                    buildMap {
                        for (series in root.keys()) {
                            val node = root.optJSONObject(series)
                            val zh = node?.optString("zh", "") ?: ""
                            if (zh.isEmpty()) issues.add(Issue("material-invalid", series))
                            else put(series, Bilingual(zh, node?.optText("en") ?: ""))
                        }
                    }
                }
            val regions = parseArray(read, "data/regions.json", issues, "regions").mapNotNull { node ->
                val key = node.optString("key", "")
                val name = node.bilingual("name")
                val locators = node.optJSONArray("specialtyLocators")
                val specialties = node.optJSONArray("specialties")
                if (key.isEmpty() || name == null || locators == null || specialties == null) {
                    issues.add(Issue("region-invalid", key))
                    return@mapNotNull null
                }
                Region(
                    key = key,
                    name = name,
                    specialtyLocators = (0 until locators.length()).map { locators.optString(it) },
                    specialties = (0 until specialties.length()).map { specialties.optString(it) },
                )
            }
            val metaNode = parseObject(read, "data/meta.json", issues, "meta")
            val meta = Meta(
                version = metaNode.optString("version", ""),
                versionName = metaNode.bilingual("versionName") ?: Bilingual("", ""),
                dataUpdated = metaNode.optString("dataUpdated", ""),
            )

            val repository = Repository(characters, entrances, materials, regions, meta, issues)
            verify(repository, issues)
            return repository
        }

        private fun verify(repository: Repository, issues: MutableList<Issue>) {
            // 启动时做轻量校验；问题写入 issues 供界面/日志提示，不阻断加载。
            val characterKeys = mutableSetOf<String>()
            for (character in repository.characters) {
                if (!characterKeys.add(character.key)) {
                    issues.add(Issue("character-key-duplicate", character.key))
                }
                for (field in character.problems) {
                    issues.add(Issue("character-field-missing", character.key, field))
                }
                if (repository.domainForSeries(character.talentSeries) == null) {
                    issues.add(Issue("talent-domain-missing", character.key, character.talentSeries))
                }
                if (character.releaseDate.isEmpty()) {
                    issues.add(Issue("release-date-missing", character.key))
                }
                if (repository.regionForSpecialty(character.regionSpecialty.zh) == null) {
                    issues.add(Issue("specialty-region-missing", character.key, character.regionSpecialty.zh))
                }
            }

            val domainMaterials = mutableSetOf<String>()
            for (entrance in repository.entrances) {
                if (entrance.key.isEmpty()) issues.add(Issue("domain-entrance-invalid", entrance.key))
                if (entrance.name.zh.isEmpty()) issues.add(Issue("domain-entrance-invalid", entrance.key, "name"))
                if (entrance.domains.isEmpty()) issues.add(Issue("domain-entrance-invalid", entrance.key, "domains"))
                for (domain in entrance.domains) {
                    if (domain.name.zh.isEmpty()) {
                        issues.add(Issue("domain-field-missing", entrance.key, "name"))
                    }
                    if (domain.material.zh.isEmpty()) {
                        issues.add(Issue("domain-field-missing", entrance.key, "material"))
                    } else if (!domainMaterials.add(domain.material.zh)) {
                        issues.add(Issue("domain-material-duplicate", entrance.key, domain.material.zh))
                    }
                    if (domain.scheduleDays.isEmpty()) {
                        issues.add(Issue("domain-schedule-missing", entrance.key, domain.material.zh))
                    } else if (domain.scheduleDays.any { it !in 1..6 }) {
                        issues.add(Issue("domain-schedule-invalid", entrance.key, domain.material.zh))
                    }
                }
            }

            for (region in repository.regions) {
                for (locator in region.specialtyLocators) {
                    if (repository.character(locator) == null) {
                        issues.add(Issue("specialty-locator-missing", region.key, locator))
                    }
                }
            }
        }

        /** 数组文件缺失或格式错误时记录 issue 并返回空列表，让界面继续加载其余数据。 */
        private fun parseArray(read: (String) -> String?, path: String, issues: MutableList<Issue>, kind: String): List<JSONObject> {
            val text = try {
                read(path)
            } catch (error: Exception) {
                null
            }
            if (text == null) {
                issues.add(Issue("$kind-not-array", path))
                return emptyList()
            }
            return try {
                val array = JSONArray(text)
                (0 until array.length()).mapNotNull { array.optJSONObject(it) }
            } catch (error: Exception) {
                issues.add(Issue("$kind-not-array", path))
                emptyList()
            }
        }

        private fun parseObject(read: (String) -> String?, path: String, issues: MutableList<Issue>, kind: String): JSONObject {
            val text = try {
                read(path)
            } catch (error: Exception) {
                null
            }
            if (text == null) {
                issues.add(Issue("$kind-not-object", path))
                return JSONObject()
            }
            return try {
                JSONObject(text)
            } catch (error: Exception) {
                issues.add(Issue("$kind-not-object", path))
                JSONObject()
            }
        }

    }
}

data class Issue(val kind: String, val subject: String, val detail: String = "")
