package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.uuid.Uuid

/** [AutotestHandRenderRecorder] 只採用換上的開局生效之後、綁定的世界與鏡頭下的完整繪製，依它的擺放依據與畫法判斷。 */
class AutotestHandRenderRecorderTest {
    /** 桌子。 */
    private val table = Uuid.random()

    /** 舊場次。 */
    private val match = Uuid.random()

    /** 要觀察的兩張牌。 */
    private val tileA = UUID.randomUUID()

    /** 要觀察的兩張牌。 */
    private val tileB = UUID.randomUUID()

    /** 換上的場次：情境換上的是新的一場。 */
    private val adoptedMatch = Uuid.random()

    /** 綁定的世界。 */
    private val world = Any()

    /** 綁定的鏡頭。 */
    private val camera = Any()

    /** 以舊開局的快照與時間軸擺放。 */
    private val old = AutotestSeatedProvenance(table, match, OLD, match, OLD)

    /** 在世界中、看得見、沒有動畫也沒有本機布局的牌。 */
    private val still = AutotestTileAtPassStart(present = true, invisible = false, animating = false, handLayoutOverride = false)

    /**
     * 換上的開局在第 [RESET_FRAME] 幀生效、已綁定的記錄。
     *
     * @return 記錄。
     */
    private fun bound() = AutotestHandRenderRecorder(table, match, OLD).apply {
        resetApplied(RESET_FRAME, table, adoptedMatch, ADOPTED)
        bind(setOf(tileA, tileB), adoptedMatch, ADOPTED, world, camera)
    }

    /**
     * 跑一次完整的世界繪製。
     *
     * @param frame 擺放幀號。
     * @param seated 這一幀的擺放依據。
     * @param tiles 開始時要觀察的牌的情況。
     * @param submit 繪製期間送出的牌。
     */
    private fun AutotestHandRenderRecorder.pass(
        frame: Long,
        seated: AutotestSeatedProvenance? = old,
        tiles: Map<UUID, AutotestTileAtPassStart> = mapOf(tileA to still, tileB to still),
        submit: AutotestHandRenderRecorder.() -> Unit = { drawn(frame, tileA, tileB) },
    ) {
        layoutSampled(frame, seated)
        passStarted(frame, world, camera, tiles)
        submit()
        passFinished(frame, world, camera)
    }

    /**
     * 以預設的方式畫出幾張牌。
     *
     * @param frame 擺放幀號。
     * @param ids 畫出的牌。
     */
    private fun AutotestHandRenderRecorder.drawn(frame: Long, vararg ids: UUID) = ids.forEach {
        tileSubmitted(frame, it, handLayoutOverride = false, animating = false, shadowPass = false)
    }

    /** 換上的開局生效之後、以舊開局擺放並以預設方式畫出全部的牌：成功，之後不再改變。 */
    @Test
    fun `a complete default pass after the reset is ready and latches`() {
        val recorder = bound()
        recorder.pass(RESET_FRAME + 1)
        assertEquals(AutotestWaitOutcome.Ready(RESET_FRAME + 1), recorder.outcome)
        recorder.pass(RESET_FRAME + 2, seated = null)
        assertEquals(AutotestWaitOutcome.Ready(RESET_FRAME + 1), recorder.outcome)
    }

    /**
     * 只採用換上的開局的生效幀，依時間順序收到：中間的開局、別的桌子或別的場次的生效之後的完整繪製都不算，
     * 換上的開局生效那一幀也不算；同一個開局之後再生效不改變生效幀。
     */
    @Test
    fun `only the reset of the adopted opening counts`() {
        val recorder = AutotestHandRenderRecorder(table, match, OLD)
        recorder.bind(setOf(tileA, tileB), adoptedMatch, ADOPTED, world, camera)
        recorder.resetApplied(2, table, match, OLD + 1)
        recorder.pass(3)
        recorder.resetApplied(4, Uuid.random(), adoptedMatch, ADOPTED)
        recorder.pass(5)
        recorder.resetApplied(6, table, Uuid.random(), ADOPTED)
        recorder.pass(7)
        assertIs<AutotestWaitOutcome.Pending>(recorder.outcome)
        recorder.resetApplied(RESET_FRAME, table, adoptedMatch, ADOPTED)
        recorder.pass(RESET_FRAME)
        assertIs<AutotestWaitOutcome.Pending>(recorder.outcome)
        recorder.resetApplied(RESET_FRAME + 1, table, adoptedMatch, ADOPTED)
        recorder.pass(RESET_FRAME + 1)
        assertEquals(AutotestWaitOutcome.Ready(RESET_FRAME + 1), recorder.outcome)
    }

