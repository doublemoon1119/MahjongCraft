package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugTablePresentationGate.HeldPresentation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [DebugTablePresentationGate] 的停下與放行測試。 */
class DebugTablePresentationGateTest {
    /** 沒有關上的場地不停下任何工作。 */
    @Test
    fun `work at an open venue passes`() {
        val gate = DebugTablePresentationGate()

        val job = gate.arrive(Uuid.random(), Uuid.random(), "deal")

        assertTrue(job.isCompleted)
    }

    /** 關上後到達的工作依到達順序停下，放行一場時只放行那一場，之後的同場工作不再停下。 */
    @Test
    fun `release lets only the given match through`() {
        val gate = DebugTablePresentationGate()
        val venueId = Uuid.random()
        val oldMatch = Uuid.random()
        val newMatch = Uuid.random()
        gate.close(venueId)

        val old = gate.arrive(venueId, oldMatch, "settlement")
        val new = gate.arrive(venueId, newMatch, "wall")
        assertEquals(listOf(HeldPresentation(oldMatch, "settlement"), HeldPresentation(newMatch, "wall")), gate.held(venueId))

        gate.release(venueId, oldMatch)
        assertTrue(old.isCompleted)
        assertFalse(new.isCompleted)
        assertEquals(listOf(HeldPresentation(newMatch, "wall")), gate.held(venueId))
        assertTrue(gate.arrive(venueId, oldMatch, "steps").isCompleted)

        gate.open(venueId)
        assertTrue(new.isCompleted)
        assertTrue(gate.arrive(venueId, newMatch, "deal").isCompleted)
    }

    /** 只停下指定名稱的工作時，其他工作照常進行；再次關上改為停下所有工作，已停下的工作繼續停著。 */
    @Test
    fun `closing for some operations holds only those`() {
        val gate = DebugTablePresentationGate()
        val venueId = Uuid.random()
        val matchId = Uuid.random()
        gate.close(venueId, operations = setOf("settlement"))

        val steps = gate.arrive(venueId, matchId, "steps")
        val settlement = gate.arrive(venueId, matchId, "settlement")
        gate.close(venueId)
        val wall = gate.arrive(venueId, matchId, "wall")

        assertTrue(steps.isCompleted)
        assertFalse(settlement.isCompleted)
        assertFalse(wall.isCompleted)
        assertEquals(listOf(HeldPresentation(matchId, "settlement"), HeldPresentation(matchId, "wall")), gate.held(venueId))
    }

    /** 放行與打開場地時，被放行的工作在離開 monitor 之後才接續，接續時不持有它。 */
    @Test
    fun `released work resumes outside the gate's monitor`() {
        val gate = DebugTablePresentationGate()
        val venueId = Uuid.random()
        val releasedMatch = Uuid.random()
        val openedMatch = Uuid.random()
        val heldWhileResuming = mutableListOf<Boolean>()
        gate.close(venueId)
        listOf(releasedMatch, openedMatch).forEach { matchId ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                gate.await(venueId, matchId, "deal")
                heldWhileResuming += Thread.holdsLock(gate)
            }
        }

        gate.release(venueId, releasedMatch)
        gate.open(venueId)

        assertEquals(listOf(false, false), heldWhileResuming)
    }

    /** 取消停下的工作時，它不再列在停下的工作中。 */
    @Test
    fun `a cancelled waiter leaves the held list`() {
        val gate = DebugTablePresentationGate()
        val venueId = Uuid.random()
        gate.close(venueId)
        val job = gate.arrive(venueId, Uuid.random(), "deal")

        job.cancel()

        assertTrue(gate.held(venueId).isEmpty())
    }

    /**
     * 在呼叫端執行緒上開始等待。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @param operation 工作名稱。
     * @return 等待的工作。不需停下時已經完成。
     */
    private fun DebugTablePresentationGate.arrive(venueId: Uuid, matchId: Uuid, operation: String): Job = scope.launch(start = CoroutineStart.UNDISPATCHED) { await(venueId, matchId, operation) }

    /** 放行或取消時在當下執行緒上接續的範圍。 */
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
}
