@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryWriteProbe
import kotlin.uuid.Uuid

/**
 * 確認關服的最後寫入把一場已結束對局的最後一筆交易寫進牌譜資料庫，重開後只靠資料庫裡的事件封存。
 *
 * 第一段（[hold]）：
 * - 背景寫入一律留下指定對局回到房間的那一筆交易（回到房間事件與同一交易的其他事件），其他事件照常寫入。
 * - 這場更早的事件都已寫入並從待寫佇列移除、只剩留下的交易時，才算留住（[holdsTerminal]）。
 * - 進入停止時記下這場仍待寫的事件；它們必須正好是留下的交易，最後寫入提交的這場事件也必須正好是它們。
 * - 背景寫入看過的與最後寫入提交的這場事件，序號必須從 1 起連續、沒有缺號；同一序號每次看到的內容必須相同。
 *   這些事件就是這場應有的完整事件，第二段拿它算出的牌譜比對封存的牌譜。
 *
 * 第二段（[watch]）：只觀察不留事件。這場的事件不得出現在待寫佇列，也就是存檔裡沒有可以補寫的副本，封存只能來自資料庫。
 *
 * 寫入器的方法在寫入的執行緒上呼叫；狀態以這個物件的鎖保護，鎖內不等待、不做 I/O。
 */
internal class AutotestStopFlush : HistoryWriteProbe {
    /** 指定的對局。尚未指定時為 null。 */
    private var target: Uuid? = null

    /** 第一段為 true：留下回到房間的那一筆交易。第二段為 false：只觀察。 */
    private var holding = false

    /** 背景寫入最近一次留下的這場事件。 */
    private var held: Set<HistoryOutboxEvent> = emptySet()

    /** 背景寫入最近一次看到的這場待寫事件是否只剩留下的事件。 */
    private var drained = false

    /** 背景寫入看過的事件，依場次與序號。指定對局之前就開始記，開局後到指定之間寫入的事件也算在內。 */
    private val seenEvents = mutableMapOf<Uuid, MutableMap<Long, HistoryOutboxEvent>>()

    /** 同一序號前後看到不同內容的描述。 */
    private val conflicts = mutableListOf<String>()

    /** 進入停止時這場仍待寫的事件。還沒進入停止時為 null。 */
    private var pendingAtStop: Set<HistoryOutboxEvent>? = null

    /** 最後寫入提交的這場事件。 */
    private val committed = mutableListOf<HistoryOutboxEvent>()

    /**
     * 第一段：指定要把最後一筆交易留到關服才寫入的對局。只指定一次。
     *
     * @param matchId 對局識別碼。
     */
    fun hold(matchId: Uuid) = choose(matchId, holding = true)

    /**
     * 第二段：指定第一段留到關服才寫入的對局，只觀察它是否出現在待寫佇列。只指定一次。
     *
     * @param matchId 對局識別碼。
     */
    fun watch(matchId: Uuid) = choose(matchId, holding = false)

    /**
     * 指定對局。
     *
     * @param matchId 對局識別碼。
     * @param holding 是否留下回到房間的那一筆交易。
     */
    private fun choose(matchId: Uuid, holding: Boolean) {
        synchronized(this) {
            check(target == null) { "The stop flush match is already chosen" }
            target = matchId
            this.holding = holding
        }
    }

    /** @return 指定的對局；尚未指定時為 null。 */
    fun targetMatchId(): Uuid? = synchronized(this) { target }

    /** @return 第一段已留住回到房間的那一筆交易，而且這場更早的事件都已寫入時為 true。 */
    fun holdsTerminal(): Boolean = synchronized(this) { drained && held.any { it.fact == HistoryFact.ReturnedToRoom } }

    /** @return 第二段時，這場的事件出現在待寫佇列過時為 true。 */
    fun pendingSeenAfterRestart(): Boolean = synchronized(this) { !holding && target?.let(seenEvents::get).orEmpty().isNotEmpty() }

    override fun heldFromBackgroundWrite(candidates: List<HistoryOutboxEvent>): Set<HistoryOutboxEvent> = synchronized(this) {
        candidates.forEach(::observe)
        val matchId = target ?: return emptySet()
        if (!holding) return emptySet()
        val ofMatch = candidates.filter { it.matchId == matchId }
        val terminal = ofMatch.firstOrNull { it.fact == HistoryFact.ReturnedToRoom } ?: return emptySet()
        val chosen = ofMatch.filterTo(mutableSetOf()) { it.sequence >= terminal.transactionFirstSequence }
        held = chosen
        drained = chosen.size == ofMatch.size
        chosen
    }

