package dev.ysd.genshinplan

import dev.ysd.genshinplan.data.PlanService
import dev.ysd.genshinplan.data.Repository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 黑盒测试：直接读仓库里的 JSON，验证数据规则与计划生成，不碰内部实现。
 * 数据与网页端共用，这里的断言同时守住两端的一致性。
 */
class PlanRulesTest {

    private val dataDir = File("../data-source/data")

    private val repository: Repository by lazy {
        Repository.parse { path -> File(dataDir, path.removePrefix("data/")).takeIf { it.isFile }?.readText() }
    }

    @Test
    fun rosterIsOrderedByReleaseDateDescending() {
        val dates = repository.roster.map { it.releaseDate }
        assertEquals(dates.sortedDescending(), dates)
        assertEquals(124, repository.roster.size)
    }

    @Test
    fun everySpecialtyBelongsToARegion() {
        val missing = repository.characters
            .map { it.regionSpecialty.zh }
            .distinct()
            .filter { repository.regionForSpecialty(it) == null }

        assertTrue("未覆盖的特产: " + missing, missing.isEmpty())
    }

    @Test
    fun everyLocatorExistsInRoster() {
        val missing = repository.regions
            .flatMap { it.specialtyLocators }
            .filter { repository.character(it) == null }

        assertTrue("缺失的标注角色: " + missing, missing.isEmpty())
    }

    @Test
    fun everyRegionWithSpecialtiesHasALocator() {
        val missing = repository.regions
            .filter { it.specialties.isNotEmpty() && it.specialtyLocators.isEmpty() }
            .map { it.key }

        assertTrue("没有标注角色的地区: " + missing, missing.isEmpty())
    }

    @Test
    fun everyTalentSeriesMapsToADomain() {
        val missing = repository.characters
            .map { it.talentSeries }
            .distinct()
            .filter { repository.domainForSeries(it) == null }

        assertTrue("找不到秘境的系列: " + missing, missing.isEmpty())
    }

    @Test
    fun loadReportsNoIssues() {
        assertEquals(emptyList<String>(), repository.issues.map { it.kind })
    }

    @Test
    fun readFailureIsReportedNotFatal() {
        // 数据源抛异常时只记录问题，不能让整个应用启动失败。
        val broken = Repository.parse { throw IllegalStateException("read failed") }
        assertTrue(broken.characters.isEmpty())
        assertTrue(broken.issues.any { it.kind == "characters-not-array" })
    }

    @Test
    fun invalidScheduleDaysAreReported() {
        val domains = """
            [
              {
                "key": "测试入口",
                "name": { "zh": "测试入口", "en": "Test Entrance" },
                "domains": [
                  {
                    "name": { "zh": "测试关卡", "en": "Test Domain" },
                    "scheduleDays": [0, 7],
                    "material": { "zh": "自由", "en": "Freedom" }
                  }
                ]
              }
            ]
        """.trimIndent()
        val broken = Repository.parse { path ->
            if (path == "data/domains.json") domains else null
        }

        assertTrue(broken.issues.any { it.kind == "domain-schedule-invalid" })
    }

    @Test
    fun duplicateCharacterKeysAreReported() {
        val record = """
            {
              "id": "test",
              "key": "重复角色",
              "name": { "zh": "重复角色", "en": "Duplicate" },
              "element": "Pyro",
              "weaponType": "Sword",
              "avatar": "test.png",
              "regionSpecialty": { "zh": "测试特产", "en": "Test Specialty" },
              "talentMaterial": { "zh": "自由", "en": "Freedom" },
              "commonMaterial": { "zh": "测试材料", "en": "Test Material" },
              "bossMaterial": { "zh": "测试首领", "en": "Test Boss" },
              "noteMaterial": { "zh": "测试周本", "en": "Test Weekly" },
              "releaseDate": "2026-01-01"
            }
        """.trimIndent()
        val characters = "[$record, $record]"
        val broken = Repository.parse { path ->
            if (path == "data/characters.json") characters else null
        }

        assertTrue(broken.issues.any { it.kind == "character-key-duplicate" })
    }

