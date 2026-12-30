package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.achievement

import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.AchievementStatisticIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.BuiltInAchievementIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.achievement.PlayerStatisticsCondition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.testsupport.mergedJsonResource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.DataPackLayout
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.achievement.GuobiaoAchievementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.achievement.HongKongAchievementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiStatisticsItems
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.achievement.RiichiAchievementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.achievement.SichuanAchievementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tai.TaiwanTaiType
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.achievement.TaiwanAchievementIds
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URL
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 驗證內建進度 JSON 與成果、統計、語系資料彼此一致，並驗證條件 JSON 的解析。 */
class MahjongAchievementResourcesTest {
    @BeforeTest
    fun bootstrapMinecraft() {
        MinecraftTestBootstrap.ensure()
    }

    /** 必須具有完整成果翻譯的語言清單。 */
    private val locales = listOf("en_us", "ja_jp", "zh_cn", "zh_tw")

    /** 內建的全部成果 ID。 */
    private val knownAchievementIds: Set<String> = setOf(
        BuiltInAchievementIds.MATCH_COMPLETED,
        BuiltInAchievementIds.FIRST_PLACE,
        BuiltInAchievementIds.LAST_PLACE,
        BuiltInAchievementIds.WIN,
        BuiltInAchievementIds.SELF_DRAW_WIN,
        BuiltInAchievementIds.DISCARD_WIN,
        BuiltInAchievementIds.DEAL_IN,
        BuiltInAchievementIds.DOUBLE_DEAL_IN,
        BuiltInAchievementIds.TRIPLE_DEAL_IN,
        BuiltInAchievementIds.EXHAUSTIVE_DRAW,
        RiichiAchievementIds.MATCH_COMPLETED,
        RiichiAchievementIds.RIICHI_WIN,
        RiichiAchievementIds.IPPATSU,
        RiichiAchievementIds.NAGASHI_MANGAN,
        RiichiAchievementIds.BUSTED,
        RiichiAchievementIds.BUSTED_FAR,
        RiichiAchievementIds.BUSTED_IN_EAST_ONE,
        RiichiAchievementIds.COUNTED_YAKUMAN_EXACT,
        RiichiAchievementIds.COUNTED_YAKUMAN_OVER,
        RiichiAchievementIds.YAKUMAN,
        RiichiAchievementIds.DOUBLE_YAKUMAN,
        RiichiAchievementIds.MULTIPLE_YAKUMAN,
        TaiwanAchievementIds.MATCH_COMPLETED,
        TaiwanAchievementIds.ALL_EXPOSED,
        TaiwanAchievementIds.FULL_FLUSH,
        TaiwanAchievementIds.FIVE_CONCEALED_TRIPLETS,
        TaiwanAchievementIds.BIG_DRAGONS,
        TaiwanAchievementIds.BIG_WINDS,
        TaiwanAchievementIds.ALL_HONORS,
        TaiwanAchievementIds.HEAVENLY_WIN,
        TaiwanAchievementIds.EARTHLY_WIN,
        TaiwanAchievementIds.HUMAN_WIN,
        TaiwanAchievementIds.EIGHT_FLOWERS,
        TaiwanAchievementIds.SEVEN_FLOWERS,
        SichuanAchievementIds.MATCH_COMPLETED,
        SichuanAchievementIds.FULL_FLUSH,
        SichuanAchievementIds.SEVEN_PAIRS,
        SichuanAchievementIds.TERMINALS_IN_ALL_SETS,
        SichuanAchievementIds.TWO_FIVE_EIGHT_ALL_PUNGS,
        SichuanAchievementIds.FULL_FLUSH_ALL_PUNGS,
        SichuanAchievementIds.FULL_FLUSH_SEVEN_PAIRS,
        SichuanAchievementIds.DRAGON_SEVEN_PAIRS,
        SichuanAchievementIds.HEAVENLY_WIN,
        SichuanAchievementIds.EARTHLY_WIN,
        GuobiaoAchievementIds.MATCH_COMPLETED,
        GuobiaoAchievementIds.BIG_FOUR_WINDS,
        GuobiaoAchievementIds.BIG_THREE_DRAGONS,
        GuobiaoAchievementIds.ALL_GREEN,
        GuobiaoAchievementIds.NINE_GATES,
        GuobiaoAchievementIds.FOUR_KONGS,
        GuobiaoAchievementIds.SEVEN_SHIFTED_PAIRS,
        GuobiaoAchievementIds.THIRTEEN_ORPHANS,
        GuobiaoAchievementIds.FULL_FLUSH,
        GuobiaoAchievementIds.GREATER_HONORS_AND_KNITTED_TILES,
        GuobiaoAchievementIds.KNITTED_STRAIGHT,
        GuobiaoAchievementIds.CHICKEN_HAND,
        HongKongAchievementIds.MATCH_COMPLETED,
        HongKongAchievementIds.BIG_FOUR_WINDS,
        HongKongAchievementIds.ALL_HONORS,
        HongKongAchievementIds.ALL_TERMINALS,
        HongKongAchievementIds.FOUR_CONCEALED_TRIPLETS,
        HongKongAchievementIds.FOUR_KONGS,
        HongKongAchievementIds.THIRTEEN_ORPHANS,
        HongKongAchievementIds.NINE_GATES,
        HongKongAchievementIds.BIG_FLOWER_WIN,
        HongKongAchievementIds.FULL_FLUSH,
        HongKongAchievementIds.BIG_THREE_DRAGONS,
        HongKongAchievementIds.SMALL_FLOWER_WIN,
    ) + (RiichiAchievementIds.yakumanTypes + RiichiAchievementIds.doubleYakumanTypes).mapNotNull(RiichiAchievementIds::yakuman)

