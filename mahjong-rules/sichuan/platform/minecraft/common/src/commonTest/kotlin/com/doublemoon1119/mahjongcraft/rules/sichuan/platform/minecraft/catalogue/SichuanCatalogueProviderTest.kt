package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0.BuiltInRuleCatalogueCategoryIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring.SichuanFanType
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證四川麻將圖鑑的分頁。 */
class SichuanCatalogueProviderTest {
    private val catalogue = checkNotNull(SichuanCatalogueProvider().catalogue(SichuanRuleConfig()))

    /** 基本玩法之後依序是平胡、1 到 4 番、加番與封頂。 */
    @Test
    fun `fan pages follow the basics in fan order`() {
        assertEquals(
            expected = listOf(BuiltInRuleCatalogueCategoryIds.BASICS) + SichuanCatalogueCategory.entries.map { it.id },
            actual = catalogue.categories.map { it.id },
        )
    }

    /** 牌型依番數分頁，加番項目在加番頁，天胡、地胡在封頂頁，每一頁都有條目。 */
    @Test
    fun `each fan sits on the page of its fan count`() {
        val pageOf = SichuanFanType.entries.associateWith { type ->
            catalogue.entries.single { it.id.endsWith("/fan/${type.name.lowercase()}") }.categoryId
        }

        assertEquals(SichuanCatalogueCategory.Plain.id, pageOf.getValue(SichuanFanType.PLAIN))
        assertEquals(SichuanCatalogueCategory.Fan1.id, pageOf.getValue(SichuanFanType.ALL_PUNGS))
        assertEquals(SichuanCatalogueCategory.Fan2.id, pageOf.getValue(SichuanFanType.FULL_FLUSH))
        assertEquals(SichuanCatalogueCategory.Fan3.id, pageOf.getValue(SichuanFanType.FULL_FLUSH_ALL_PUNGS))
        assertEquals(SichuanCatalogueCategory.Fan4.id, pageOf.getValue(SichuanFanType.FULL_FLUSH_SEVEN_PAIRS))
        assertEquals(SichuanCatalogueCategory.Bonus.id, pageOf.getValue(SichuanFanType.ROOT))
        assertEquals(SichuanCatalogueCategory.Cap.id, pageOf.getValue(SichuanFanType.HEAVENLY_WIN))
        assertEquals(SichuanCatalogueCategory.entries.map { it.id }.toSet(), pageOf.values.toSet())
    }
}