    @Test
    fun planGroupsSpecialtiesAndWeekdays() {
        val plan = PlanService.build(repository, listOf("可莉", "七七"), "zh-CN")

        val specialty = plan.sections.first { it.id == "specialty" }
        assertEquals(listOf("慕风蘑菇", "琉璃袋"), specialty.entries.map { it.text })
        assertEquals(listOf("可莉", "米卡"), specialty.entries.first().locators)

        val monday = plan.days.first { it.day == 1 }
        assertEquals(listOf("忘却之峡", "太山府"), monday.entries.map { it.text })
        assertEquals(listOf("可莉-自由"), monday.entries.first().contributors)

        val tuesday = plan.days.first { it.day == 2 }
        assertTrue(tuesday.entries.isEmpty())

        assertTrue(plan.unresolved.isEmpty())
    }

    @Test
    fun planIgnoresUnknownCharacter() {
        val plan = PlanService.build(repository, listOf("不存在的角色"), "zh-CN")
        assertTrue(plan.sections.all { it.entries.isEmpty() })
        assertEquals(1, plan.unresolved.size)
        assertEquals("character", plan.unresolved.first().kind)
    }

    @Test
    fun englishPlanUsesEnglishNames() {
        val plan = PlanService.build(repository, listOf("可莉"), "en-US")
        val specialty = plan.sections.first { it.id == "specialty" }
        assertEquals("Philanemo Mushroom", specialty.entries.first().text)

        val monday = plan.days.first { it.day == 1 }
        assertEquals("Forsaken Rift", monday.entries.first().text)
        assertNotNull(repository.character("可莉"))
    }

    @Test
    fun englishPlanUsesEnglishEnemyNames() {
        val plan = PlanService.build(repository, listOf("可莉"), "en-US")
        val common = plan.sections.first { it.id == "common" }
        val boss = plan.sections.first { it.id == "boss" }
        val weekly = plan.sections.first { it.id == "weekly" }

        assertEquals("Samachurls", common.entries.first().text)
        assertEquals("Pyro Regisvine", boss.entries.first().text)
        assertEquals("Lupus Boreas, Dominator of Wolves", weekly.entries.first().text)
    }

    @Test
    fun englishPlanUsesNewBossNames() {
        val plan = PlanService.build(repository, listOf("米提亚"), "en-US")
        val common = plan.sections.first { it.id == "common" }
        val boss = plan.sections.first { it.id == "boss" }
        val weekly = plan.sections.first { it.id == "weekly" }

        assertEquals("Aberrant Chimeric Monsters", common.entries.first().text)
        assertEquals("Wavebinder", boss.entries.first().text)
        assertEquals("False Moon God", weekly.entries.first().text)
    }

    @Test
    fun englishPlanUsesSevenThreeNames() {
        val plan = PlanService.build(repository, listOf("安娜丝塔夏", "达妮卡"), "en-US")
        val specialty = plan.sections.first { it.id == "specialty" }
        val common = plan.sections.first { it.id == "common" }
        val boss = plan.sections.first { it.id == "boss" }
        val weekly = plan.sections.first { it.id == "weekly" }

        assertEquals(listOf("Fairy Wormwood", "Flockingweed"), specialty.entries.map { it.text })
        assertEquals(listOf("Aberrant Chimeric Monsters", "Ethereal"), common.entries.map { it.text })
        assertEquals(listOf("Wavebinder", "Chimeric Shellspinner"), boss.entries.map { it.text })
        assertEquals(
            listOf("Matrix of Eternally Transcendent Algorithms", "Exalted Master of the Heretical Path"),
            weekly.entries.map { it.text },
        )
        val wednesday = plan.days.first { it.day == 3 }
        assertTrue(wednesday.entries.any { it.text == "Relics of the Fallen Grace" })
        val saturday = plan.days.first { it.day == 6 }
        assertTrue(saturday.entries.any { it.text == "Relics of the Fallen Grace" })
        assertTrue(plan.unresolved.isEmpty())
    }
}
