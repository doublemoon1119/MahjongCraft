package com.doublemoon1119.mahjongcraft.platform.minecraft.animation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [AnimationQueueDriver] 的到期／推進判斷測試，涵蓋 bug 根因相關的持久化恢復情境。 */
class AnimationQueueDriverTest {
    /** 沒有自訂步驟時保留目前狀態，有多個時採用最後排定的值。 */
    @Test
    fun `final custom state follows the last queued target without consuming steps`() {
        assertEquals("standing", AnimationQueueDriver.finalCustomState(emptyList(), "standing"))
        val queue = listOf(
            AnimationStep.Custom("face_up"),
            AnimationStep.WaitUntil(100L),
            AnimationStep.Custom("face_down"),
        )
        assertEquals("face_down", AnimationQueueDriver.finalCustomState(queue, "standing"))
        assertEquals(3, queue.size)
        assertEquals("face_up", AnimationQueueDriver.finalCustomState(queue.take(2), "standing"))
    }

    /** 有多筆定位時採用最後排定的一筆，不受後面的等待與姿態步驟影響。沒有定位時為 null。 */
    @Test
    fun `final teleport follows the last queued placement`() {
        val reorder = AnimationStep.Teleport(1.0, 2.0, 3.0, 90.0f)
        val move = AnimationStep.Teleport(4.0, 5.0, 6.0, 180.0f)
        val laydown = listOf(AnimationStep.WaitUntil(100L), AnimationStep.Custom("face_up"))

        assertNull(AnimationQueueDriver.finalTeleport(laydown))
        assertEquals(reorder, AnimationQueueDriver.finalTeleport(listOf(reorder) + laydown))
        assertEquals(move, AnimationQueueDriver.finalTeleport(listOf(reorder, move) + laydown))
    }

    /** 只移除指定的步驟物件本身：內容相同的另一個可見度步驟與無關的移動都保留。 */
    @Test
    fun `withoutStep removes only the exact step object`() {
        val earlierHide = AnimationStep.SetInvisible(true)
        val move = AnimationStep.Teleport(1.0, 2.0, 3.0, 0.0f)
        val target = AnimationStep.SetInvisible(true)
        val queue = listOf(earlierHide, AnimationStep.WaitUntil(100L), move, target)

        val remaining = AnimationQueueDriver.withoutStep(queue, target)

        assertEquals(3, remaining?.size)
        assertTrue(remaining.orEmpty()[0] === earlierHide)
        assertTrue(remaining.orEmpty()[2] === move)
        assertNull(AnimationQueueDriver.withoutStep(queue, AnimationStep.SetInvisible(true)))
    }

    /** 相同絕對時間的相鄰等待只保留一個。 */
    @Test
    fun `test append deduplicates adjacent waits with the same game time`() {
        val wait = AnimationStep.WaitUntil(100L)

        assertEquals(listOf(wait), AnimationQueueDriver.append(listOf(wait), listOf(wait)))
    }

    /** 相鄰等待的新目標較晚時，以較晚時間取代原本等待。 */
    @Test
    fun `test append extends adjacent wait to the later game time`() {
        assertEquals(
            expected = listOf(AnimationStep.WaitUntil(120L)),
            actual = AnimationQueueDriver.append(
                queue = listOf(AnimationStep.WaitUntil(100L)),
                steps = listOf(AnimationStep.WaitUntil(120L)),
            ),
        )
    }

    /** 相鄰等待的新目標較早時，不得縮短既有等待。 */
    @Test
    fun `test append never shortens an adjacent wait`() {
        assertEquals(
            expected = listOf(AnimationStep.WaitUntil(120L)),
            actual = AnimationQueueDriver.append(
                queue = listOf(AnimationStep.WaitUntil(120L)),
                steps = listOf(AnimationStep.WaitUntil(100L)),
            ),
        )
    }

    /** 中間隔著實際動作的等待屬於不同動畫階段，不可跨越動作合併。 */
    @Test
    fun `test append does not merge waits across another step`() {
        val teleport = AnimationStep.Teleport(1.0, 2.0, 3.0, 90.0f)
        val initial = listOf<AnimationStep<Nothing>>(AnimationStep.WaitUntil(100L), teleport)

        assertEquals(
            expected = initial + AnimationStep.WaitUntil(100L),
            actual = AnimationQueueDriver.append(initial, listOf(AnimationStep.WaitUntil(100L))),
        )
    }

