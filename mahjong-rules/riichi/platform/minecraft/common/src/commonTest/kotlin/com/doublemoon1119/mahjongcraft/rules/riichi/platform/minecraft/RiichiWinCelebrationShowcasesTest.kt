package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinCelebrationCueResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiPointResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuResult
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.achievement.RiichiAchievementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.catalogue.RiichiCatalogueCategory
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.catalogue.RiichiCatalogueYaku
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiShowcaseTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證日麻役滿的展示理由都對得上內建展示定義。 */
class RiichiWinCelebrationShowcasesTest {
    /** 每個役滿與雙倍役滿役種解析出的展示理由都有登記的內建展示。 */
    @Test
    fun `every yakuman resolves to a registered showcase`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }
        val yakuman = RiichiCatalogueYaku.entries.filter {
            it.category == RiichiCatalogueCategory.Yakuman || it.category == RiichiCatalogueCategory.DoubleYakuman
        }

        yakuman.forEach { definition ->
            val result = RiichiHandValueResult(
                yakuResults = listOf(RiichiYakuResult.yakuman(definition.type)),
                totalHan = -1,
                totalFu = 0,
                pointResult = RiichiPointResult.Ron(32_000),
            )
            val cue = RiichiWinCelebrationCueResolver.resolve(result).single()
            assertNotNull(registry.find(cue), "No showcase for ${definition.type}: $cue")
        }
    }

    /** 展示理由與目錄的役滿分類涵蓋同一組役滿役種。役滿成就涵蓋其中非古役的部分。 */
    @Test
    fun `cue achievement and catalogue yakuman sets match`() {
        val catalogue = RiichiCatalogueYaku.entries
            .filter { it.category == RiichiCatalogueCategory.Yakuman || it.category == RiichiCatalogueCategory.DoubleYakuman }
            .map { it.type }
            .toSet()

        assertEquals(catalogue, RiichiWinCelebrationCueIds.yakumanTypes)
        // 古役役滿不設成就。
        assertEquals(catalogue.filterNot { it.isLocal }.toSet(), RiichiAchievementIds.yakumanTypes + RiichiAchievementIds.doubleYakumanTypes)
    }

    /** 展示使用的標題 key 正好是語系檔測試檢查的那一組，每個役滿各用一個。 */
    @Test
    fun `showcase titles use exactly the listed translation keys`() {
        val titles = riichiWinCelebrationShowcases().map { it.titleTranslationKey }

        assertEquals(titles.size, titles.toSet().size)
        assertEquals(RiichiShowcaseTranslationKeys.ALL, titles.toSet())
    }

    /** 內建 definition 使用八秒正式展示。 */
    @Test
    fun `registers built ins with eight second showcase`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }

        assertEquals(160, assertNotNull(registry.find("mahjongcraft:riichi/yakuman/kokushi_musou")).showcaseDurationTicks)
    }

    /** 內建日麻展示的 ID、標題 key 與貼圖都放在日麻專屬的命名下。 */
    @Test
    fun `scopes built ins to riichi`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }
        val definition = assertNotNull(registry.find("mahjongcraft:riichi/yakuman/daisuushii"))

        assertEquals("mahjongcraft.riichi.showcase.daisuushii", definition.titleTranslationKey)
        assertEquals("mahjongcraft:textures/showcase/riichi/daisuushii.png", definition.titleImageResourceId)
        assertEquals(true, registry.cueKeys.all { it.startsWith("mahjongcraft:riichi/yakuman/") })
    }

    /** 多個展示理由時挑優先序最高的內建展示。內建順序與役滿倍數一致。 */
    @Test
    fun `selects the highest yakuman showcase`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }

        assertEquals(
            expected = "mahjongcraft:riichi/yakuman/daisuushii",
            actual = registry.select(listOf("mahjongcraft:riichi/yakuman/daisangen", "mahjongcraft:riichi/yakuman/daisuushii"))?.cueKey,
        )
    }

    /** 內建展示全部讓仍在本局中的玩家等它播完。 */
    @Test
    fun `built in showcases pause the continuing round`() {
        val registry = WinCelebrationShowcaseRegistryImpl().apply { RiichiMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }

        assertEquals(true, registry.pausesContinuingRound(listOf(listOf("mahjongcraft:riichi/yakuman/daisangen"))))
    }
}