    /** 各組規則的累計進度可以引用的和牌條目與統計項目。 */
    private val knownStatistics: Map<Set<String>, Set<String>> = mapOf(
        setOf("mahjongcraft:riichi", "mahjongcraft:riichi_three_player") to
            listOf(RiichiYakuType.Riichi, RiichiYakuType.DoubleRiichi, RiichiYakuType.Ippatsu).map(RiichiWinSettlementIds::yaku).toSet() + RiichiStatisticsItems.YAKUMAN_WINS,
        setOf("mahjongcraft:taiwan") to setOf(TaiwanWinSettlementIds.tai(TaiwanTaiType.FullFlush)),
        setOf("mahjongcraft:sichuan") to
            listOf(SichuanFanType.FULL_FLUSH, SichuanFanType.FULL_FLUSH_ALL_PUNGS, SichuanFanType.FULL_FLUSH_SEVEN_PAIRS).map(SichuanWinSettlementIds::fan).toSet(),
    )

    /** 每個進度的上一層存在、條件引用的成果與統計都存在，且每個內建成果都有對應的進度。 */
    @Test
    fun `advancements reference existing parents achievements and statistics`() {
        val advancements = loadAdvancements()
        val referenced = mutableSetOf<String>()

        advancements.forEach { (id, json) ->
            json.get("parent")?.asString?.let { parent -> assertTrue(parent in advancements, "$id has a missing parent $parent") }
            json.getAsJsonObject("criteria").entrySet().forEach { (_, criterion) ->
                val trigger = criterion.asJsonObject.get("trigger").asString
                if (trigger == MahjongAchievementCriterion.ID.toString()) {
                    val condition = MahjongAchievementCriterion.conditionFromJson(criterion.asJsonObject.getAsJsonObject("conditions"))
                    condition.achievementIds.forEach { achievementId -> assertTrue(achievementId in knownAchievementIds, "$id references unknown $achievementId") }
                    condition.statistic?.let { assertTrue(it.statisticId in AchievementStatisticIds.ALL, "$id references unknown ${it.statisticId}") }
                    referenced += condition.achievementIds
                } else if (trigger == PlayerStatisticsCriterion.ID.toString()) {
                    val condition = PlayerStatisticsCriterion.conditionFromJson(criterion.asJsonObject.getAsJsonObject("conditions"))
                    assertTrue(condition.ruleModuleIds in knownStatistics, "$id references unknown rules ${condition.ruleModuleIds}")
                    (condition.patternIds + condition.itemIds).forEach { assertTrue(it in knownStatistics.getValue(condition.ruleModuleIds), "$id references unknown $it") }
                } else {
                    assertTrue(trigger in VANILLA_TRIGGERS, "$id uses an unexpected trigger $trigger")
                }
            }
        }

        assertEquals(knownAchievementIds, referenced)
    }

    /** 台麻分支的層級與隱藏設定符合核定的成就清單。 */
    @Test
    fun `only flower challenges are hidden in the taiwan advancement branch`() {
        val branch = loadAdvancements().filterKeys { it.startsWith("mahjongcraft:taiwan/") }
        val root = "mahjongcraft:taiwan/root"
        val goals = setOf("mahjongcraft:taiwan/all_exposed", "mahjongcraft:taiwan/full_flush")
        val hidden = setOf("mahjongcraft:taiwan/eight_flowers", "mahjongcraft:taiwan/seven_flowers")
        assertEquals(13, branch.size)
        branch.forEach { (id, json) ->
            val display = json.getAsJsonObject("display")
            val frame = when (id) {
                root -> "task"
                in goals -> "goal"
                else -> "challenge"
            }
            assertEquals(frame, display.get("frame").asString, id)
            assertEquals(id in hidden, display.get("hidden").asBoolean, id)
            assertEquals(parentOf(id, root), json.get("parent")?.asString, id)
        }
    }

