package com.doublemoon1119.mahjongcraft.platform.minecraft.sound

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.BuiltInGameActionSoundIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.sound.v0.GameActionSoundPresentation
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiGameActionVoiceSoundIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
/** 驗證規則動作語音的映射、凍結與安全靜音行為。 */
class GameActionSoundPresentationRegistryTest {
    /** 內建日麻的立直與自摸應解析至各自語音，拔北語音只登記於三人日麻。 */
    @Test
    fun `built-in riichi actions resolve their voice sounds`() {
        val registry = GameActionSoundPresentationRegistryImpl().apply {
            RiichiMinecraftMahjongExtension.registerGameActionSounds(this)
            freeze()
        }

        assertEquals(
            expected = RiichiGameActionVoiceSoundIds.RIICHI,
            actual = registry.find(RiichiRuleModuleIds.RIICHI, GameAction.Extension(RiichiGameAction.Riichi))?.soundId,
        )
        assertEquals(
            expected = RiichiGameActionVoiceSoundIds.TSUMO,
            actual = registry.find(RiichiRuleModuleIds.RIICHI, GameAction.Tsumo)?.soundId,
        )
        val pullNorth = GameAction.Extension(RiichiGameAction.PullNorth)
        assertEquals(
            expected = RiichiGameActionVoiceSoundIds.PULL_NORTH,
            actual = registry.find(RiichiRuleModuleIds.THREE_PLAYER, pullNorth)?.soundId,
        )
        assertNull(registry.find(RiichiRuleModuleIds.RIICHI, pullNorth))
        assertNull(registry.find(TaiwanRuleModuleIds.TAIWAN, GameAction.Tsumo))
    }

    /** 重複映射與凍結後新增映射都必須立即失敗。 */
    @Test
    fun `duplicate and late registrations fail`() {
        val registry = GameActionSoundPresentationRegistryImpl()
        val definition = GameActionSoundDefinition(
            ruleModuleId = "example:rule",
            actionId = BuiltInGameActionSoundIds.TSUMO,
            presentation = GameActionSoundPresentation("example:voice.tsumo"),
        )
        registry.register(definition)
        assertFailsWith<IllegalArgumentException> { registry.register(definition) }
        registry.freeze()
        assertTrue(registry.isFrozen)
        assertFailsWith<IllegalStateException> {
            registry.register(definition.copy(actionId = BuiltInGameActionSoundIds.RON))
        }
    }
}
