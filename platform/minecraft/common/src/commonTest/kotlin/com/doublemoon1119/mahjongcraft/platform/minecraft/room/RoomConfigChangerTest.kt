package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.SpectatorHandVisibility
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiScoreConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.SichuanMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 驗證指令要求的房間設定修改：能做到的與設定畫面相同，不能套用時說明原因。 */
class RoomConfigChangerTest {
    /** 內建規則的設定呈現。 */
    private val presentations = GameConfigPresentationRegistryImpl(ruleDecisionDefaults = RuleDecisionDefaults.NONE).apply {
        (BundledMinecraftTestExtensions.all + SichuanMinecraftMahjongExtension).forEach { it.registerGameConfigPresentations(this) }
    }

    /** 內建規則的模組。 */
    private val modules = MahjongModuleRegistryImpl().apply {
        registerBundledRuleModules(this)
        freeze()
    }

    /** 受測的計算。 */
    private val changer = RoomConfigChanger(presentations = presentations, modules = modules)

    /** 房間目前的日麻設定，一般流程設定與預設值不同。 */
    private val riichi = GameConfig(RiichiRuleConfig()).let { it.copy(flowConfig = it.flowConfig.copy(timeControl = ActionTimeControl.from(12.seconds, 90.seconds))) }

    /** 換規則使用新規則的預設值並保留思考時間；簡短文字與完整 ID 都能指定。 */
    @Test
    fun `changing the rule keeps the shared flow settings`() {
        val expected = riichi.copy(ruleConfig = SichuanRuleConfig())

        assertEquals(expected, changed(RoomConfigChange.Rule("sichuan")))
        assertEquals(expected, changed(RoomConfigChange.Rule("mahjongcraft:sichuan")))
    }

    /** 指定目前的規則時保留已經調整過的設定。 */
    @Test
    fun `choosing the current rule changes nothing`() {
        val adjusted = riichi.copy(ruleConfig = RiichiRuleConfig(redDoraCount = 0))

        assertEquals(adjusted, changed(RoomConfigChange.Rule("riichi"), adjusted))
    }

    /** 不認識的規則、伺服器沒有開放的規則與容納不下目前人數的規則都不套用。 */
    @Test
    fun `rules that cannot be used are explained`() {
        val riichiOnly = SelectableRules.resolve(configured = listOf("mahjongcraft:riichi"), selectable = presentations.ruleModuleIds.toList())
        val threePlayerId = modules.getModule(ThreePlayerRiichiRuleConfig()).id

        assertEquals(RoomConfigInputProblem.UnknownRule("chess"), rejected(RoomConfigChange.Rule("chess")))
        assertEquals(
            expected = RoomConfigChanger.Result.RuleNotOpen,
            actual = changer.change(RoomConfigChange.Rule("sichuan"), riichi, riichiOnly, playerCount = 1),
        )
        assertEquals(
            expected = RoomConfigInputProblem.TooManyPlayers(playerCount = 4, ruleModuleId = threePlayerId, maxPlayers = 3),
            actual = rejected(RoomConfigChange.Rule(threePlayerId), playerCount = 4),
        )
    }

    /** 玩法一起改變識別欄位與鎖定的赤寶牌，不存在的玩法不套用。 */
    @Test
    fun `changing the variant applies its locked fields`() {
        val washizu = riichi.copy(ruleConfig = RiichiRuleConfig(transparentTiles = true, buildsWall = false, redDoraCount = 0))

        assertEquals(washizu, changed(RoomConfigChange.Variant("washizu")))
        assertEquals(riichi.ruleConfig, changed(RoomConfigChange.Variant("standard"), riichi).ruleConfig)
        assertEquals(RoomConfigInputProblem.UnknownVariant("flying"), rejected(RoomConfigChange.Variant("flying")))
    }