    override fun onFinalWriteCommitted(events: List<HistoryOutboxEvent>) {
        synchronized(this) {
            val matchId = target ?: return
            events.filter { it.matchId == matchId }.forEach { event ->
                observe(event)
                committed += event
            }
        }
    }

    /**
     * 記下看到的事件；同一序號先前看到不同內容時記為衝突。呼叫端持有這個物件的鎖。
     *
     * @param event 看到的事件。
     */
    private fun observe(event: HistoryOutboxEvent) {
        val previous = seenEvents.getOrPut(event.matchId) { mutableMapOf() }.putIfAbsent(event.sequence, event)
        if (previous != null && previous != event) conflicts += "${event.matchId}#${event.sequence}"
    }

    /**
     * 進入停止時呼叫：記下指定對局仍待寫的事件。只讀已發布的狀態，不等待；留下的事件背景寫入不會寫，已發布的狀態看得到它們。
     *
     * @param store 這個存檔的權威狀態。
     */
    fun onStopping(store: AuthoritativeStateStore) {
        val pending = store.state.value.historyRecordingState.pendingEvents
        synchronized(this) {
            val matchId = target ?: return
            if (holding && pendingAtStop == null) pendingAtStop = pending.filterTo(mutableSetOf()) { it.matchId == matchId }
        }
    }

    /**
     * 第一段關服完成後檢查。
     *
     * @return 全部檢查都通過時，這場依序號排列的完整事件；否則為 null。
     */
    fun AutotestServerContext.verify(): List<HistoryOutboxEvent>? {
        val snapshot = synchronized(this@AutotestStopFlush) {
            Verification(
                matchId = target,
                held = held,
                pendingAtStop = pendingAtStop,
                events = target?.let(seenEvents::get).orEmpty().toSortedMap().values.toList(),
                conflicts = conflicts.toList(),
            )
        }
        if (!check("A finished match is held back for the stop flush", snapshot.matchId != null)) return null
        val pending = snapshot.pendingAtStop ?: return null.also { check("The stop flush records the pending events when the server starts stopping", false) }
        val heldOk = check(
            name = "Only the held return to the room is pending when the server stops",
            passed = pending == snapshot.held && pending.any { it.fact == HistoryFact.ReturnedToRoom },
            detail = "pending ${describe(pending)}; held ${describe(snapshot.held)}",
        )
        val written = synchronized(this@AutotestStopFlush) { committed.toSet() }
        val writtenOk = check("The stop flush writes exactly the held events of the match", written == pending, "pending ${describe(pending)}; written ${describe(written)}")
        val sequences = snapshot.events.map { it.sequence }
        val complete = check(
            name = "The match's events written to the history database have no missing sequence",
            passed = sequences.isNotEmpty() && sequences == (1L..sequences.size).toList(),
            detail = "${sequences.size} sequences, highest ${sequences.maxOrNull()}",
        )
        val consistent = check("Every observation of a history event has the same content", snapshot.conflicts.isEmpty(), snapshot.conflicts.joinToString())
        return snapshot.events.takeIf { heldOk && writtenOk && complete && consistent }
    }

    /**
     * 檢查時讀出的狀態。
     *
     * @property matchId 指定的對局。
     * @property held 背景寫入最近一次留下的事件。
     * @property pendingAtStop 進入停止時仍待寫的事件。
     * @property events 看過的這場事件，依序號排列。
     * @property conflicts 同一序號前後看到不同內容的描述。
     */
    private data class Verification(
        val matchId: Uuid?,
        val held: Set<HistoryOutboxEvent>,
        val pendingAtStop: Set<HistoryOutboxEvent>?,
        val events: List<HistoryOutboxEvent>,
        val conflicts: List<String>,
    )

    /**
     * 列出事件的序號與種類。
     *
     * @param events 事件。
     * @return 依序號排列的描述。
     */
    private fun describe(events: Collection<HistoryOutboxEvent>): String = events.sortedBy { it.sequence }.joinToString { "${it.sequence}:${it.fact::class.simpleName}" }
}