    /** 綁定之前收到的換上的開局生效也保留。 */
    @Test
    fun `a reset received before binding is kept`() {
        val recorder = AutotestHandRenderRecorder(table, match, OLD)
        recorder.resetApplied(RESET_FRAME, table, adoptedMatch, ADOPTED)
        recorder.bind(setOf(tileA, tileB), adoptedMatch, ADOPTED, world, camera)
        recorder.pass(RESET_FRAME + 1)
        assertEquals(AutotestWaitOutcome.Ready(RESET_FRAME + 1), recorder.outcome)
    }

    /** 換上的開局還沒生效時不判斷。 */
    @Test
    fun `passes before the reset stay pending`() {
        val recorder = AutotestHandRenderRecorder(table, match, OLD).apply { bind(setOf(tileA), adoptedMatch, ADOPTED, world, camera) }
        recorder.pass(RESET_FRAME + 1, tiles = mapOf(tileA to still)) { drawn(RESET_FRAME + 1, tileA) }
        assertIs<AutotestWaitOutcome.Pending>(recorder.outcome)
    }

    /** 沒有要觀察的牌時不能綁定。 */
    @Test
    fun `binding an empty hand is rejected`() {
        assertFailsWith<IllegalArgumentException> { AutotestHandRenderRecorder(table, match, OLD).bind(emptySet(), adoptedMatch, ADOPTED, world, camera) }
    }

    /** 開始時不是綁定的世界或鏡頭的完整繪製不算；結束時換了世界、鏡頭或擺放幀號的也不算。每種情況單獨檢查。 */
    @Test
    fun `passes outside the bound world and camera do not count`() {
        val frame = RESET_FRAME + 1
        val other = Any()
        listOf(
            "started in another world" to Triple(other to camera, world to camera, frame),
            "started with another camera" to Triple(world to other, world to camera, frame),
            "finished in another world" to Triple(world to camera, other to camera, frame),
            "finished with another camera" to Triple(world to camera, world to other, frame),
            "finished on another layout frame" to Triple(world to camera, world to camera, frame + 1),
        ).forEach { (case, pass) ->
            val (started, finished, finishedFrame) = pass
            val recorder = bound()
            recorder.layoutSampled(frame, old)
            recorder.passStarted(frame, started.first, started.second, mapOf(tileA to still, tileB to still))
            recorder.drawn(frame, tileA, tileB)
            recorder.passFinished(finishedFrame, finished.first, finished.second)
            assertIs<AutotestWaitOutcome.Pending>(recorder.outcome, case)
            recorder.pass(frame + 2)
            assertEquals(AutotestWaitOutcome.Ready(frame + 2), recorder.outcome, case)
        }
    }

    /** 每次繪製各自判斷：分在兩次繪製畫出的牌不合併，第三次全部畫出才成功。 */
    @Test
    fun `submissions do not carry over between passes`() {
        val recorder = bound()
        val missingStill = mapOf(tileA to still, tileB to still.copy(present = false))
        recorder.pass(RESET_FRAME + 1, tiles = missingStill) { drawn(RESET_FRAME + 1, tileA) }
        assertIs<AutotestWaitOutcome.Pending>(recorder.outcome)
        recorder.pass(RESET_FRAME + 2, tiles = mapOf(tileA to still.copy(present = false), tileB to still)) { drawn(RESET_FRAME + 2, tileB) }
        assertIs<AutotestWaitOutcome.Pending>(recorder.outcome)
        recorder.pass(RESET_FRAME + 3)
        assertEquals(AutotestWaitOutcome.Ready(RESET_FRAME + 3), recorder.outcome)
    }

    /** 陰影圖中的繪製不算：以本機手牌布局畫進陰影圖不影響成功。 */
    @Test
    fun `shadow submissions are ignored`() {
        val recorder = bound()
        val frame = RESET_FRAME + 1
        recorder.pass(frame) {
            tileSubmitted(frame, tileA, handLayoutOverride = true, animating = true, shadowPass = true)
            drawn(frame, tileA, tileB)
        }
        assertEquals(AutotestWaitOutcome.Ready(frame), recorder.outcome)
    }

