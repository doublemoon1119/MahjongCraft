package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.BuiltInExhaustiveDrawReasonTranslationKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawReasonDisplayNameDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawSettlementStatusLabels
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.ExhaustiveDrawSettlementStatusLabelsDefinition
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.RiichiMinecraftMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
/** 驗證流局原因顯示名稱 registry 的完整 ID 與凍結契約。 */
class ExhaustiveDrawReasonDisplayNameRegistryTest {
    @Test
    fun `registers every built-in riichi reason with a stable translation key`() {
        val registry = ExhaustiveDrawReasonDisplayNameRegistryImpl()

        RiichiMinecraftMahjongExtension.registerExhaustiveDrawReasonDisplayNames(registry)

        assertEquals(BuiltInExhaustiveDrawReasonTranslationKeys.NORMAL, registry.find(RiichiExhaustiveDrawReason.Normal.id))
        assertEquals(RiichiTranslationKeys.ACTION_KYUUSHU_KYUUHAI, registry.find(RiichiExhaustiveDrawReason.KyuushuKyuuhai.id))
        assertEquals(RiichiTranslationKeys.EXHAUSTIVE_DRAW_SUUFON_RENDA, registry.find(RiichiExhaustiveDrawReason.SuufonRenda.id))
        assertEquals(RiichiTranslationKeys.EXHAUSTIVE_DRAW_SUUKAN_NAGARE, registry.find(RiichiExhaustiveDrawReason.SuukanNagare.id))
        assertEquals(RiichiTranslationKeys.EXHAUSTIVE_DRAW_SUUCHA_RIICHI, registry.find(RiichiExhaustiveDrawReason.SuuchaRiichi.id))
        assertEquals(RiichiTranslationKeys.EXHAUSTIVE_DRAW_SANCHA_HOU, registry.find(RiichiExhaustiveDrawReason.SanchaHou.id))
    }

    @Test
    fun `requires namespaced IDs and rejects registrations after freeze`() {
        val registry = ExhaustiveDrawReasonDisplayNameRegistryImpl()

        assertFailsWith<IllegalArgumentException> {
            registry.register(ExhaustiveDrawReasonDisplayNameDefinition("custom_reason", "example.reason"))
        }
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition("example:custom_reason", "example.reason"))
        registry.freeze()

        assertTrue(registry.isFrozen)
        assertFailsWith<IllegalStateException> {
            registry.register(ExhaustiveDrawReasonDisplayNameDefinition("example:another_reason", "example.another_reason"))
        }
    }

    /** 流局原因可另外登記玩家結算身分用語。未登記時查無結果，重複登記會失敗。 */
    @Test
    fun `settlement status labels are registered per reason`() {
        val labels = ExhaustiveDrawSettlementStatusLabels(beneficiaryTranslationKey = "test.tenpai", othersTranslationKey = "test.noten")
        val registry = ExhaustiveDrawReasonDisplayNameRegistryImpl().apply { register(ExhaustiveDrawSettlementStatusLabelsDefinition("example:draw", labels)) }

        assertEquals(labels, registry.findSettlementStatusLabels("example:draw"))
        assertNull(registry.findSettlementStatusLabels("example:other"))
        assertEquals(setOf("example:draw"), registry.settlementStatusReasonIds)
        assertEquals(setOf("example:draw"), registry.registrationKeys)
        assertFailsWith<IllegalArgumentException> { registry.register(ExhaustiveDrawSettlementStatusLabelsDefinition("example:draw", labels)) }
    }

    /** 用語 ID 快照不隨後續登記而改變，也不混入只有名稱的原因。 */
    @Test
    fun `settlement status reason ids are detached from later registrations`() {
        val registry = ExhaustiveDrawReasonDisplayNameRegistryImpl()
        val snapshot = registry.settlementStatusReasonIds
        registry.register(ExhaustiveDrawReasonDisplayNameDefinition("example:name", "example.name"))
        registry.register(
            definition = ExhaustiveDrawSettlementStatusLabelsDefinition(
                reasonId = "example:status",
                labels = ExhaustiveDrawSettlementStatusLabels("example.yes", "example.no"),
            ),
        )

        assertEquals(emptySet(), snapshot)
        assertEquals(setOf("example:status"), registry.settlementStatusReasonIds)
    }
}