    /** 四川麻將分支的層級符合核定的成就清單：清七對、天胡、地胡與累計的清一色是挑戰，其他牌型是目標，沒有隱藏的進度。 */
    @Test
    fun `the sichuan advancement branch has the approved frames and no hidden entries`() {
        val branch = loadAdvancements().filterKeys { it.startsWith("mahjongcraft:sichuan/") }
        val root = "mahjongcraft:sichuan/root"
        val challenges = setOf("mahjongcraft:sichuan/full_flush_seven_pairs", "mahjongcraft:sichuan/heavenly_win", "mahjongcraft:sichuan/earthly_win", "mahjongcraft:sichuan/twenty_full_flushes")
        assertEquals(11, branch.size)
        branch.forEach { (id, json) ->
            val display = json.getAsJsonObject("display")
            val frame = when (id) {
                root -> "task"
                in challenges -> "challenge"
                else -> "goal"
            }
            assertEquals(frame, display.get("frame").asString, id)
            assertEquals(false, display.get("hidden").asBoolean, id)
            assertEquals(parentOf(id, root), json.get("parent")?.asString, id)
        }
    }

    /**
     * 台麻與川麻進度的上一層：累計清一色接在清一色之後，其他接在根進度。
     *
     * @param id 進度。
     * @param root 分支的根進度。
     * @return 上一層的進度。根進度沒有上一層。
     */
    private fun parentOf(id: String, root: String): String? = when (id) {
        root -> null
        root.replace("/root", "/twenty_full_flushes") -> root.replace("/root", "/full_flush")
        else -> root
    }

    /** 國標麻將分支的層級符合核定的成就清單：88 番的番種是挑戰，其他番種是目標，沒有隱藏的進度。 */
    @Test
    fun `the guobiao advancement branch has the approved frames and no hidden entries`() {
        val branch = loadAdvancements().filterKeys { it.startsWith("mahjongcraft:guobiao/") }
        val root = "mahjongcraft:guobiao/root"
        val goals = setOf(
            "mahjongcraft:guobiao/full_flush",
            "mahjongcraft:guobiao/greater_honors_and_knitted_tiles",
            "mahjongcraft:guobiao/knitted_straight",
            "mahjongcraft:guobiao/chicken_hand",
        )
        assertEquals(12, branch.size)
        branch.forEach { (id, json) ->
            val display = json.getAsJsonObject("display")
            val frame = when (id) {
                root -> "task"
                in goals -> "goal"
                else -> "challenge"
            }
            assertEquals(frame, display.get("frame").asString, id)
            assertEquals(false, display.get("hidden").asBoolean, id)
            assertEquals(root.takeUnless { id == root }, json.get("parent")?.asString, id)
        }
    }

    /** 香港麻將分支的層級符合核定的成就清單：六種例牌是挑戰，其他番種是目標，沒有隱藏的進度。 */
    @Test
    fun `the hongkong advancement branch has the approved frames and no hidden entries`() {
        val branch = loadAdvancements().filterKeys { it.startsWith("mahjongcraft:hongkong/") }
        val root = "mahjongcraft:hongkong/root"
        val goals = setOf(
            "mahjongcraft:hongkong/full_flush",
            "mahjongcraft:hongkong/big_three_dragons",
            "mahjongcraft:hongkong/small_flower_win",
            "mahjongcraft:hongkong/all_honors",
            "mahjongcraft:hongkong/four_concealed_triplets",
        )
        assertEquals(12, branch.size)
        branch.forEach { (id, json) ->
            val display = json.getAsJsonObject("display")
            val frame = when (id) {
                root -> "task"
                in goals -> "goal"
                else -> "challenge"
            }
            assertEquals(frame, display.get("frame").asString, id)
            assertEquals(false, display.get("hidden").asBoolean, id)
            assertEquals(root.takeUnless { id == root }, json.get("parent")?.asString, id)
        }
    }

    /** 進度標題、說明與統計名稱在四種語言都有翻譯。 */
    @Test
    fun `advancement and statistic texts have translations in every language`() {
        val requiredKeys = loadAdvancements().values.flatMap { json ->
            val display = json.getAsJsonObject("display")
            listOf("title", "description").map { display.getAsJsonObject(it).get("translate").asString }
        } + AchievementStatisticIds.ALL.map { statisticId -> "stat." + statisticId.replace(':', '.') }

        locales.forEach { locale ->
            val translations = loadTranslations(locale)
            requiredKeys.forEach { key -> assertTrue(key in translations, "$locale is missing $key") }
        }
    }

