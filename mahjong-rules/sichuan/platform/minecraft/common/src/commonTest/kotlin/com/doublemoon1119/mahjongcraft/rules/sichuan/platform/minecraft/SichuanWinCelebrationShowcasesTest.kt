package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanShowcaseTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證四川麻將大牌的展示理由都對得上內建展示定義。 */
class SichuanWinCelebrationShowcasesTest {
    private val registry = WinCelebrationShowcaseRegistryImpl().apply { SichuanMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }

    /** 每個有展示理由的大牌番種都有登記的內建展示，且沒有多餘的展示。 */
    @Test
    fun `every big hand cue has a registered showcase`() {
        val cues = SichuanWinCelebrationCueIds.bigHandTypes.map(SichuanWinCelebrationCueIds::bigHand)

        cues.forEach { cue -> assertNotNull(registry.find(cue), "No showcase for $cue") }
        assertEquals(cues.toSet(), registry.cueKeys.toSet())
    }

    /** 展示使用的標題 key 正好是語系檔測試檢查的那一組，每個大牌各用一個。 */
    @Test
    fun `showcase titles use exactly the listed translation keys`() {
        val titles = sichuanWinCelebrationShowcases().map { it.titleTranslationKey }

        assertEquals(titles.size, titles.toSet().size)
        assertEquals(SichuanShowcaseTranslationKeys.ALL, titles.toSet())
    }

    /** 內建四川麻將展示的 ID、標題 key 與貼圖都放在四川麻將專屬的命名下，並使用八秒正式展示。 */
    @Test
    fun `scopes built ins to sichuan`() {
        val definition = assertNotNull(registry.find("mahjongcraft:sichuan/big_hand/earthly_win"))

        assertEquals("mahjongcraft.sichuan.showcase.earthly_win", definition.titleTranslationKey)
        assertEquals("mahjongcraft:textures/showcase/sichuan/earthly_win.png", definition.titleImageResourceId)
        assertEquals(160, definition.showcaseDurationTicks)
        assertEquals(true, registry.cueKeys.all { it.startsWith("mahjongcraft:sichuan/big_hand/") })
    }

    /** 多個展示理由時挑優先序最高的內建展示。 */
    @Test
    fun `selects the highest big hand showcase`() {
        assertEquals(
            expected = "mahjongcraft:sichuan/big_hand/full_flush_seven_pairs",
            actual = registry.select(listOf("mahjongcraft:sichuan/big_hand/two_five_eight_all_pungs", "mahjongcraft:sichuan/big_hand/full_flush_seven_pairs"))?.cueKey,
        )
    }

    /** 內建展示全部讓仍在本局中的玩家等它播完。 */
    @Test
    fun `built in showcases pause the continuing round`() {
        assertEquals(true, registry.pausesContinuingRound(listOf(listOf("mahjongcraft:sichuan/big_hand/earthly_win"))))
    }
}
