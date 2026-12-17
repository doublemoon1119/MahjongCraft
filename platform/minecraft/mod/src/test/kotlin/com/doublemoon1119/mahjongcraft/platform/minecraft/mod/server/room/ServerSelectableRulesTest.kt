package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RuleDecisionDefaults
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ServerSelectableRulesTest {
    /** 伺服器設定。 */
    private val configState = MinecraftServerConfigState()

    /** 受測的開放規則。 */
    private val rules = ServerSelectableRules(
        configState = configState,
        presentations = GameConfigPresentationRegistryImpl(RuleDecisionDefaults.NONE).apply {
            register(presentation(RiichiRuleModuleIds.RIICHI, ::RiichiRuleConfig))
            register(presentation(TaiwanRuleModuleIds.TAIWAN, ::TaiwanRuleConfig))
            freeze()
        },
        moduleRegistry = MahjongModuleRegistryImpl().apply {
            registerBundledRuleModules(this)
            freeze()
        },
        defaultGameConfigProvider = { GameConfig(RiichiRuleConfig()) },
    )

    /** 沒有設定時新房間照用原本的預設規則，所有規則都開放。 */
    @Test
    fun `without a list new rooms keep the default rule`() {
        assertIs<RiichiRuleConfig>(rules.newRoomConfig().ruleConfig)
        assertTrue(rules.isOpen(GameConfig(TaiwanRuleConfig())))
    }

    /** 預設規則沒開放時，新房間改用第一條開放的規則，關掉的規則不能用。 */
    @Test
    fun `a closed default rule is replaced by the first open rule`() {
        configState.replace(MinecraftServerConfig(selectableRuleModuleIds = listOf(TaiwanRuleModuleIds.TAIWAN)))

        assertIs<TaiwanRuleConfig>(rules.newRoomConfig().ruleConfig)
        assertFalse(rules.isOpen(GameConfig(RiichiRuleConfig())))
        assertEquals(listOf(TaiwanRuleModuleIds.TAIWAN), rules.current().openRuleModuleIds)
    }

    /** 重新載入設定後立刻用新的開放清單。 */
    @Test
    fun `a reloaded list takes effect immediately`() {
        configState.replace(MinecraftServerConfig(selectableRuleModuleIds = listOf(TaiwanRuleModuleIds.TAIWAN)))
        configState.reset()

        assertTrue(rules.isOpen(GameConfig(RiichiRuleConfig())))
    }

    private companion object {
        /**
         * 建立可選規則的設定呈現。
         *
         * @param ruleModuleId 規則模組 ID。
         * @param defaultRuleConfig 規則的預設設定。
         * @return 設定呈現。
         */
        fun presentation(ruleModuleId: String, defaultRuleConfig: () -> MahjongRuleConfig) = GameConfigPresentationDefinition(
            ruleModuleId = ruleModuleId,
            descriptionTranslationKey = "test.rule.description",
            selectable = true,
            defaultRuleConfig = defaultRuleConfig,
            categories = emptyList(),
            fields = emptyList(),
        )
    }
}