    /** 開關、整數與選項都能用簡短文字設定。 */
    @Test
    fun `each kind of setting accepts its values`() {
        assertEquals(riichi.copy(ruleConfig = RiichiRuleConfig(redDoraCount = 4)), changed(setting("red_dora_count", "4")))
        assertEquals(riichi.copy(ruleConfig = RiichiRuleConfig(allowOpenTanyao = false)), changed(setting("allow_open_tanyao", "off")))
        assertEquals(
            expected = riichi.copy(ruleConfig = RiichiRuleConfig(scoreConfig = RiichiScoreConfig(initialScore = 30_000))),
            actual = changed(setting("initial_score", "30000")),
        )
    }

    /** 不是這個設定能接受的值時整個不套用，並帶著設定的說明。 */
    @Test
    fun `values outside the limits are rejected`() {
        listOf(
            setting("initial_score", "2147483647"),
            setting("initial_score", "many"),
            setting("noten_penalty_unit", "1001"),
            setting("red_dora_count", "7"),
            setting("allow_open_tanyao", "maybe"),
            setting("red_dora_count", "3", "4"),
        ).forEach { change ->
            val problem = assertIs<RoomConfigInputProblem.ValueNotAccepted>(rejected(change), change.toString())
            assertEquals(change.values.joinToString(" "), problem.input)
        }
    }

    /** 不存在的設定，以及只能透過玩法改變的設定都找不到。 */
    @Test
    fun `unknown and variant only settings are not found`() {
        assertEquals(RoomConfigInputProblem.UnknownSetting("wind"), rejected(setting("wind", "on")))
        assertEquals(RoomConfigInputProblem.UnknownSetting("transparent_tiles"), rejected(setting("transparent_tiles", "on")))
        assertNull(changer.setting(riichi, "transparent_tiles"))
    }

    /** 被玩法鎖定，或依賴的設定沒有開啟時不能修改，並帶著原因。開啟之後可以修改。 */
    @Test
    fun `settings that are unavailable now are explained`() {
        val washizu = changed(RoomConfigChange.Variant("washizu"))
        val sichuan = GameConfig(SichuanRuleConfig(exchangeThree = false))
        val direction = setting("exchange_direction", "next")

        assertIs<RoomConfigInputProblem.SettingUnavailable>(rejected(setting("red_dora_count", "3"), washizu))
        assertIs<RoomConfigInputProblem.SettingUnavailable>(rejected(direction, sichuan))
        assertNotNull(changer.setting(sichuan, "exchange_direction")?.unavailableReasonTranslationKey)

        val enabled = changed(setting("exchange_three", "on"), sichuan)
        assertNull(changer.setting(enabled, "exchange_direction")?.unavailableReasonTranslationKey)
        changed(direction, enabled)
    }

    /** 關閉旁觀時一併隱藏旁觀者看到的手牌。 */
    @Test
    fun `disabling spectating hides the hands`() {
        val disabled = changed(setting("spectating_policy", "disabled")).flowConfig

        assertEquals(SpectatingPolicy.DISABLED, disabled.spectatingPolicy)
        assertEquals(SpectatorHandVisibility.HIDDEN, disabled.spectatorHandVisibility)
    }

    /** 重設回到預設值，保留玩法。 */
    @Test
    fun `reset keeps the variant`() {
        val adjusted = changed(setting("initial_score", "30000"), changed(RoomConfigChange.Variant("washizu")))

        assertEquals(
            expected = GameConfig(RiichiRuleConfig(transparentTiles = true, buildsWall = false, redDoraCount = 0)),
            actual = changed(RoomConfigChange.Reset, adjusted),
        )
    }

    /** 內建規則列出的每個設定，把目前的值輸入回去都有效且不改變設定。 */
    @Test
    fun `every listed setting accepts its current value`() {
        presentations.ruleModuleIds.forEach { ruleId ->
            val definition = assertNotNull(presentations.find(ruleId))
            val config = presentations.switchRule(definition, riichi)
            changer.settings(config).filterValues { it.unavailableReasonTranslationKey == null }.forEach { (token, details) ->
                val input = when (val value = details.value) {
                    is GameConfigPresentationValue.BooleanValue -> listOf(if (value.enabled) RoomSettingDetails.ON_TOKEN else RoomSettingDetails.OFF_TOKEN)
                    is GameConfigPresentationValue.IntegerValue -> listOf(value.number?.toString() ?: RoomSettingDetails.NONE_TOKEN)
                    is GameConfigPresentationValue.ChoiceValue -> listOf(value.optionId)
                    is GameConfigPresentationValue.MultiChoiceValue -> value.optionIds.toList().ifEmpty { listOf(RoomSettingDetails.NONE_TOKEN) }
                }
                assertEquals(config, changed(RoomConfigChange.Setting(token, input), config), "$ruleId $token")
            }
        }
    }