    /** 累計進度的條件 JSON 可以指定條目或項目。缺少兩者或門檻時拒絕載入。 */
    @Test
    fun `match data condition json parses patterns and items and rejects incomplete conditions`() {
        val patterns = statisticsCondition("""{"rules": ["test:a", "test:b"], "patterns": ["test:p"], "at_least": 20}""")
        val items = statisticsCondition("""{"rules": ["test:a"], "items": ["test:i"], "at_least": 10}""")

        assertEquals(PlayerStatisticsCondition(setOf("test:a", "test:b"), setOf("test:p"), emptySet(), 20), patterns)
        assertEquals(PlayerStatisticsCondition(setOf("test:a"), emptySet(), setOf("test:i"), 10), items)
        assertFailsWith<RuntimeException> { statisticsCondition("""{"rules": ["test:a"], "at_least": 1}""") }
        assertFailsWith<RuntimeException> { statisticsCondition("""{"rules": ["test:a"], "patterns": ["test:p"]}""") }
        assertFailsWith<RuntimeException> { statisticsCondition("""{"patterns": ["test:p"], "at_least": 1}""") }
    }

    /**
     * 解析累計進度的條件。
     *
     * @param json 條件 JSON。
     * @return 條件內容。
     */
    private fun statisticsCondition(json: String): PlayerStatisticsCondition = PlayerStatisticsCriterion.conditionFromJson(JsonParser.parseString(json).asJsonObject)

    /** 條件 JSON 可以帶限定規則與統計門檻。缺少成果清單時拒絕載入。 */
    @Test
    fun `condition json parses rule and statistic and rejects missing achievements`() {
        val condition = MahjongAchievementCriterion.conditionFromJson(
            obj = JsonParser.parseString(
                """{"achievements": ["mahjongcraft:win"], "rule": "mahjongcraft:riichi", "statistic": "mahjongcraft:wins", "at_least": 100}""",
            ).asJsonObject,
        )

        assertEquals(setOf("mahjongcraft:win"), condition.achievementIds)
        assertEquals("mahjongcraft:riichi", condition.ruleModuleId)
        assertEquals(100, condition.statistic?.atLeast)
        assertFailsWith<RuntimeException> { MahjongAchievementCriterion.conditionFromJson(JsonObject()) }
    }

    /**
     * 以 `mahjongcraft:<相對路徑>` 為鍵載入全部內建進度，包括各規則模組提供的進度。
     *
     * - classpath 上每個提供進度資料夾的位置都讀取，資料夾與 JAR 皆可。
     * - 同一個進度出現在多個位置時內容必須相同，例如載入器測試同時看得到打包的資源與規則模組的 JAR。
     *
     * @return 進度識別碼與 JSON 的對照。找不到資源或內容為空時使測試失敗。
     */
    private fun loadAdvancements(): Map<String, JsonObject> {
        val roots = javaClass.classLoader.getResources(DataPackLayout.ADVANCEMENTS).toList()
        assertTrue(roots.isNotEmpty(), "Missing ${DataPackLayout.ADVANCEMENTS}")
        val advancements = linkedMapOf<String, JsonObject>()
        roots.forEach { root ->
            withResourceDirectory(root) { directory ->
                Files.walk(directory).use { paths ->
                    paths.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".json") }.forEach { file ->
                        val id = "mahjongcraft:" + directory.relativize(file).joinToString("/").removeSuffix(".json")
                        val json = JsonParser.parseString(Files.readString(file)).asJsonObject
                        val existing = advancements.putIfAbsent(id, json)
                        assertTrue(existing == null || existing == json, "Conflicting advancement $id in $root")
                    }
                }
            }
        }
        return advancements.also { assertTrue(it.isNotEmpty(), "No advancements found") }
    }

    /**
     * 以檔案系統路徑讀取 classpath 上的資料夾，資料夾在 JAR 內時暫時開啟該 JAR。
     *
     * @param root 資料夾的資源 URL。
     * @param action 讀取資料夾的動作。
     */
    private fun withResourceDirectory(root: URL, action: (Path) -> Unit) {
        if (root.protocol != "jar") {
            action(Path.of(root.toURI()))
            return
        }
        FileSystems.newFileSystem(root.toURI(), emptyMap<String, Any>()).use { fileSystem ->
            action(fileSystem.getPath(root.toURI().toString().substringAfter("!")))
        }
    }

    /**
     * 讀取指定語言已提供的翻譯鍵。
     *
     * @param locale 語言資源名稱。
     * @return 該語言檔的所有翻譯鍵。找不到檔案時使測試失敗。
     */
    private fun loadTranslations(locale: String): Set<String> = mergedJsonResource("assets/mahjongcraft/lang/$locale.json").keys

    private companion object {
        /** 內建進度可以使用的原版觸發條件：取得物品，以及用牌尺打中其他玩家。 */
        val VANILLA_TRIGGERS: Set<String> = setOf("minecraft:inventory_changed", "minecraft:player_hurt_entity")
    }
}
