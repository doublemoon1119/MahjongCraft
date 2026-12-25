package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongShowcaseTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證香港麻將例牌的展示理由都對得上內建展示定義。 */
class HongKongWinCelebrationShowcasesTest {
    private val registry = WinCelebrationShowcaseRegistryImpl().apply { HongKongMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }

    /** 每個有展示理由的例牌番種都有登記的內建展示，且沒有多餘的展示。 */
    @Test
    fun `every limit hand cue has a registered showcase`() {
        val cues = HongKongWinCelebrationCueIds.limitHandTypes.map(HongKongWinCelebrationCueIds::limitHand)

        cues.forEach { cue -> assertNotNull(registry.find(cue), "No showcase for $cue") }
        assertEquals(cues.toSet(), registry.cueKeys.toSet())
    }

    /** 展示使用的標題 key 正好是語系檔測試檢查的那一組，每個例牌各用一個。 */
    @Test
    fun `showcase titles use exactly the listed translation keys`() {
        val titles = hongKongWinCelebrationShowcases().map { it.titleTranslationKey }

        assertEquals(titles.size, titles.toSet().size)
        assertEquals(HongKongShowcaseTranslationKeys.ALL, titles.toSet())
    }

    /** 內建香港麻將展示的 ID、標題 key 與貼圖都放在香港麻將專屬的命名下，並使用八秒正式展示。 */
    @Test
    fun `scopes built ins to hongkong`() {
        val definition = assertNotNull(registry.find("mahjongcraft:hongkong/limit_hand/big_four_winds"))

        assertEquals("mahjongcraft.hongkong.showcase.big_four_winds", definition.titleTranslationKey)
        assertEquals("mahjongcraft:textures/showcase/hongkong/big_four_winds.png", definition.titleImageResourceId)
        assertEquals(160, definition.showcaseDurationTicks)
        assertEquals(true, registry.cueKeys.all { it.startsWith("mahjongcraft:hongkong/limit_hand/") })
    }

    /** 多個展示理由時挑優先序最高的內建展示。 */
    @Test
    fun `selects the highest limit hand showcase`() {
        assertEquals(
            expected = "mahjongcraft:hongkong/limit_hand/all_honors",
            actual = registry.select(listOf("mahjongcraft:hongkong/limit_hand/nine_gates", "mahjongcraft:hongkong/limit_hand/all_honors"))?.cueKey,
        )
    }

    /** 內建展示全部讓仍在本局中的玩家等它播完。 */
    @Test
    fun `built in showcases pause the continuing round`() {
        assertEquals(true, registry.pausesContinuingRound(listOf(listOf("mahjongcraft:hongkong/limit_hand/big_four_winds"))))
    }
}