    /** 多選一次給出全部選項，不選時輸入 none；可以沒有值的整數也接受 none。 */
    @Test
    fun `multiple choices and empty values are parsed`() {
        val multiple = details(GameConfigEditorSpec.MultiChoice(optionIds = listOf("test:a", "test:b"), minimumCount = 0, maximumCount = 2))
        val nullable = details(GameConfigEditorSpec.IntegerInput(minimum = 0, maximum = 10, step = 1, nullable = true))

        assertEquals(GameConfigPresentationValue.MultiChoiceValue(setOf("test:a", "test:b")), multiple.parse(listOf("a", "test:b")))
        assertEquals(GameConfigPresentationValue.MultiChoiceValue(emptySet()), multiple.parse(listOf("none")))
        assertNull(multiple.parse(listOf("a", "c")))
        assertTrue(multiple.acceptsNone && nullable.acceptsNone)
        assertEquals(GameConfigPresentationValue.IntegerValue(null), nullable.parse(listOf("none")))
    }

    /**
     * 建立使用指定編輯器的設定說明。
     *
     * @param editor 設定接受的值。
     * @return 設定說明。
     */
    private fun details(editor: GameConfigEditorSpec): RoomSettingDetails = RoomSettingDetails(
        nameTranslationKey = "test.name",
        descriptionTranslationKey = "test.description",
        value = GameConfigPresentationValue.BooleanValue(false),
        editor = editor,
        optionIdsByToken = (editor as? GameConfigEditorSpec.ChoiceEditor)?.let { shortIdTokens(it.optionIds) }.orEmpty(),
        unavailableReasonTranslationKey = null,
    )

    /**
     * 建立修改設定的要求。
     *
     * @param token 設定。
     * @param values 要設定的值。
     * @return 修改要求。
     */
    private fun setting(token: String, vararg values: String): RoomConfigChange.Setting = RoomConfigChange.Setting(token, values.toList())

    /**
     * 套用修改，預期算得出新設定，且新設定通過伺服器審查。
     *
     * @param change 修改要求。
     * @param current 目前的設定。
     * @return 修改後的設定。
     */
    private fun changed(change: RoomConfigChange, current: GameConfig = riichi): GameConfig {
        val config = assertIs<RoomConfigChanger.Result.Changed>(compute(change, current, playerCount = 1), change.toString()).config
        assertEquals(RoomConfigSubmission.Result.Accepted(config), RoomConfigSubmission.review(config, current, presentations, modules))
        return config
    }

    /**
     * 套用修改，預期被拒絕。
     *
     * @param change 修改要求。
     * @param current 目前的設定。
     * @param playerCount 房間人數。
     * @return 拒絕的原因。
     */
    private fun rejected(change: RoomConfigChange, current: GameConfig = riichi, playerCount: Int = 1): RoomConfigInputProblem = assertIs<RoomConfigChanger.Result.Rejected>(compute(change, current, playerCount), change.toString()).problem

    /**
     * 以開放所有規則的伺服器計算修改。
     *
     * @param change 修改要求。
     * @param current 目前的設定。
     * @param playerCount 房間人數。
     * @return 計算結果。
     */
    private fun compute(change: RoomConfigChange, current: GameConfig, playerCount: Int): RoomConfigChanger.Result = changer.change(
        change = change,
        current = current,
        openRules = SelectableRules.resolve(configured = emptyList(), selectable = presentations.ruleModuleIds.toList()),
        playerCount = playerCount,
    )
}
