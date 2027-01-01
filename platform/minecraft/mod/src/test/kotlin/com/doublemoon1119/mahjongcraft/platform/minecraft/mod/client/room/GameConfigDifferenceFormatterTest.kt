package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigCategoryDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigFieldDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 驗證房間變更摘要會使用 registry 自動加入的共用流程欄位。 */
class GameConfigDifferenceFormatterTest {
    /** 沒有規則選擇的規則，摘要也不會列出規則選擇時間。 */
    @Test
    fun `rule decision time is absent from summaries when the rule does not opt in`() {
        val before = GameConfig(RiichiRuleConfig())
        val after = before.copy(
            flowConfig = before.flowConfig.copy(ruleDecision = RuleDecisionConfig(45.seconds)),
        )

        val text = gameConfigDifferenceText(
            resolver = resolver(),
            ruleNames = RuleModuleDisplayNameRegistryImpl(),
            from = before,
            to = after,
        )

        assertTrue(text.siblings.isEmpty(), "A rule without rule decision must not produce a rule decision-time change row")
    }

    /** 第三方不宣告任何流程欄位，修改基本思考時間仍能產生本地化的差異摘要。 */
    @Test
    fun `third party base time changes appear in the shared difference formatter`() {
        val before = GameConfig(RiichiRuleConfig())
        val beforeBaseSeconds = before.flowConfig.timeControl.base.inWholeSeconds
        val afterBaseSeconds = beforeBaseSeconds + 15
        val after = before.copy(
            flowConfig = before.flowConfig.copy(
                timeControl = ActionTimeControl.from(afterBaseSeconds.seconds, before.flowConfig.timeControl.reserve),
            ),
        )

        val text = gameConfigDifferenceText(
            resolver = resolver(),
            ruleNames = RuleModuleDisplayNameRegistryImpl(),
            from = before,
            to = after,
        )
        val change = text.siblings.last().contents as TranslatableContents

        assertEquals(MinecraftRoomScreenKeys.CONFIG_VALUE_CHANGE, change.key)
        assertEquals(
            expected = "mahjongcraft.room.config.field.base_seconds",
            actual = ((change.args[0] as Component).contents as TranslatableContents).key,
        )
        assertEquals(beforeBaseSeconds.toString(), (change.args[1] as Component).string)
        assertEquals(afterBaseSeconds.toString(), (change.args[2] as Component).string)
    }

    /** 第三方規則宣告規則選擇後，規則選擇時間的實際差異會出現在摘要中。 */
    @Test
    fun `third party rule decision time changes appear when the rule opts in`() {
        val before = GameConfig(
            ruleConfig = RiichiRuleConfig(),
            flowConfig = GameFlowConfig(
                ruleDecision = RuleDecisionConfig(30.seconds),
            ),
        )
        val beforeRuleDecisionSeconds = before.flowConfig.ruleDecision?.base?.inWholeSeconds ?: error("missing rule decision config")
        val afterRuleDecisionSeconds = beforeRuleDecisionSeconds + 15
        val after = before.copy(
            flowConfig = before.flowConfig.copy(ruleDecision = RuleDecisionConfig(afterRuleDecisionSeconds.seconds)),
        )

        val text = gameConfigDifferenceText(
            resolver = resolver(withRuleDecision = true),
            ruleNames = RuleModuleDisplayNameRegistryImpl(),
            from = before,
            to = after,
        )
        val change = text.siblings.single { sibling ->
            val content = sibling.contents as? TranslatableContents ?: return@single false
            content.key == MinecraftRoomScreenKeys.CONFIG_VALUE_CHANGE &&
                (content.args[0] as Component).contents is TranslatableContents &&
                ((content.args[0] as Component).contents as TranslatableContents).key ==
                "mahjongcraft.room.config.field.rule_decision_base_seconds"
        }.contents as TranslatableContents

        assertEquals(beforeRuleDecisionSeconds.toString(), (change.args[1] as Component).string)
        assertEquals(afterRuleDecisionSeconds.toString(), (change.args[2] as Component).string)
    }

    /** 換規則時，除了規則本身，也列出新規則改過的設定，以及原規則改過、會恢復預設值的設定。沒有改過的設定不列出。 */
    @Test
    fun `a rule change lists new settings and the ones that return to their defaults`() {
        val before = GameConfig(RiichiRuleConfig(paoLiability = false))
        val after = before.copy(ruleConfig = ThreePlayerRiichiRuleConfig(paoLiability = false))

        val lines = differenceLines(before, after)

        assertEquals(
            expected = listOf(
                MinecraftRoomScreenKeys.RULE,
                "test.three.pao:true:false",
                MinecraftRoomScreenKeys.CONFIG_RESET_BY_RULE_CHANGE,
                "test.four.pao:false:true",
            ),
            actual = lines,
        )
    }

    /** 換規則前後都是預設值時，只列出規則變更。 */
    @Test
    fun `a rule change between defaults lists only the rule`() {
        val before = GameConfig(RiichiRuleConfig())

        assertEquals(listOf(MinecraftRoomScreenKeys.RULE), differenceLines(before, before.copy(ruleConfig = ThreePlayerRiichiRuleConfig())))
    }

    /**
     * 取得兩條規則之間差異清單的各行。
     *
     * @param before 變更前的設定。
     * @param after 變更後的設定。
     * @return 規則變更與標題為翻譯鍵，設定變更為「名稱:變更前:變更後」。
     */
    private fun differenceLines(before: GameConfig, after: GameConfig): List<String> {
        val text = gameConfigDifferenceText(
            resolver = twoRuleResolver(),
            ruleNames = RuleModuleDisplayNameRegistryImpl(),
            from = before,
            to = after,
        )
        return text.lines()
    }

