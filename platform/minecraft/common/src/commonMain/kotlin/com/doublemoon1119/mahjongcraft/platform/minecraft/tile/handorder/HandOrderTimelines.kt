package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder

import kotlin.uuid.Uuid

/**
 * 客戶端各桌的本人手牌排列時間軸，以（場次、開局世代）區分，並依目前的對局選用一份。
 *
 * 接收：
 *
 * - [reset] 開始一份紀錄。同一份紀錄重複的 [reset] 忽略；同一個（場次、開局世代）換成新紀錄時取代舊的。
 * - [entry] 只收進目前保存的同一份紀錄。序號小於下一個待收序號的重複項目丟棄；跳號時照收，並回傳 [EntryResult.SKIPPED]。
 * - 每桌至多保存 [MAX_TIMELINES_PER_TABLE] 份，超過時丟掉最早開始的一份，但正在採用的一份不丟。
 *
 * 選用見 [seatedOrder]。同步輪次的檢查由呼叫端負責；清除只在呼叫端接受新的同步輪次或連線結束時以 [clear] 進行。
 */
class HandOrderTimelines {
    /** 各桌的時間軸，依開始的先後排列。 */
    private val tables = mutableMapOf<Uuid, MutableList<Timeline>>()

    /** 各桌正在採用的時間軸身分。 */
    private val inUse = mutableMapOf<Uuid, TimelineKey>()

    /**
     * 開始接收一份紀錄。
     *
     * @param venueId 桌子。
     * @param matchId 紀錄所屬場次。
     * @param openingGeneration 紀錄所屬的開局世代。
     * @param logId 紀錄。
     * @param firstSequence 接著送來的第一個項目序號。
     * @param backfill 交付方式，見 [HandOrderResetPayloadDto.backfill]。
     * @return 是否開始了一條時間軸。同一份紀錄已在接收時為 false，不做任何事。
     */
    fun reset(venueId: Uuid, matchId: Uuid, openingGeneration: Long, logId: Uuid, firstSequence: Long, backfill: Boolean): Boolean {
        val key = TimelineKey(matchId, openingGeneration)
        val timelines = tables.getOrPut(venueId) { mutableListOf() }
        if (timelines.any { it.key == key && it.logId == logId }) return false
        timelines.removeAll { it.key == key }
        timelines += Timeline(key, logId, backfill, firstSequence)
        while (timelines.size > MAX_TIMELINES_PER_TABLE) {
            val evicted = timelines.firstOrNull { it.key != inUse[venueId] } ?: break
            timelines.remove(evicted)
        }
        return true
    }

    /**
     * 收下一個項目。
     *
     * @param venueId 桌子。
     * @param logId 項目所屬的紀錄。
     * @param sequence 項目序號。
     * @param entry 項目。
     * @return 處理結果。
     */
    fun entry(venueId: Uuid, logId: Uuid, sequence: Long, entry: PrivateHandOrderEntry): EntryResult {
        val timeline = tables[venueId]?.firstOrNull { it.logId == logId } ?: return EntryResult.UNKNOWN_LOG
        if (sequence < timeline.nextSequence) return EntryResult.DUPLICATE
        val result = if (sequence > timeline.nextSequence) EntryResult.SKIPPED else EntryResult.ACCEPTED
        timeline.nextSequence = sequence + 1
        timeline.timeline.add(entry)
        return result
    }

    /**
     * 本人入座時採用的手牌排列。
     *
     * 1. 同一場、開局世代不小於對局的時間軸中，取開局世代最大、而且 [time] 已有生效項目的一份。
     * 2. 沒有時看開局世代等於對局的時間軸：
     *    - 沒有這份或它還沒收到項目時採用 [snapshotOrder]。
     *    - 已收到項目但都還沒生效時，[HandOrderResetPayloadDto.backfill] 為 false 採用空排列（由共享擺放呈現），為 true 採用
     *      [snapshotOrder]。
     * 3. 開局世代較小或別場的時間軸不採用。
     *
     * @param venueId 桌子。
     * @param matchId 對局的場次。
     * @param openingGeneration 對局的開局世代。
     * @param time 本幀世界時間，包含部分 tick。
     * @param snapshotOrder 依對局快照排出的本人排列。
     * @return 採用的排列。
     */
    fun seatedOrder(venueId: Uuid, matchId: Uuid, openingGeneration: Long, time: Double, snapshotOrder: () -> PrivateHandOrder): PrivateHandOrder = sample(venueId, matchId, openingGeneration, time, snapshotOrder).order

