package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [HandOrderTimelines] 的接收規則與本人入座時的選用規則。 */
class HandOrderTimelinesTest {
    /** 桌子。 */
    private val venueId = Uuid.random()

    /** 對局的場次。 */
    private val matchId = Uuid.random()

    /** 快照排出的排列。 */
    private val snapshot = order(Uuid.random())

    /** 受測物件。 */
    private val timelines = HandOrderTimelines()

    /** 沒有時間軸時採用快照。 */
    @Test
    fun `without a timeline the snapshot order is used`() {
        assertEquals(snapshot, select(openingGeneration = 0L, time = 10.0))
    }

    /** 已生效的項目優先於快照。 */
    @Test
    fun `an effective entry of the current opening is used`() {
        val dealt = order(Uuid.random())
        val log = reset(openingGeneration = 1L, backfill = true)
        timelines.entry(venueId, log, 0L, PrivateHandOrderEntry(effectiveAt = 5L, order = dealt))

        assertEquals(dealt, select(openingGeneration = 1L, time = 5.0))
    }

    /** 有項目但都還沒生效時：即時開始的紀錄採用空排列，補送的紀錄採用快照。 */
    @Test
    fun `entries not yet effective depend on whether the log was backfilled`() {
        val live = reset(openingGeneration = 1L, backfill = false)
        timelines.entry(venueId, live, 0L, PrivateHandOrderEntry(effectiveAt = 20L, order = order(Uuid.random())))
        assertEquals(EMPTY, select(openingGeneration = 1L, time = 10.0))

        val backfilled = reset(openingGeneration = 1L, backfill = true)
        timelines.entry(venueId, backfilled, 0L, PrivateHandOrderEntry(effectiveAt = 20L, order = order(Uuid.random())))
        assertEquals(snapshot, select(openingGeneration = 1L, time = 10.0))
    }

    /** 收到 reset 但還沒有項目時採用快照，不論是否補送。 */
    @Test
    fun `a log without entries falls back to the snapshot`() {
        reset(openingGeneration = 1L, backfill = false)

        assertEquals(snapshot, select(openingGeneration = 1L, time = 10.0))
    }

    /** 比對局新的開局已有生效項目時採用它；較舊開局或別場的時間軸不採用。 */
    @Test
    fun `a later opening is used early and earlier openings or other matches are ignored`() {
        val later = order(Uuid.random())
        timelines.entry(venueId, reset(openingGeneration = 2L, backfill = false), 0L, PrivateHandOrderEntry(effectiveAt = 5L, order = later))
        assertEquals(later, select(openingGeneration = 1L, time = 6.0))

        assertEquals(snapshot, select(openingGeneration = 3L, time = 6.0))
        val otherMatchLog = Uuid.random()
        timelines.reset(venueId, Uuid.random(), 3L, otherMatchLog, 0L, backfill = false)
        timelines.entry(venueId, otherMatchLog, 0L, PrivateHandOrderEntry(effectiveAt = 5L, order = order(Uuid.random())))
        assertEquals(snapshot, select(openingGeneration = 3L, time = 6.0))
    }

    /** 讀取來源：取自時間軸時帶它的場次與開局世代，最晚生效時間涵蓋所有可採用的時間軸。 */
    @Test
    fun `a sample reports its source and the latest effective time`() {
        assertEquals(HandOrderSample(snapshot, null, null, null), timelines.sample(venueId, matchId, 1L, 6.0) { snapshot })
        val dealt = order(Uuid.random())
        val log = reset(openingGeneration = 1L, backfill = true)
        timelines.entry(venueId, log, 0L, PrivateHandOrderEntry(effectiveAt = 5L, order = dealt))
        timelines.entry(venueId, log, 1L, PrivateHandOrderEntry(effectiveAt = 30L, order = order(Uuid.random())))

        assertEquals(HandOrderSample(dealt, matchId, 1L, 30L), timelines.sample(venueId, matchId, 1L, 6.0) { snapshot })
        assertEquals(HandOrderSample(snapshot, null, null, null), timelines.sample(venueId, matchId, 2L, 6.0) { snapshot })
    }

