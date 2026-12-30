package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.AchievementStatisticIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerStatisticsCount
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.testsupport.mergedJsonResource
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證資料包說明列出的 ID 與程式登記的 ID 一致，而且範例可以載入。 */
class DataPackGuideTest {
    /** 資料包說明的內容。 */
    private val guide = Files.readAllLines(Path.of(checkNotNull(System.getProperty("mahjongcraft.dataPackGuide")) { "The build must pass the data pack guide" }))

    /** 登記了所有內建規則的統計內容。 */
    private val items = bundledCoreExtensionRegistries().playerStatisticsItemRegistry

    @BeforeTest
    fun bootstrapMinecraft() {
        MinecraftTestBootstrap.ensure()
    }

    /** 規則、原版統計、共同次數、合計項目與成果都完整列出，沒有多餘的 ID。 */
    @Test
    fun `the guide lists every id`() {
        assertEquals(items.registrationKeys, names("Rules").keys)
        assertEquals(AchievementStatisticIds.ALL.toSet(), names("Statistics").keys)
        assertEquals(PlayerStatisticsCount.entries.map { it.serializedName }.toSet(), names("Counts").keys)
        assertEquals(items.registrationKeys.flatMap { rule -> items.itemsOf(rule).map { it.id } }.toSet(), names("Totals").keys)
        assertEquals(KnownAchievementIds.ALL, OUTCOME_SECTIONS.flatMap { names(it).keys }.toSet())
    }

    /** 每個規則的和牌條目都完整列出，名稱與遊戲中的英文名稱相同，不累計的條目不列出。 */
    @Test
    fun `the guide lists every win pattern with its english name`() {
        val translations = mergedJsonResource("assets/mahjongcraft/lang/en_us.json")

        KnownWinPatternIds.SECTIONS.forEach { section ->
            section.ruleModuleIds.forEach { rule ->
                val counted = section.entryIds - checkNotNull(items.definitionOf(rule).winPatterns).excludedEntryIds
                assertEquals(
                    expected = counted.associateWith { translations.getValue(it.replace(':', '.').replace('/', '.')).jsonPrimitive.content },
                    actual = names(section.title),
                    message = rule,
                )
            }
        }
        assertEquals(items.registrationKeys, KnownWinPatternIds.SECTIONS.flatMap { it.ruleModuleIds }.toSet())
    }

    /** 範例的條件可以載入，而且只使用說明列出的 ID。 */
    @Test
    fun `the examples load and use listed ids`() {
        val known = guide.mapNotNull { ROW.matchEntire(it)?.groupValues?.get(1) }.toSet()
        val criteria = examples().map { example ->
            example.getAsJsonObject("criteria")?.entrySet()?.single()?.value?.asJsonObject ?: example
        }

        assertTrue(criteria.isNotEmpty())
        criteria.forEach { criterion ->
            val conditions = criterion.getAsJsonObject("conditions")
            val used = when (val trigger = criterion.get("trigger").asString) {
                MahjongAchievementCriterion.ID.toString() -> MahjongAchievementCriterion.conditionFromJson(conditions).let { condition ->
                    condition.achievementIds + setOfNotNull(condition.ruleModuleId, condition.statistic?.statisticId)
                }
                PlayerStatisticsCriterion.ID.toString() -> PlayerStatisticsCriterion.conditionFromJson(conditions).let { it.ruleModuleIds + it.patternIds + it.itemIds }
                else -> error("Unexpected trigger $trigger")
            }
            assertEquals(emptySet(), used - known)
        }
    }

    /**
     * 讀取一節的表格。
     *
     * @param section 標題，不含 `#`。
     * @return 第一欄的 ID 與第二欄的說明，只到下一個標題為止。
     */
    private fun names(section: String): Map<String, String> {
        val start = guide.indexOfFirst { it.trimStart('#') == " $section" }
        assertTrue(start >= 0, "Missing section $section")
        val rows = guide.drop(start + 1).takeWhile { !it.startsWith("#") }.mapNotNull { ROW.matchEntire(it)?.destructured?.let { (id, name) -> id to name } }
        return rows.toMap().also { assertEquals(rows.size, it.size, "Repeated IDs in $section") }
    }

    /**
     * 讀取說明中的 JSON 範例。
     *
     * @return 依出現順序排列的範例。
     */
    private fun examples(): List<JsonObject> = guide.joinToString("\n").split("```json\n").drop(1).map { JsonParser.parseString(it.substringBefore("\n```")).asJsonObject }

    private companion object {
        /** 表格中第一欄為 ID 或名稱的一列。 */
        val ROW = Regex("""\| `([a-z0-9_:/]+)` \| (.+) \|""")

        /** 列出成果的各節。 */
        val OUTCOME_SECTIONS = listOf(
            "Every rule",
            "Riichi mahjong outcomes",
            "Taiwan mahjong outcomes",
            "Sichuan mahjong outcomes",
            "Guobiao mahjong outcomes",
            "Hong Kong mahjong outcomes",
        )
    }
}