    /** 別的擺放幀號的送出不算：只有它補上缺的牌時繼續等。 */
    @Test
    fun `stale submissions are ignored`() {
        val recorder = bound()
        val frame = RESET_FRAME + 1
        recorder.pass(frame, tiles = mapOf(tileA to still, tileB to still.copy(present = false))) {
            drawn(frame, tileA)
            drawn(frame - 1, tileB)
        }
        assertIs<AutotestWaitOutcome.Pending>(recorder.outcome)
    }

    /** 同一張牌在一次繪製中畫了兩次，其中一次用本機手牌布局：失敗。 */
    @Test
    fun `a duplicate submission with an override fails`() {
        val recorder = bound()
        val frame = RESET_FRAME + 1
        recorder.pass(frame) {
            drawn(frame, tileA, tileB)
            tileSubmitted(frame, tileA, handLayoutOverride = true, animating = false, shadowPass = false)
        }
        assertIs<AutotestWaitOutcome.Failed>(recorder.outcome)
    }

    /** 開始時有牌在播共享動畫的繪製不算，即使它以動畫畫出；之後靜止的繪製才判斷。 */
    @Test
    fun `a pass starting with an animating tile does not count`() {
        val recorder = bound()
        val frame = RESET_FRAME + 1
        recorder.pass(frame, tiles = mapOf(tileA to still, tileB to still.copy(animating = true))) {
            drawn(frame, tileA)
            tileSubmitted(frame, tileB, handLayoutOverride = false, animating = true, shadowPass = false)
        }
        assertIs<AutotestWaitOutcome.Pending>(recorder.outcome)
        recorder.pass(frame + 1)
        assertEquals(AutotestWaitOutcome.Ready(frame + 1), recorder.outcome)
    }

    /** 開始時靜止的牌卻以共享動畫畫出：失敗。 */
    @Test
    fun `an animated submission fails`() {
        val recorder = bound()
        val frame = RESET_FRAME + 1
        recorder.pass(frame) {
            drawn(frame, tileA)
            tileSubmitted(frame, tileB, handLayoutOverride = false, animating = true, shadowPass = false)
        }
        assertIs<AutotestWaitOutcome.Failed>(recorder.outcome)
    }

    /** 擺放依據不是本人那張桌子的舊場次、舊開局（快照或時間軸）：失敗。 */
    @Test
    fun `a pass seated on anything but the old opening fails`() {
        listOf(
            old.copy(tableId = Uuid.random()),
            old.copy(matchId = Uuid.random()),
            old.copy(openingGeneration = ADOPTED),
            old.copy(timelineOpeningGeneration = ADOPTED),
            old.copy(timelineMatchId = Uuid.random()),
            old.copy(timelineMatchId = null, timelineOpeningGeneration = null),
            null,
        ).forEach { seated ->
            val recorder = bound()
            recorder.pass(RESET_FRAME + 1, seated = seated)
            assertIs<AutotestWaitOutcome.Failed>(recorder.outcome, seated.toString())
        }
    }

    /** 開始時有牌以本機手牌布局擺放：即使它隱形、沒有畫出（否則會繼續等）也失敗。 */
    @Test
    fun `an override at pass start fails even without submissions`() {
        val recorder = bound()
        val frame = RESET_FRAME + 1
        recorder.pass(frame, tiles = mapOf(tileA to still.copy(invisible = true, handLayoutOverride = true), tileB to still)) { drawn(frame, tileB) }
        assertIs<AutotestWaitOutcome.Failed>(recorder.outcome)
    }

    /** 沒有畫出的牌：在世界中、看得見時是被裁掉或漏掉，失敗；隱形、不在世界中或開始時在播動畫時繼續等。 */
    @Test
    fun `a missing tile fails only when it was present visible and still`() {
        listOf(still.copy(present = false), still.copy(invisible = true), still.copy(animating = true)).forEach { state ->
            val recorder = bound()
            recorder.pass(RESET_FRAME + 1, tiles = mapOf(tileA to still, tileB to state)) { drawn(RESET_FRAME + 1, tileA) }
            assertIs<AutotestWaitOutcome.Pending>(recorder.outcome, state.toString())
        }
        val recorder = bound()
        recorder.pass(RESET_FRAME + 1) { drawn(RESET_FRAME + 1, tileA) }
        assertIs<AutotestWaitOutcome.Failed>(recorder.outcome)
    }

    private companion object {
        /** 舊的開局世代。 */
        const val OLD = 3L

        /** 換上的開局世代。 */
        const val ADOPTED = 5L

        /** 換上的開局生效時的擺放幀號。 */
        const val RESET_FRAME = 10L
    }
}