    /**
     * 本人入座時採用的手牌排列與它的來源，選用規則見 [seatedOrder]。
     *
     * @param venueId 桌子。
     * @param matchId 對局的場次。
     * @param openingGeneration 對局的開局世代。
     * @param time 本幀世界時間，包含部分 tick。
     * @param snapshotOrder 依對局快照排出的本人排列。
     * @return 採用的排列與來源。
     */
    fun sample(venueId: Uuid, matchId: Uuid, openingGeneration: Long, time: Double, snapshotOrder: () -> PrivateHandOrder): HandOrderSample {
        val candidates = tables[venueId].orEmpty().filter { it.key.matchId == matchId && it.key.openingGeneration >= openingGeneration }
        val latestEffectiveAt = candidates.mapNotNull { it.timeline.lastEffectiveAt }.maxOrNull()
        candidates.sortedByDescending { it.key.openingGeneration }.forEach { timeline ->
            timeline.timeline.orderAt(time)?.let { order ->
                inUse[venueId] = timeline.key
                return HandOrderSample(order, timeline.key.matchId, timeline.key.openingGeneration, latestEffectiveAt)
            }
        }
        val current = candidates.firstOrNull { it.key.openingGeneration == openingGeneration }
        if (current == null || current.timeline.isEmpty) return HandOrderSample(snapshotOrder(), null, null, latestEffectiveAt)
        inUse[venueId] = current.key
        return if (current.backfill) {
            HandOrderSample(snapshotOrder(), null, null, latestEffectiveAt)
        } else {
            HandOrderSample(EMPTY_ORDER, current.key.matchId, current.key.openingGeneration, latestEffectiveAt)
        }
    }

    /**
     * 一張桌子目前保存的某一場時間軸，包含只收到開頭、還沒有項目的時間軸。
     *
     * @param venueId 桌子。
     * @param matchId 場次。
     * @return 保存的時間軸的開局世代。
     */
    fun openingGenerations(venueId: Uuid, matchId: Uuid): Set<Long> = tables[venueId].orEmpty().filter { it.key.matchId == matchId }.mapTo(mutableSetOf()) { it.key.openingGeneration }

    /**
     * 一份紀錄下一個待收的序號，也就是已收到的項目數加上開頭的序號。
     *
     * @param venueId 桌子。
     * @param logId 紀錄。
     * @return 下一個待收序號。這張桌子沒有保存這份紀錄時為 null。
     */
    fun nextSequence(venueId: Uuid, logId: Uuid): Long? = tables[venueId]?.firstOrNull { it.logId == logId }?.nextSequence

    /** 清除所有桌子的時間軸。 */
    fun clear() {
        tables.clear()
        inUse.clear()
    }

    /** [entry] 的處理結果。 */
    enum class EntryResult {
        /** 依序收下。 */
        ACCEPTED,

        /** 中間少了項目，仍收下。 */
        SKIPPED,

        /** 已收過的序號，丟棄。 */
        DUPLICATE,

        /** 沒有保存這份紀錄，丟棄。 */
        UNKNOWN_LOG,
    }

    /**
     * 時間軸的身分。
     *
     * @property matchId 場次。
     * @property openingGeneration 開局世代。
     */
    private data class TimelineKey(val matchId: Uuid, val openingGeneration: Long)

    /**
     * 一份紀錄收到的項目。
     *
     * @property key 時間軸的身分。
     * @property logId 紀錄。
     * @property backfill 交付方式，見 [HandOrderResetPayloadDto.backfill]。
     * @property nextSequence 下一個待收序號。
     * @property timeline 收到的項目。
     */
    private class Timeline(
        val key: TimelineKey,
        val logId: Uuid,
        val backfill: Boolean,
        var nextSequence: Long,
        val timeline: PrivateHandOrderTimeline = PrivateHandOrderTimeline(),
    )

    private companion object {
        /** 每桌至多保存的時間軸份數。 */
        const val MAX_TIMELINES_PER_TABLE: Int = 3

        /** 空排列：本人排列還沒開始，由共享擺放呈現。 */
        val EMPTY_ORDER: PrivateHandOrder = PrivateHandOrder(standing = emptyList(), drawnId = null, unsortedIds = emptyList())
    }
}