    /** 同一份紀錄重複 reset 時回報沒有開始新的時間軸並保留已收的項目；重複的序號丟棄，跳號照收。 */
    @Test
    fun `repeated resets and duplicate entries are ignored and gaps are accepted`() {
        val first = order(Uuid.random())
        val log = reset(openingGeneration = 0L, backfill = true)
        assertEquals(HandOrderTimelines.EntryResult.ACCEPTED, timelines.entry(venueId, log, 0L, PrivateHandOrderEntry(1L, first)))
        assertFalse(timelines.reset(venueId, matchId, 0L, log, 0L, backfill = true))

        assertEquals(HandOrderTimelines.EntryResult.DUPLICATE, timelines.entry(venueId, log, 0L, PrivateHandOrderEntry(2L, order(Uuid.random()))))
        assertEquals(first, select(openingGeneration = 0L, time = 3.0))
        assertEquals(HandOrderTimelines.EntryResult.SKIPPED, timelines.entry(venueId, log, 2L, PrivateHandOrderEntry(4L, snapshot)))
        assertEquals(HandOrderTimelines.EntryResult.UNKNOWN_LOG, timelines.entry(venueId, Uuid.random(), 0L, PrivateHandOrderEntry(4L, snapshot)))
    }

    /** 每桌至多保存三份，超過時丟掉最早的一份，但正在採用的一份不丟。 */
    @Test
    fun `at most three timelines are kept and the one in use survives`() {
        val inUse = order(Uuid.random())
        timelines.entry(venueId, reset(openingGeneration = 0L, backfill = true), 0L, PrivateHandOrderEntry(1L, inUse))
        assertEquals(inUse, select(openingGeneration = 0L, time = 1.0))
        val second = reset(openingGeneration = 1L, backfill = true)
        reset(openingGeneration = 2L, backfill = true)
        reset(openingGeneration = 3L, backfill = true)

        assertEquals(inUse, select(openingGeneration = 0L, time = 1.0))
        assertEquals(HandOrderTimelines.EntryResult.UNKNOWN_LOG, timelines.entry(venueId, second, 0L, PrivateHandOrderEntry(1L, snapshot)))
    }

    /** 清除後回到快照。 */
    @Test
    fun `clearing drops every timeline`() {
        timelines.entry(venueId, reset(openingGeneration = 0L, backfill = true), 0L, PrivateHandOrderEntry(1L, order(Uuid.random())))

        timelines.clear()

        assertEquals(snapshot, select(openingGeneration = 0L, time = 1.0))
    }

    /**
     * 以新紀錄開始接收。
     *
     * @param openingGeneration 紀錄的開局世代。
     * @param backfill 是否補送。
     * @return 紀錄。
     */
    private fun reset(openingGeneration: Long, backfill: Boolean): Uuid = Uuid.random().also { logId ->
        assertTrue(timelines.reset(venueId, matchId, openingGeneration, logId, firstSequence = 0L, backfill = backfill))
    }

    /** 列出一張桌子某一場保存的時間軸，不含其他場次與其他桌子。 */
    @Test
    fun `opening generations list the kept timelines of one match`() {
        reset(openingGeneration = 1L, backfill = false)
        reset(openingGeneration = 2L, backfill = true)
        timelines.reset(venueId, Uuid.random(), openingGeneration = 3L, logId = Uuid.random(), firstSequence = 0L, backfill = false)
        timelines.reset(Uuid.random(), matchId, openingGeneration = 4L, logId = Uuid.random(), firstSequence = 0L, backfill = false)

        assertEquals(setOf(1L, 2L), timelines.openingGenerations(venueId, matchId))
    }

    @Test
    fun `the next sequence counts from the log's first sequence and follows received entries`() {
        val log = Uuid.random()
        assertTrue(timelines.reset(venueId, matchId, openingGeneration = 0L, logId = log, firstSequence = 4L, backfill = true))
        assertEquals(4L, timelines.nextSequence(venueId, log))

        timelines.entry(venueId, log, 4L, PrivateHandOrderEntry(1L, order(Uuid.random())))
        timelines.entry(venueId, log, 6L, PrivateHandOrderEntry(2L, order(Uuid.random())))

        assertEquals(7L, timelines.nextSequence(venueId, log))
        assertNull(timelines.nextSequence(venueId, Uuid.random()))
        assertNull(timelines.nextSequence(Uuid.random(), log))
    }

    /**
     * 選用本人排列。
     *
     * @param openingGeneration 對局的開局世代。
     * @param time 本幀世界時間。
     * @return 採用的排列。
     */
    private fun select(openingGeneration: Long, time: Double): PrivateHandOrder = timelines.seatedOrder(venueId, matchId, openingGeneration, time) { snapshot }

    /**
     * 只有一張立牌的排列。
     *
     * @param tileId 立牌。
     * @return 排列。
     */
    private fun order(tileId: Uuid) = PrivateHandOrder(standing = listOf(tileId), drawnId = null, unsortedIds = emptyList())

    private companion object {
        /** 空排列。 */
        val EMPTY = PrivateHandOrder(standing = emptyList(), drawnId = null, unsortedIds = emptyList())
    }
}
