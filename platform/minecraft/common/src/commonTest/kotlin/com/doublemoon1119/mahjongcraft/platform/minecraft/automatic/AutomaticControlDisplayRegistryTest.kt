package com.doublemoon1119.mahjongcraft.platform.minecraft.automatic

import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.AutomaticControlRuleDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.automatic.v0.BuiltInAutomaticControlTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BuiltInMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.SichuanMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
/** 驗證自動操作顯示 registry 的登記、驗證與凍結契約。 */
class AutomaticControlDisplayRegistryTest {
    /** 驗證內建項目的翻譯鍵及固定順序。 */
    @Test
    fun `built-in automatic controls have stable displays`() {
        val registry = AutomaticControlDisplayRegistryImpl().apply {
            BuiltInMinecraftMahjongExtension.registerAutomaticControlDisplays(this)
            freeze()
        }

        assertEquals(
            expected = MinecraftClientConfigScreenKeys.AUTO_SORT_HAND,
            actual = registry.find(null, BuiltInMinecraftAutomaticControlIds.AUTO_SORT_HAND)?.labelTranslationKey,
        )
        assertEquals(10, registry.find(null, BuiltInAutomaticControlIds.AUTO_WIN)?.displayOrder)
        assertEquals(20, registry.find(null, BuiltInAutomaticControlIds.DECLINE_CALLS)?.displayOrder)
        assertEquals(30, registry.find(null, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI)?.displayOrder)
        assertTrue(registry.isFrozen)
    }

    /** 驗證非法 ID、空白翻譯鍵、重複 ID 與凍結後登記都會失敗。 */
    @Test
    fun `registry rejects invalid duplicate and late registrations`() {
        val registry = AutomaticControlDisplayRegistryImpl()
        val display = AutomaticControlDisplay("example.label", "example.description", 5)

        assertFailsWith<IllegalArgumentException> { registry.register(AutomaticControlDisplayDefinition("invalid", display)) }
        assertFailsWith<IllegalArgumentException> { AutomaticControlDisplay(" ", "example.description", 5) }
        assertFailsWith<IllegalArgumentException> { AutomaticControlDisplay("example.label", " ", 5) }

        registry.register(AutomaticControlDisplayDefinition("example:control", display))
        assertFailsWith<IllegalArgumentException> { registry.register(AutomaticControlDisplayDefinition("example:control", display)) }
        assertNull(registry.find(null, "example:missing"))

        registry.freeze()
        assertFailsWith<IllegalStateException> { registry.register(AutomaticControlDisplayDefinition("example:late", display)) }
    }

    /** 日麻把摸到就打稱為摸切。台麻、第三方規則與不在對局中時使用中立名稱，排列順序不變。 */
    @Test
    fun `rules override automatic control names only for their own tables`() {
        val registry = AutomaticControlDisplayRegistryImpl().apply {
            BuiltInMinecraftMahjongExtension.registerAutomaticControlDisplays(this)
            RiichiMinecraftMahjongExtension.registerAutomaticControlDisplays(this)
        }

        val riichi = assertNotNull(registry.find(RiichiRuleModuleIds.THREE_PLAYER, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))
        val neutral = assertNotNull(registry.find(TaiwanRuleModuleIds.TAIWAN, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))
        assertEquals(RiichiTranslationKeys.AUTOMATIC_CONTROL_TSUMOGIRI, riichi.labelTranslationKey)
        assertEquals(BuiltInAutomaticControlTranslationKeys.AUTO_TSUMOGIRI, neutral.labelTranslationKey)
        assertEquals(neutral.displayOrder, riichi.displayOrder)
        assertEquals(neutral, registry.find(null, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))
        assertEquals(neutral, registry.find("example:rule", BuiltInAutomaticControlIds.AUTO_TSUMOGIRI))
        assertFailsWith<IllegalArgumentException> {
            registry.register(AutomaticControlRuleDisplayDefinition(RiichiRuleModuleIds.RIICHI, BuiltInAutomaticControlIds.AUTO_TSUMOGIRI, riichi))
        }
    }

    /** 四川麻將與三人日麻沒有吃，「不吃碰槓」改叫「不碰槓」；四人日麻與台麻沿用中立名稱，排列順序不變。 */
    @Test
    fun `rules without chi rename decline calls`() {
        val registry = AutomaticControlDisplayRegistryImpl().apply {
            BuiltInMinecraftMahjongExtension.registerAutomaticControlDisplays(this)
            RiichiMinecraftMahjongExtension.registerAutomaticControlDisplays(this)
            SichuanMinecraftMahjongExtension.registerAutomaticControlDisplays(this)
        }
        fun find(ruleModuleId: String) = assertNotNull(registry.find(ruleModuleId, BuiltInAutomaticControlIds.DECLINE_CALLS))

        val sichuan = find(SichuanRuleModuleIds.SICHUAN)
        val threePlayer = find(RiichiRuleModuleIds.THREE_PLAYER)
        val neutral = find(TaiwanRuleModuleIds.TAIWAN)
        assertEquals(SichuanTranslationKeys.AUTOMATIC_CONTROL_DECLINE_CALLS, sichuan.labelTranslationKey)
        assertEquals(SichuanTranslationKeys.AUTOMATIC_CONTROL_DECLINE_CALLS_DESCRIPTION, sichuan.descriptionTranslationKey)
        assertEquals(RiichiTranslationKeys.THREE_PLAYER_AUTOMATIC_CONTROL_DECLINE_CALLS, threePlayer.labelTranslationKey)
        assertEquals(RiichiTranslationKeys.THREE_PLAYER_AUTOMATIC_CONTROL_DECLINE_CALLS_DESCRIPTION, threePlayer.descriptionTranslationKey)
        assertEquals(BuiltInAutomaticControlTranslationKeys.DECLINE_CALLS, neutral.labelTranslationKey)
        assertEquals(neutral, find(RiichiRuleModuleIds.RIICHI))
        assertEquals(listOf(neutral.displayOrder), listOf(sichuan, threePlayer).map { it.displayOrder }.distinct())
    }
}