    /** 佇列為空時什麼都不做，回傳空的剩餘佇列與 `null` 計時進度。 */
    @Test
    fun `test empty queue does nothing`() {
        val result = AnimationQueueDriver.tick<Nothing>(emptyList(), activeStepEndGameTime = null, currentGameTime = 100L)

        assertTrue(result.appliedInstantSteps.isEmpty())
        assertTrue(result.motionEvents.isEmpty())
        assertTrue(result.remainingQueue.isEmpty())
        assertNull(result.activeStepEndGameTime)
    }

    /** 連續的瞬間 step 應該在同一次呼叫內全部套用，直到遇到下一個計時 step 為止。 */
    @Test
    fun `test consecutive instant steps apply together in one call`() {
        val teleport = AnimationStep.Teleport(1.0, 2.0, 3.0, 90.0f)
        val setInvisible = AnimationStep.SetInvisible(true)
        val waitUntil = AnimationStep.WaitUntil(5L)
        val queue = listOf<AnimationStep<Nothing>>(teleport, setInvisible, waitUntil)

        val result = AnimationQueueDriver.tick(queue, activeStepEndGameTime = null, currentGameTime = 0L)

        assertEquals(listOf(teleport, setInvisible), result.appliedInstantSteps)
        assertEquals(listOf(waitUntil), result.remainingQueue)
        assertNull(result.activeStepEndGameTime)
    }

    /** [AnimationStep.PlayMotion] 啟動當下就回報開始，到期前不重複啟動。 */
    @Test
    fun `test play motion reports start once and completes when due`() {
        val motion = AnimationStep.PlayMotion(
            durationTicks = 4,
            arcHeight = 0.0,
            startOffsetX = 0.0,
            startOffsetY = 1.0,
            startOffsetZ = 0.0,
            startPoseRotationDegrees = 0.0f,
            endPoseRotationDegrees = 90.0f,
        )
        val queue = listOf<AnimationStep<Nothing>>(motion)

        val started = AnimationQueueDriver.tick(queue, activeStepEndGameTime = null, currentGameTime = 0L)
        assertEquals(listOf(AnimationMotionEvent.Started(motion)), started.motionEvents)
        assertEquals(4L, started.activeStepEndGameTime)
        assertEquals(queue, started.remainingQueue)

        val midFlight = AnimationQueueDriver.tick(started.remainingQueue, started.activeStepEndGameTime, currentGameTime = 2L)
        assertTrue(midFlight.motionEvents.isEmpty())
        assertEquals(queue, midFlight.remainingQueue)

        val completed = AnimationQueueDriver.tick(midFlight.remainingQueue, midFlight.activeStepEndGameTime, currentGameTime = 4L)
        assertEquals(listOf(AnimationMotionEvent.Completed), completed.motionEvents)
        assertTrue(completed.remainingQueue.isEmpty())
        assertNull(completed.activeStepEndGameTime)
    }

    /**
     * 這是修正「動畫播放中離開世界，牌卡在半空」bug 的核心場景：`WaitUntil` 攜帶的絕對到期時間存進
     * 世界存檔後不會變動，世界重新載入後第一個 tick 用當下（可能遠遠超過原本到期時間，例如伺服器落後
     * 進度一次補跑一大段 tick）的 `currentGameTime` 檢查，`WaitUntil` 應該正確判定為早已到期，緊接著
     * 在同一次呼叫內啟動下一個 `PlayMotion`，不會卡住、也不會因為誤判而提早跳過。
     */
    @Test
    fun `test wait until completion and next play motion start happen in the same tick`() {
        val waitUntil = AnimationStep.WaitUntil(105L)
        val motion = AnimationStep.PlayMotion(
            durationTicks = 3,
            arcHeight = 0.0,
            startOffsetX = 0.0,
            startOffsetY = 0.0,
            startOffsetZ = 0.0,
            startPoseRotationDegrees = 0.0f,
            endPoseRotationDegrees = 0.0f,
        )
        val queue = listOf<AnimationStep<Nothing>>(waitUntil, motion)

        // 模擬世界重新載入：WaitUntil 的到期時間 105 存檔時已經寫死，重新載入後第一個 tick 的
        // currentGameTime 遠遠超過 105。
        val result = AnimationQueueDriver.tick(queue, activeStepEndGameTime = null, currentGameTime = 1_000_000L)

        assertEquals(listOf(AnimationMotionEvent.Started(motion)), result.motionEvents)
        assertEquals(1_000_000L + 3, result.activeStepEndGameTime)
        assertEquals(listOf(motion), result.remainingQueue)
    }

