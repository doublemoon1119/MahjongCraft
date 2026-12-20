package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

/** [WinPresentationProgress] 記下的安裝進度與收尾開始時間。 */
class WinPresentationProgressTest {
    /** 什麼都沒安裝時沒有結束時間，收尾從演出開始時間開始。 */
    @Test
    fun `nothing installed starts the cleanup at the start time`() {
        val progress = WinPresentationProgress()

        assertNull(progress.latestEndGameTime)
        assertNull(progress.showcaseEndGameTime)
        assertEquals(100L, progress.cleanupStartGameTime(100L))
    }

    /** 各段的結束時間取最晚的，與記錄順序無關；慶祝動到的牌全部保留。 */
    @Test
    fun `the latest recorded end wins`() {
        val progress = WinPresentationProgress()
        val first = Uuid.random()
        val second = Uuid.random()

        progress.recordTiles(listOf(first), endGameTime = 150L)
        progress.recordEnd(130L)
        progress.recordTiles(listOf(second), endGameTime = 140L)

        assertEquals(150L, progress.latestEndGameTime)
        assertEquals(setOf(first, second), progress.celebratedTileIds)
        assertEquals(150L, progress.cleanupStartGameTime(100L))
        assertEquals(200L, progress.cleanupStartGameTime(200L))
    }

    /** 展示舞台同時是一段結束時間；隱形的牌保留排入的那個步驟物件本身。 */
    @Test
    fun `a showcase records its end and the exact hide steps`() {
        val progress = WinPresentationProgress()
        val tileId = Uuid.random()
        val hideStep = AnimationStep.SetInvisible(true)

        progress.recordEnd(120L)
        progress.recordShowcaseStage(300L)
        progress.recordHidden(tileId, hideStep)

        assertEquals(300L, progress.showcaseEndGameTime)
        assertEquals(300L, progress.latestEndGameTime)
        assertSame(hideStep, progress.hiddenTiles.getValue(tileId))
    }

    /** 只列分數變化的面板算進整段演出，但續打的收尾不等它；本局結束的收尾照樣等它。 */
    @Test
    fun `a score-only panel does not hold the continuing cleanup`() {
        val progress = WinPresentationProgress()

        progress.recordEnd(130L)
        progress.recordScoreOnlyPanel(190L)

        assertEquals(190L, progress.latestEndGameTime)
        assertEquals(190L, progress.cleanupStartGameTime(100L))
        assertEquals(130L, progress.continuingCleanupStartGameTime(100L))
        assertEquals(130L, progress.settlement(roundContinues = true, completedNormally = true, startGameTime = 100L).cleanupStartGameTime)
        assertEquals(190L, progress.settlement(roundContinues = false, completedNormally = true, startGameTime = 100L).cleanupStartGameTime)
    }

    /** 只有分數面板時，續打的收尾從演出開始時間開始。 */
    @Test
    fun `only a score-only panel starts the continuing cleanup at the start time`() {
        val progress = WinPresentationProgress()

        progress.recordScoreOnlyPanel(160L)

        assertEquals(100L, progress.continuingCleanupStartGameTime(100L))
    }
}
