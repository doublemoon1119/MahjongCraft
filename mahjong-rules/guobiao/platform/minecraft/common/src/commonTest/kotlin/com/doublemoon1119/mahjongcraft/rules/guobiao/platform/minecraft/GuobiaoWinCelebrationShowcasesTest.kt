package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoShowcaseTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** 驗證國標麻將大牌的展示理由都對得上內建展示定義。 */
class GuobiaoWinCelebrationShowcasesTest {
    private val registry = WinCelebrationShowcaseRegistryImpl().apply { GuobiaoMinecraftMahjongExtension.registerWinCelebrationShowcases(this) }

    /** 每個有展示理由的大牌番種都有登記的內建展示，且沒有多餘的展示。 */
    @Test
    fun `every big hand cue has a registered showcase`() {
        val cues = GuobiaoWinCelebrationCueIds.bigHandTypes.map(GuobiaoWinCelebrationCueIds::bigHand)

        cues.forEach { cue -> assertNotNull(registry.find(cue), "No showcase for $cue") }
        assertEquals(cues.toSet(), registry.cueKeys.toSet())
    }

    /** 展示使用的標題 key 正好是語系檔測試檢查的那一組，每個大牌各用一個。 */
    @Test
    fun `showcase titles use exactly the listed translation keys`() {
        val titles = guobiaoWinCelebrationShowcases().map { it.titleTranslationKey }

        assertEquals(titles.size, titles.toSet().size)
        assertEquals(GuobiaoShowcaseTranslationKeys.ALL, titles.toSet())
    }

    /** 內建國標麻將展示的 ID、標題 key 與貼圖都放在國標麻將專屬的命名下，並使用八秒正式展示。 */
    @Test
    fun `scopes built ins to guobiao`() {
        val definition = assertNotNull(registry.find("mahjongcraft:guobiao/big_hand/big_four_winds"))

        assertEquals("mahjongcraft.guobiao.showcase.big_four_winds", definition.titleTranslationKey)
        assertEquals("mahjongcraft:textures/showcase/guobiao/big_four_winds.png", definition.titleImageResourceId)
        assertEquals(160, definition.showcaseDurationTicks)
        assertEquals(true, registry.cueKeys.all { it.startsWith("mahjongcraft:guobiao/big_hand/") })
    }

    /** 多個展示理由時挑優先序最高的內建展示。 */
    @Test
    fun `selects the highest big hand showcase`() {
        assertEquals(
            expected = "mahjongcraft:guobiao/big_hand/all_green",
            actual = registry.select(listOf("mahjongcraft:guobiao/big_hand/little_three_dragons", "mahjongcraft:guobiao/big_hand/all_green"))?.cueKey,
        )
    }

    /** 內建展示全部讓仍在本局中的玩家等它播完。 */
    @Test
    fun `built in showcases pause the continuing round`() {
        assertEquals(true, registry.pausesContinuingRound(listOf(listOf("mahjongcraft:guobiao/big_hand/big_four_winds"))))
    }
}
