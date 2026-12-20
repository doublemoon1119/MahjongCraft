package com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.TaiwanWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.platform.minecraft.text.TaiwanShowcaseTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證台灣麻將大牌的展示理由都對得上內建展示定義。 */
class TaiwanWinCelebrationShowcasesTest {
    private val registry = WinCelebrationShowcaseRegistryImpl().apply { TaiwanMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }

    /** 每個有展示理由的大牌台種都有登記的內建展示，且沒有多餘的展示。 */
    @Test
    fun `every big hand cue has a registered showcase`() {
        val cues = TaiwanWinCelebrationCueIds.bigHandTypes.map(TaiwanWinCelebrationCueIds::bigHand)

        cues.forEach { cue -> assertNotNull(registry.find(cue), "No showcase for $cue") }
        assertEquals(cues.toSet(), registry.cueKeys.toSet())
    }

    /** 展示使用的標題 key 正好是語系檔測試檢查的那一組，每個大牌各用一個。 */
    @Test
    fun `showcase titles use exactly the listed translation keys`() {
        val titles = taiwanWinCelebrationShowcases().map { it.titleTranslationKey }

        assertEquals(titles.size, titles.toSet().size)
        assertEquals(TaiwanShowcaseTranslationKeys.ALL, titles.toSet())
    }

    /** 內建台灣麻將展示的 ID、標題 key 與貼圖都放在台灣麻將專屬的命名下，並使用八秒正式展示。 */
    @Test
    fun `scopes built ins to taiwan`() {
        val definition = assertNotNull(registry.find("mahjongcraft:taiwan/big_hand/big_winds"))

        assertEquals("mahjongcraft.taiwan.showcase.big_winds", definition.titleTranslationKey)
        assertEquals("mahjongcraft:textures/showcase/taiwan/big_winds.png", definition.titleImageResourceId)
        assertEquals(160, definition.showcaseDurationTicks)
        assertEquals(true, registry.cueKeys.all { it.startsWith("mahjongcraft:taiwan/big_hand/") })
    }

    /** 多個展示理由時挑優先序最高的內建展示。 */
    @Test
    fun `selects the highest big hand showcase`() {
        assertEquals(
            expected = "mahjongcraft:taiwan/big_hand/heavenly_win",
            actual = registry.select(listOf("mahjongcraft:taiwan/big_hand/big_dragons", "mahjongcraft:taiwan/big_hand/heavenly_win"))?.cueKey,
        )
    }

    /** 內建展示全部讓仍在本局中的玩家等它播完。 */
    @Test
    fun `built in showcases pause the continuing round`() {
        assertEquals(true, registry.pausesContinuingRound(listOf(listOf("mahjongcraft:taiwan/big_hand/big_winds"))))
    }
}