    /** 依顯示順序取出各行，包含巢狀附加的文字。 */
    private fun Component.lines(): List<String> = siblings.flatMap { sibling ->
        val content = sibling.contents as? TranslatableContents
        val own = when (content?.key) {
            null -> null
            MinecraftRoomScreenKeys.CONFIG_VALUE_CHANGE -> {
                val (name, from, to) = content.args.map { it as Component }
                val nameKey = (name.contents as TranslatableContents).key
                if (nameKey == MinecraftRoomScreenKeys.RULE) nameKey else "$nameKey:${from.shownBoolean()}:${to.shownBoolean()}"
            }
            else -> content.key
        }
        listOfNotNull(own) + sibling.lines()
    }

    /** 布林值文字代表的值。 */
    private fun Component.shownBoolean(): Boolean = when (val key = (contents as TranslatableContents).key) {
        MinecraftRoomScreenKeys.TRUE -> true
        MinecraftRoomScreenKeys.FALSE -> false
        else -> error("not a boolean text: $key")
    }

    /** 建立登記四人與三人日麻、各有包牌設定的解析器。 */
    private fun twoRuleResolver(): GameConfigPresentationResolver {
        val modules = MahjongModuleRegistryImpl().apply {
            register(MahjongModuleDefinition(RiichiRuleConfig::class, "example:four") { config, id -> RiichiRuleModule(id, config) })
            register(MahjongModuleDefinition(ThreePlayerRiichiRuleConfig::class, "example:three") { config, id -> ThreePlayerRiichiRuleModule(id, config) })
            freeze()
        }
        val presentations = GameConfigPresentationRegistryImpl(RuleDecisionResolverRegistry()::findDefaultConfig).apply {
            register(
                definition = ruleDefinition(
                    name = "four",
                    default = ::RiichiRuleConfig,
                    read = { (it as RiichiRuleConfig).paoLiability },
                    update = { config, enabled -> (config as RiichiRuleConfig).copy(paoLiability = enabled) },
                ),
            )
            register(
                definition = ruleDefinition(
                    name = "three",
                    default = ::ThreePlayerRiichiRuleConfig,
                    read = { (it as ThreePlayerRiichiRuleConfig).paoLiability },
                    update = { config, enabled -> (config as ThreePlayerRiichiRuleConfig).copy(paoLiability = enabled) },
                ),
            )
            freeze()
        }
        return GameConfigPresentationResolver(presentations, modules)
    }

    /**
     * 建立只有包牌設定的規則呈現定義。
     *
     * @param name 規則與欄位 ID 中的名稱。
     * @param default 建立規則預設設定。
     * @param read 讀取包牌設定。
     * @param update 修改包牌設定。
     * @return 呈現定義。
     */
    private fun ruleDefinition(
        name: String,
        default: () -> MahjongRuleConfig,
        read: (MahjongRuleConfig) -> Boolean,
        update: (MahjongRuleConfig, Boolean) -> MahjongRuleConfig,
    ): GameConfigPresentationDefinition = GameConfigPresentationDefinition(
        ruleModuleId = "example:$name",
        descriptionTranslationKey = "test.$name.description",
        selectable = true,
        defaultRuleConfig = default,
        categories = listOf(GameConfigCategoryDefinition(id = "example:$name", nameTranslationKey = "test.$name.title")),
        fields = listOf(
            element = GameConfigFieldDefinition(
                id = "example:$name/pao",
                categoryId = "example:$name",
                nameTranslationKey = "test.$name.pao",
                descriptionTranslationKey = "test.$name.pao.description",
                editor = GameConfigEditorSpec.BooleanToggle,
                isEditable = true,
                read = { GameConfigPresentationValue.BooleanValue(read(it.ruleConfig)) },
                update = { config, value -> config.copy(ruleConfig = update(config.ruleConfig, (value as GameConfigPresentationValue.BooleanValue).enabled)) },
            ),
        ),
    )

    /** 建立指定是否提供規則選擇時間的第三方設定解析器。 */
    private fun resolver(withRuleDecision: Boolean = false): GameConfigPresentationResolver {
        val modules = MahjongModuleRegistryImpl().apply {
            register(
                definition = MahjongModuleDefinition(
                    id = "example:rule",
                    configClass = RiichiRuleConfig::class,
                    factory = { config, id -> RiichiRuleModule(id, config) },
                ),
            )
            freeze()
        }
        val ruleDecisionResolvers = RuleDecisionResolverRegistry().apply {
            if (withRuleDecision) register(TestRuleDecisionResolver)
        }
        val presentations = GameConfigPresentationRegistryImpl(ruleDecisionResolvers::findDefaultConfig).apply {
            register(
                definition = GameConfigPresentationDefinition(
                    ruleModuleId = "example:rule",
                    descriptionTranslationKey = "example.rule.description",
                    selectable = true,
                    defaultRuleConfig = ::RiichiRuleConfig,
                    categories = emptyList(),
                    fields = emptyList(),
                ),
            )
            freeze()
        }
        return GameConfigPresentationResolver(presentations, modules)
    }

    private object TestRuleDecisionResolver : RuleDecisionResolver {
        override val ruleModuleId: String = "example:rule"
        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = error("not used")

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = error("not used")
    }
}
