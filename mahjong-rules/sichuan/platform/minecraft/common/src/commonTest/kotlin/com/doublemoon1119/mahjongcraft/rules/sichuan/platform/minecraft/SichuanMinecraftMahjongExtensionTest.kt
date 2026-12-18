package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.standardAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PublicPlayerIndicatorDisplayRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigVariantResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server.SichuanRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanVariant
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證四川麻將在 Minecraft 登記的開局選擇名稱、結算番種文字與設定畫面的玩法。 */
class SichuanMinecraftMahjongExtensionTest {
    /** 換三張、棄三張、定缺三個步驟與三種定缺花色都有名稱。 */
    @Test
    fun `every opening step and void suit option has a name`() {
        val registry = RuleDecisionDisplayNameRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerRuleDecisionDisplayNames(this) }

        assertEquals(expected = SichuanTranslationKeys.DECISION_EXCHANGE_THREE, actual = registry.find(SichuanRuleDecisionResolver.EXCHANGE_STEP))
        assertEquals(expected = SichuanTranslationKeys.DECISION_DISCARD_THREE, actual = registry.find(SichuanRuleDecisionResolver.DISCARD_THREE_STEP))
        assertEquals(expected = SichuanTranslationKeys.DECISION_VOID_SUIT, actual = registry.find(SichuanRuleDecisionResolver.VOID_SUIT_STEP))
        Tile.Suit.entries.forEach { suit -> assertTrue(registry.find(SichuanPublicIndicatorIds.voidSuitOption(suit)) != null, "Missing void suit name: $suit") }
    }

    /** 定缺選項卡片與座位上的定缺標記都畫出那一門的一到九。 */
    @Test
    fun `void suit options and indicators show the suit from one to nine`() {
        val names = RuleDecisionDisplayNameRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerRuleDecisionDisplayNames(this) }
        val indicators = PublicPlayerIndicatorDisplayRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerPublicPlayerIndicatorDisplays(this) }

        Tile.Suit.entries.forEach { suit ->
            val optionId = SichuanPublicIndicatorIds.voidSuitOption(suit)
            val expected = TileFaceRange(Tile.Numeric(suit, 1).standardAssetKey(), Tile.Numeric(suit, 9).standardAssetKey())
            assertEquals(expected = expected, actual = names.findPreviewTileRange(optionId))
            val display = assertNotNull(indicators.find(optionId))
            assertEquals(expected = SichuanTranslationKeys.VOID_SUIT_INDICATOR, actual = display.translationKey)
            assertEquals(expected = expected, actual = display.tileRange)
        }
    }

    /** 番種條目寫出番種名稱與番數；天胡沒有番數，改寫封頂並強調。 */
    @Test
    fun `fan entries show their name and fan or the cap`() {
        val entries = SichuanWinSettlementDetailTexts.fanText.entries(
            entries = listOf(
                WinSettlementDetailEntry(SichuanWinSettlementIds.fan(SichuanFanType.FULL_FLUSH), WinSettlementQuantity(SichuanWinSettlementIds.FAN_UNIT, 2)),
                WinSettlementDetailEntry(SichuanWinSettlementIds.fan(SichuanFanType.HEAVENLY_WIN)),
            ),
        ).entries

        assertEquals(
            expected = listOf(
                PresentationValue.EntryListValue.Entry(
                    translationKey = SichuanFanTranslationKeys.keyFor(SichuanFanType.FULL_FLUSH),
                    trailingTranslationKey = SichuanTranslationKeys.SETTLEMENT_FAN_COUNT,
                    trailingTranslationArgument = "2",
                ),
                PresentationValue.EntryListValue.Entry(
                    translationKey = SichuanFanTranslationKeys.keyFor(SichuanFanType.HEAVENLY_WIN),
                    trailingTranslationKey = SichuanTranslationKeys.SETTLEMENT_FAN_CAP,
                    emphasis = EntryEmphasis.HIGHLIGHTED,
                ),
            ),
            actual = entries,
        )
    }

    /** 每個番種的結算條目都對應到名稱 key。 */
    @Test
    fun `every fan entry has a name`() {
        SichuanWinSettlementIds.ALL_FAN_IDS.forEach { id -> assertTrue(SichuanFanTranslationKeys.keyForEntry(id) != null, "Missing fan name: $id") }
    }

    /** 選擇棄三張的玩法時，鎖定的值寫回設定後不承認七對、一定要定缺。 */
    @Test
    fun `the discard three variant locks seven pairs off and the void suit on`() {
        val presentation = sichuanGameConfigPresentation()
        val variant = presentation.variants.single { it.id == SichuanGameConfigIds.DISCARD_THREE_VARIANT }
        val start = GameConfig(SichuanRuleConfig(voidSuit = false))

        val applied = (variant.identifyingValues + variant.lockedFields.mapValues { (_, locked) -> locked.value }).entries
            .fold(start) { config, (fieldId, value) -> checkNotNull(presentation.field(fieldId).update)(config, value) }

        val rule = applied.ruleConfig as SichuanRuleConfig
        assertEquals(expected = SichuanVariant.DISCARD_THREE, actual = rule.variant)
        assertEquals(expected = false, actual = rule.sevenPairs)
        assertEquals(expected = true, actual = rule.voidSuit)
    }

    /** 玩法依序是換三張、棄三張、不換三張；預設設定是換三張，不顯示成通用的「標準」。 */
    @Test
    fun `the exchange three variant is the standard variant`() {
        val presentation = sichuanGameConfigPresentation()

        assertEquals(
            expected = listOf(SichuanGameConfigIds.THREE_TILE_EXCHANGE_VARIANT, SichuanGameConfigIds.DISCARD_THREE_VARIANT, SichuanGameConfigIds.NO_EXCHANGE_VARIANT),
            actual = GameConfigVariantResolver.options(presentation).map { it.id },
        )
        assertEquals(SichuanGameConfigIds.THREE_TILE_EXCHANGE_VARIANT, GameConfigVariantResolver.current(presentation, GameConfig(SichuanRuleConfig())).id)
        GameConfigVariantResolver.requireDistinctVariants(presentation)
    }

    private fun GameConfigPresentationDefinition.field(id: String) = fields.single { it.id == id }
}
