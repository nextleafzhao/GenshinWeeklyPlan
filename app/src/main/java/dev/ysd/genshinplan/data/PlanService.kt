package dev.ysd.genshinplan.data

/** 计划里的一条：材料名或秘境入口名，附贡献者与可选注记。 */
data class PlanEntry(
    val text: String,
    val contributors: MutableList<String> = mutableListOf(),
    val details: MutableList<String> = mutableListOf(),
    val locators: MutableList<String> = mutableListOf(),
)

data class PlanSection(val id: String, val entries: List<PlanEntry>)

data class PlanDay(val day: Int, val entries: List<PlanEntry>)

data class Unresolved(val kind: String, val subject: String, val detail: String = "")

data class Plan(
    val sections: List<PlanSection>,
    val days: List<PlanDay>,
    val unresolved: List<Unresolved>,
)

/**
 * 由选中的角色生成一周计划，与网页端 PlanService 的行为一致：
 * 四类材料各自聚合去重，周历按秘境开放日把入口名归到周一至周六。
 */
object PlanService {

    val WEEKDAYS = listOf(1, 2, 3, 4, 5, 6)

    private class SectionSpec(val id: String, val field: (Character) -> Bilingual, val resolveEnemy: Boolean)

    /** 固定顺序：特产、常驻敌人、Boss、周本；UI 直接按这个顺序渲染。 */
    private val SECTIONS = listOf(
        SectionSpec("specialty", { it.regionSpecialty }, false),
        SectionSpec("common", { it.commonMaterial }, true),
        SectionSpec("boss", { it.bossMaterial }, true),
        SectionSpec("weekly", { it.noteMaterial }, true),
    )

    fun build(repository: Repository, selected: List<String>, lang: String): Plan {
        // 每个分区/星期一个 LinkedHashMap：同名条目只保留一条，顺序按首次出现。
        val buckets = LinkedHashMap<String, LinkedHashMap<String, PlanEntry>>()
        for (section in SECTIONS) buckets[section.id] = LinkedHashMap()
        for (day in WEEKDAYS) buckets["day$day"] = LinkedHashMap()

        val unresolved = mutableListOf<Unresolved>()

        for (key in selected) {
            val character = repository.character(key)
            if (character == null) {
                unresolved.add(Unresolved("character", key))
                continue
            }
            val displayName = character.name.pick(lang)

            for (section in SECTIONS) {
                val material = section.field(character)
                if (material.zh.isEmpty()) continue
                val bucket = buckets.getValue(section.id)

                if (!section.resolveEnemy) {
                    // 特产不经过敌人解析，直接按语言取显示名，并带上能标记该特产的角色的 key。
                    push(
                        bucket,
                        material.pick(lang),
                        displayName,
                        locators = repository.specialtyLocators(material.zh),
                    )
                    continue
                }

                val resolved = repository.resolveEnemy(material.zh)
                if (resolved != null) {
                    push(bucket, resolved.second.pick(lang), displayName)
                } else {
                    // 英文缺失或无法解析时保留原文，并记录未解析项供数据维护。
                    push(bucket, material.pick(lang), displayName)
                    unresolved.add(Unresolved("enemy", key, material.zh))
                }
            }

            val series = character.talentSeries
            val domain = repository.domainForSeries(series)
            if (domain == null) {
                unresolved.add(Unresolved("domain", key, series))
                continue
            }

            val contributor = displayName + "-" + character.talentMaterial.pick(lang)
            val entranceName = domain.entrance.name.pick(lang)
            val domainName = domain.name.pick(lang)
            // 周历按天赋秘境开放日归到周一至周六；同一入口在同一周内共享贡献者。
            for (day in domain.scheduleDays) {
                val bucket = buckets["day$day"] ?: continue
                push(bucket, entranceName, contributor, detail = domainName)
            }
        }

        return Plan(
            sections = SECTIONS.map { PlanSection(it.id, buckets.getValue(it.id).values.toList()) },
            days = WEEKDAYS.map { PlanDay(it, buckets.getValue("day$it").values.toList()) },
            unresolved = unresolved,
        )
    }

    /** 同名条目复用；贡献者、注记、定位角色分别去重，避免同一角色重复出现。 */
    private fun push(
        bucket: LinkedHashMap<String, PlanEntry>,
        text: String,
        contributor: String,
        detail: String = "",
        locators: List<String> = emptyList(),
    ) {
        if (text.isEmpty()) return
        val entry = bucket.getOrPut(text) { PlanEntry(text) }
        if (contributor.isNotEmpty() && contributor !in entry.contributors) entry.contributors.add(contributor)
        if (detail.isNotEmpty() && detail !in entry.details) entry.details.add(detail)
        for (locator in locators) if (locator !in entry.locators) entry.locators.add(locator)
    }

    fun entryText(entry: PlanEntry, showContributors: Boolean): String =
        if (!showContributors || entry.contributors.isEmpty()) entry.text
        else entry.text + " [" + entry.contributors.joinToString("、") + "]"

    fun detailText(entry: PlanEntry): String = entry.details.joinToString(" · ")

    fun locatorText(repository: Repository, entry: PlanEntry, lang: String): String =
        entry.locators.joinToString("、") { key ->
            repository.character(key)?.name?.pick(lang)?.ifEmpty { key } ?: key
        }
}