    /**
     * 一段動作播完、緊接著的瞬移與下一段動作在同一個 tick 開始時，先回報結束再回報開始，
     * 依序處理後下一段仍在播放。
     */
    @Test
    fun `test a motion ending and the next starting in one tick report completion before start`() {
        val first = AnimationStep.PlayMotion(5, 0.0, 0.3, 0.0, 0.0, 0.0f, 0.0f)
        val teleport = AnimationStep.Teleport(0.0, 0.0, -2.0, 0.0f)
        val second = AnimationStep.PlayMotion(34, 0.0, 0.0, 0.0, 2.0, 0.0f, 0.0f)
        val started = AnimationQueueDriver.tick(listOf<AnimationStep<Nothing>>(first, teleport, second), null, currentGameTime = 0L)

        val handover = AnimationQueueDriver.tick(started.remainingQueue, started.activeStepEndGameTime, currentGameTime = 5L)

        assertEquals(listOf(teleport), handover.appliedInstantSteps)
        assertEquals(listOf(AnimationMotionEvent.Completed, AnimationMotionEvent.Started(second)), handover.motionEvents)
        assertEquals(5L + 34, handover.activeStepEndGameTime)
        assertEquals(listOf(second), handover.remainingQueue)
    }

    /** 長度為 `0` 的動作在同一個 tick 內先開始再結束。 */
    @Test
    fun `test a zero length motion starts before it completes`() {
        val motion = AnimationStep.PlayMotion(0, 0.0, 0.0, 0.0, 0.0, 0.0f, 0.0f)

        val result = AnimationQueueDriver.tick(listOf<AnimationStep<Nothing>>(motion), null, currentGameTime = 7L)

        assertEquals(listOf(AnimationMotionEvent.Started(motion), AnimationMotionEvent.Completed), result.motionEvents)
        assertTrue(result.remainingQueue.isEmpty())
        assertNull(result.activeStepEndGameTime)
    }

    /** [AnimationStep.Custom] 攜帶的實體專屬資料原封不動出現在套用列表裡。 */
    @Test
    fun `test custom step is applied with its payload intact`() {
        val custom = AnimationStep.Custom("standing")
        val result = AnimationQueueDriver.tick(listOf(custom), activeStepEndGameTime = null, currentGameTime = 0L)

        assertEquals(listOf(custom), result.appliedInstantSteps)
        assertTrue(result.remainingQueue.isEmpty())
    }

    /** 尚未到達播放時間的聲音不阻擋後方運動 step 啟動。 */
    @Test
    fun `test scheduled sound does not block motion`() {
        val sound = AnimationStep.PlaySound("minecraft:block.note_block.harp", 1.0f, 1.0f, 5L, 7L)
        val motion = AnimationStep.PlayMotion(4, 0.0, 0.0, 0.0, 0.0, 0.0f, 0.0f)

        val result = AnimationQueueDriver.tick(listOf(sound, motion), null, currentGameTime = 0L)

        assertEquals(listOf(AnimationMotionEvent.Started(motion)), result.motionEvents)
        assertEquals(listOf(sound, motion), result.remainingQueue)
        assertTrue(result.appliedInstantSteps.isEmpty())
    }

    /** 到期聲音只套用一次，並且不會中斷仍在播放的運動 step。 */
    @Test
    fun `test due sound applies once during active motion`() {
        val sound = AnimationStep.PlaySound("minecraft:block.note_block.harp", 1.0f, 1.0f, 2L, 4L)
        val motion = AnimationStep.PlayMotion(4, 0.0, 0.0, 0.0, 0.0, 0.0f, 0.0f)
        val started = AnimationQueueDriver.tick(listOf(sound, motion), null, currentGameTime = 0L)

        val due = AnimationQueueDriver.tick(started.remainingQueue, started.activeStepEndGameTime, currentGameTime = 2L)

        assertEquals(listOf(sound), due.appliedInstantSteps)
        assertEquals(listOf(motion), due.remainingQueue)
        assertTrue(due.motionEvents.isEmpty())

        val next = AnimationQueueDriver.tick(due.remainingQueue, due.activeStepEndGameTime, currentGameTime = 3L)
        assertTrue(next.appliedInstantSteps.isEmpty())
    }

    /**
     * [AnimationStep.WaitUntil] 停在原地直到 `currentGameTime` 到達攜帶的絕對 game time 為止，不需要
     * 額外的 `activeStepEndGameTime` 追蹤——這正是它適合用來讓多個不同 entity 收斂到同一個絕對時刻的
     * 原因：不管什麼時候第一次檢查，到期判斷永遠只看攜帶的固定值。
     */
    @Test
    fun `test wait until blocks until the absolute game time then completes`() {
        val waitUntil = AnimationStep.WaitUntil(110L)
        val queue = listOf<AnimationStep<Nothing>>(waitUntil)

        val early = AnimationQueueDriver.tick(queue, activeStepEndGameTime = null, currentGameTime = 100L)
        assertEquals(queue, early.remainingQueue)
        assertNull(early.activeStepEndGameTime)

        val stillEarly = AnimationQueueDriver.tick(queue, activeStepEndGameTime = null, currentGameTime = 109L)
        assertEquals(queue, stillEarly.remainingQueue)

        val due = AnimationQueueDriver.tick(queue, activeStepEndGameTime = null, currentGameTime = 110L)
        assertTrue(due.remainingQueue.isEmpty())
        assertNull(due.activeStepEndGameTime)
    }

    /**
     * 這是 [AnimationStep.WaitUntil] 存在的核心理由：多個彼此獨立的佇列，只要共用同一個算好的絕對
     * game time，不管各自佇列前面累積了多少不同時長的其他 step，到期的那一刻永遠一致——不需要呼叫端
     * 先精準算出「這個佇列自己已經花了多少 tick，還要再等多少才會跟其他佇列對齊」。
     */
    @Test
    fun `test wait until synchronizes independent queues regardless of prior elapsed ticks`() {
        val sharedTarget = 200L
        fun playMotion(durationTicks: Int) = AnimationStep.PlayMotion(
            durationTicks = durationTicks,
            arcHeight = 0.0,
            startOffsetX = 0.0,
            startOffsetY = 0.0,
            startOffsetZ = 0.0,
            startPoseRotationDegrees = 0.0f,
            endPoseRotationDegrees = 0.0f,
        )
        val shortMotion = playMotion(5)
        val longMotion = playMotion(50)
        val shortQueue = listOf<AnimationStep<Nothing>>(shortMotion, AnimationStep.WaitUntil(sharedTarget))
        val longQueue = listOf<AnimationStep<Nothing>>(longMotion, AnimationStep.WaitUntil(sharedTarget))

        val shortAfterMotion = AnimationQueueDriver.tick(shortQueue, activeStepEndGameTime = null, currentGameTime = 0L)
        val shortResult = AnimationQueueDriver.tick(
            queue = shortAfterMotion.remainingQueue,
            activeStepEndGameTime = shortAfterMotion.activeStepEndGameTime,
            currentGameTime = 199L,
        )
        assertEquals(listOf(AnimationStep.WaitUntil(sharedTarget)), shortResult.remainingQueue)

        val longAfterMotion = AnimationQueueDriver.tick(longQueue, activeStepEndGameTime = null, currentGameTime = 0L)
        val longResult = AnimationQueueDriver.tick(
            queue = longAfterMotion.remainingQueue,
            activeStepEndGameTime = longAfterMotion.activeStepEndGameTime,
            currentGameTime = 199L,
        )
        assertEquals(listOf(AnimationStep.WaitUntil(sharedTarget)), longResult.remainingQueue)

        val shortDone = AnimationQueueDriver.tick(shortResult.remainingQueue, shortResult.activeStepEndGameTime, currentGameTime = sharedTarget)
        val longDone = AnimationQueueDriver.tick(longResult.remainingQueue, longResult.activeStepEndGameTime, currentGameTime = sharedTarget)
        assertTrue(shortDone.remainingQueue.isEmpty())
        assertTrue(longDone.remainingQueue.isEmpty())
    }

    /** 略過一段時，等待提早但不早於現在，略過的聲音不播放，之後的聲音與等待提早同樣的時間。 */
    @Test
    fun `bringing a queue forward drops skipped sounds and keeps the order`() {
        fun sound(at: Long) = AnimationStep.PlaySound(soundId = "mahjongcraft:cue", volume = 1f, pitch = 1f, playAtGameTime = at, expiresAtGameTime = at + 2L)
        val face = AnimationStep.Custom("face_up")

        val result = AnimationQueueDriver.broughtForward(
            queue = listOf(sound(110L), sound(130L), sound(160L), AnimationStep.WaitUntil(90L), AnimationStep.WaitUntil(120L), face, AnimationStep.WaitUntil(150L)),
            currentGameTime = 100L,
            ticks = 30L,
        )

        assertEquals(
            expected = listOf(sound(100L), sound(130L), AnimationStep.WaitUntil(90L), AnimationStep.WaitUntil(100L), face, AnimationStep.WaitUntil(120L)),
            actual = result,
        )
    }
}
