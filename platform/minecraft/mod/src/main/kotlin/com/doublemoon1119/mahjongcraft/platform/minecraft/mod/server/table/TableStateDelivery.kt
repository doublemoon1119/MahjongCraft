@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationEntry
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.minecraft.server.level.ServerPlayer
import java.util.IdentityHashMap
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * 將可重建桌況的回覆與桌子移除通知序列化到伺服器主執行緒。
 *
 * 準備內容可能掛起，因此送出前再次檢查 session 與位置條目身分。最後檢查與送出不可掛起。
 * 移除請求只登記記憶體標記，不等待交付鎖，避免主執行緒清理入口互相等待。
 *
 * 移除分兩個階段記錄：
 * - 開始清理（[beginRemoval]）：只擋住原來源之後的送出。清理失敗時以 [finishRemoval] 釋放。
 * - 已確定（[commitRemoval]）：清理成功、位置條目已刪除後登記，每桌一筆，較新的確定取代較舊的。只有已確定的移除可以送出
 *   （[sendRemoval]），送出時同 ID 的新登記可能已存在；在失效請求完成時以 [settleRemoval] 釋放。
 *
 * 會在客戶端留下桌級資料的其他通道經 [sendRecorded] 送出：同一段不掛起的臨界區內驗證來源、記下收件連線並排入封包，
 * [beginRemoval] 與 [commitRemoval] 也進入同一段臨界區。
 *
 * 收件記錄以位置條目保存：
 * - 客戶端以桌子識別碼存放這些資料，位置條目修正後仍留著，因此同桌被位置修正取代的舊條目的記錄會在新條目第一次記錄時併入。
 * - [commitRemoval] 把該桌所有條目的記錄移到這筆已確定移除自己的保留集合，同桌較舊的已確定移除剩下的保留也一併轉交。之後
 *   同 ID 新登記的記錄只記在新條目下，不會被舊移除取走，也不會吸走舊移除的收件者。
 * - 已不是玩家目前連線的記錄在下次記錄時捨棄，玩家離線時也立即捨棄；換線後的新連線會重新開始同步，舊連線不需要通知。
 *
 * @property dispatchers 伺服器主執行緒排程器。
 * @property environment 目前有效的桌級來源。
 * @property connections 玩家目前的連線。
 */
@OptIn(ExperimentalAtomicApi::class)
class TableStateDelivery(
    private val dispatchers: CoroutineDispatchers,
    private val environment: TableStateDeliveryEnvironment,
    private val connections: ObserverConnectionRegistry,
) {
    /** [sendRecorded]、[beginRemoval] 與 [sendRemoval] 的最後確認及入列共用的臨界區。內部不掛起。 */
    private val gate = Any()

    /** 以位置條目身分索引、經 [sendRecorded] 收過這個來源桌級資料的連線。只在 [gate] 內存取。 */
    private val recipients = IdentityHashMap<TableLocationEntry, MutableSet<MinecraftObserverConnection>>()

    /** 保護最後來源檢查及所有桌況封包交付，不與權威交易鎖共用。 */
    private val mutex = Mutex()

    /** 已開始清理的原來源。新條目即使 revision 相同也不會被舊標記阻擋。 */
    private val removals = AtomicReference<Map<Uuid, TableStateTicket>>(emptyMap())

    /** 每桌目前已確定、尚未完成的移除。只在 [gate] 內寫入。 */
    private val committed = AtomicReference<Map<Uuid, TableStateTicket>>(emptyMap())

    /** 已確定的移除要通知、尚未排入的連線。只在 [gate] 內存取。 */
    private val reserved = IdentityHashMap<TableStateTicket, MutableSet<MinecraftObserverConnection>>()

    /** 通過確認的移除送出動作正常結束時呼叫的動作（沒有可送的連線也算），在同一段臨界區內執行，不得掛起。 */
    private val removalDeliveredListeners = mutableListOf<(TableStateTicket) -> Unit>()

    /**
     * 登記離線時捨棄該連線的收件記錄。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.withEntryKind(WorldEntryKind.CLEANUP).onPlayerDisconnect(::forgetConnectionOf)
    }

    /**
     * 捨棄玩家這條連線的收件記錄。離線的連線收不到之後的移除通知。
     *
     * @param player 離線的玩家。
     */
    internal fun forgetConnectionOf(player: ServerPlayer) = synchronized(gate) {
        recipients.values.forEach { recorded -> recorded.removeAll { it.listener === player.connection } }
        recipients.values.removeAll { it.isEmpty() }
        reserved.values.forEach { recorded -> recorded.removeAll { it.listener === player.connection } }
    }

    /**
     * 登記通過確認的移除送出動作正常結束時要執行的動作，沒有可送的連線也會執行，例如忘記已發布的阻擋標示。在伺服器主執行緒、啟動時登記。
     *
     * @param listener 收到被移除來源的動作，不得掛起。
     */
    fun onRemovalDelivered(listener: (TableStateTicket) -> Unit) {
        removalDeliveredListeners += listener
    }

    /**
     * 取得工作建立時的來源，不存取原生世界物件。
     *
     * @param tableId 工作對應的桌子。
     * @return 有效來源票據。桌子或 session 不存在時為 null。
     */
    fun capture(tableId: Uuid): TableStateTicket? {
        val sessionId = environment.sessionId ?: return null
        val entry = environment.locationEntry(tableId) ?: return null
        val ticket = TableStateTicket(tableId, sessionId, entry)
        return ticket.takeIf(::isCurrent)
    }

    /** 目前的伺服器工作階段。沒有時為 null。任何執行緒都可讀取。 */
    val sessionId: Uuid? get() = environment.sessionId

    /**
     * 取得桌子目前的來源，不看移除標記，所以移除中的桌子也有來源。只讀目前的工作階段與位置條目，可在任何執行緒呼叫。
     *
     * @param tableId 桌子。
     * @return 來源票據。沒有工作階段或沒有位置條目時為 null。
     */
    fun identify(tableId: Uuid): TableStateTicket? {
        val sessionId = environment.sessionId ?: return null
        val entry = environment.locationEntry(tableId) ?: return null
        return TableStateTicket(tableId, sessionId, entry)
    }

    /**
     * 為已保存的位置條目建立目前工作階段的票據，不確認條目仍有效。用在內容產生時只保存了位置條目的通道，例如桌面阻擋標示；
     * 這些通道在工作階段結束時忘記保存的條目。
     *
     * @param entry 產生內容時的位置條目。
     * @return 目前工作階段的票據。沒有工作階段時為 null。
     */
    fun ticketFor(entry: TableLocationEntry): TableStateTicket? = environment.sessionId?.let { TableStateTicket(entry.tableId, it, entry) }

    /**
     * 檢查票據仍對應原來源，不只比較 revision 數字。
     *
     * @param ticket 工作建立時的來源。
     * @return 原 session 與位置條目仍有效且未開始移除時為 true。
     */
    fun isCurrent(ticket: TableStateTicket): Boolean = matchesSource(ticket) && removals.load()[ticket.tableId]?.let { it.sessionId == ticket.sessionId && it.entry === ticket.entry } != true

    /**
     * 檢查物理來源仍相同，允許本次正在移除的來源完成後續清理。
     *
     * @param ticket 清理前捕捉的來源。
     * @return session 與原位置條目仍相同時為 true。
     */
    fun hasSameSource(ticket: TableStateTicket): Boolean = matchesSource(ticket)

    /**
     * 登記開始清理的來源，後續工作不再送出它的桌況。
     *
     * @param ticket 清理前捕捉的來源。
     * @return 原來源仍相符並已登記時為 true。
     */
    fun beginRemoval(ticket: TableStateTicket): Boolean = synchronized(gate) {
        if (!matchesSource(ticket)) return false
        updateRemovals { it + (ticket.tableId to ticket) }
        true
    }

    /**
     * 清理成功、位置條目刪除後，把開始清理的標記改為已確定的移除。在刪除位置條目的同一次主執行緒執行內、登記失效之前呼叫。
     *
     * 該桌所有條目的收件記錄移到這筆移除的保留集合；同桌較舊的已確定移除被取代，它剩下的保留集合一併轉交。
     *
     * @param ticket 清理前捕捉的來源。
     * @return 同一工作階段且開始清理標記仍是 [ticket] 時為 true。
     */
    fun commitRemoval(ticket: TableStateTicket): Boolean = synchronized(gate) {
        if (environment.sessionId != ticket.sessionId || removals.load()[ticket.tableId] !== ticket) return false
        updateRemovals { it - ticket.tableId }
        val previous = committed.load()[ticket.tableId]
        committed.store(committed.load() + (ticket.tableId to ticket))
        val taken = recipients.keys.filter { it.tableId == ticket.tableId && it !== environment.locationEntry(ticket.tableId) }
        val records = taken.flatMapTo(mutableSetOf()) { recipients.remove(it).orEmpty() }
        previous?.let { reserved.remove(it) }?.let(records::addAll)
        reserved[ticket] = records
        true
    }

    /**
     * 確認已確定的移除仍是這張票據，供失效交付前的有效性檢查使用。
     *
     * @param ticket 已確定的移除。
     * @return 同一工作階段且同桌已確定的移除仍是 [ticket] 時為 true。
     */
    fun isRemovalCommitted(ticket: TableStateTicket): Boolean = environment.sessionId == ticket.sessionId && committed.load()[ticket.tableId] === ticket

    /**
     * 該桌是否有已確定、尚未完成的移除。阻擋標示在這段期間不更新這張桌子。
     *
     * @param tableId 桌子 UUID。
     * @return 有已確定的移除時為 true。
     */
    fun hasCommittedRemoval(tableId: Uuid): Boolean = tableId in committed.load()

    /**
     * 以產生內容時的來源送出會在客戶端留下桌級資料的封包，並記下收件連線供移除通知使用。只在伺服器主執行緒呼叫。
     *
     * 在同一段不掛起的臨界區內依序：確認 [ticket] 仍是目前來源且尚未開始移除、確認 [connection] 仍是玩家目前的連線、
     * 記下連線、呼叫 [send]。任一確認不成立時不記錄也不送出。
     *
     * @param ticket 產生這份內容時捕捉的來源。
     * @param connection 收件連線。
     * @param send 把封包排入 [connection] 的動作，不得掛起，也不得另排送出工作。
     * @return 已記錄並呼叫 [send] 時為 true。
     */
    fun sendRecorded(ticket: TableStateTicket, connection: MinecraftObserverConnection, send: () -> Unit): Boolean = synchronized(gate) {
        if (!isCurrent(ticket) || connections.current(connection.observerId) !== connection) return false
        val recorded = recipients.getOrPut(ticket.entry) { mergeReplacedRecords(ticket) }
        recorded.removeAll { connections.current(it.observerId) !== it }
        recorded += connection
        send()
        true
    }

    /**
     * 取出並清掉已確定移除的保留集合。在 [sendRemoval] 的送出動作內呼叫：確認通過之後、逐一排入移除通知之前取出。
     *
     * @param ticket 已確定的移除。
     * @return 收過這次登記桌級資料、尚未收到移除的連線。
     */
    fun takeRecordedRecipients(ticket: TableStateTicket): Set<MinecraftObserverConnection> = synchronized(gate) {
        if (environment.sessionId != ticket.sessionId) return emptySet()
        reserved.remove(ticket).orEmpty()
    }

    /**
     * 放回 [takeRecordedRecipients] 取出、但移除通知沒排入的連線，留給同一張票據重試時取出。在 [sendRemoval] 的送出動作內呼叫。
     *
     * @param ticket 已確定的移除。
     * @param connections 沒排入的連線。
     */
    fun restoreRecordedRecipients(ticket: TableStateTicket, connections: Set<MinecraftObserverConnection>) {
        if (connections.isEmpty()) return
        synchronized(gate) {
            if (isRemovalCommitted(ticket)) reserved.getOrPut(ticket) { mutableSetOf() } += connections
        }
    }

    /**
     * 取出同桌被位置修正取代的舊條目的記錄，併入 [ticket] 條目。只在 [gate] 內呼叫。
     *
     * 位置索引目前的條目與已開始清理的條目不算被取代，它們的記錄各自保留。已確定移除的保留集合不在這裡處理。
     *
     * @param ticket 要併入的來源。
     * @return 併入的連線。
     */
    private fun mergeReplacedRecords(ticket: TableStateTicket): MutableSet<MinecraftObserverConnection> {
        val kept = listOfNotNull(ticket.entry, environment.locationEntry(ticket.tableId), removals.load()[ticket.tableId]?.entry)
        val replaced = recipients.keys.filter { entry -> entry.tableId == ticket.tableId && kept.none { it === entry } }
        return replaced.flatMapTo(mutableSetOf()) { recipients.remove(it).orEmpty() }
    }

    /** 清除所有收件記錄、保留集合與移除標記。換伺服器工作階段時呼叫。 */
    fun clearAll() = synchronized(gate) {
        recipients.clear()
        reserved.clear()
        committed.store(emptyMap())
        removals.store(emptyMap())
    }

    /**
     * 在主執行緒序列準備並送出回覆。來源在等待或準備期間消失時略過。
     *
     * @param ticket 呼叫端在工作建立時捕捉的來源。
     * @param prepare 可掛起的內容準備。沒有可交付內容時回傳 null。
     * @param send 最後來源檢查後立即執行的送出動作，不得掛起。它自己仍可能決定不送。
     * @return 已呼叫 [send] 時為 true。
     */
    suspend fun <T : Any> prepareAndSend(
        ticket: TableStateTicket,
        prepare: suspend () -> T?,
        send: (T) -> Unit,
    ): Boolean = withContext(dispatchers.main) {
        mutex.withLock {
            if (!isCurrent(ticket)) return@withLock false
            val value = prepare() ?: return@withLock false
            if (!isCurrent(ticket)) return@withLock false
            send(value)
            true
        }
    }

    /**
     * 在相同交付序列送出已確定的桌子移除。送出時同 ID 的新登記可能已存在，客戶端在移除之後才收到新登記的內容。
     *
     * 取得交付鎖後，在與 [commitRemoval] 共用的臨界區內確認同一工作階段、同桌已確定的移除仍是 [ticket]，才執行 [send]。
     * [send] 正常結束後，在同一段臨界區內通知 [onRemovalDelivered] 登記的動作。較新的確定會換掉已確定的移除，因此等待交付鎖
     * 期間被取代的舊通知不會送出。
     *
     * @param ticket 已確定的移除。
     * @param send 不可掛起的移除通知送出動作，可在其中呼叫 [takeRecordedRecipients]。
     * @return 通過確認並執行了 [send] 時為 true。
     */
    suspend fun sendRemoval(ticket: TableStateTicket, send: () -> Unit): Boolean = withContext(dispatchers.main) {
        mutex.withLock {
            synchronized(gate) {
                if (!isRemovalCommitted(ticket)) return@withLock false
                send()
                removalDeliveredListeners.forEach { it(ticket) }
                true
            }
        }
    }

    /**
     * 釋放清理失敗的開始清理標記，不清掉同桌後來的請求。
     *
     * @param ticket 要釋放的來源票據。
     */
    fun finishRemoval(ticket: TableStateTicket) {
        updateRemovals { current ->
            if (current[ticket.tableId] === ticket) current - ticket.tableId else current
        }
    }

    /**
     * 失效請求完成（送達、拒送、來源無效、被新請求取代或同步狀態清除）時釋放已確定的移除與它的保留集合。只釋放仍是 [ticket] 的那一筆。
     *
     * @param ticket 已確定的移除。
     */
    fun settleRemoval(ticket: TableStateTicket) = synchronized(gate) {
        reserved.remove(ticket)
        if (committed.load()[ticket.tableId] === ticket) committed.store(committed.load() - ticket.tableId)
    }

    /**
     * 找到仍屬於指定失效請求的已確定移除，不讓舊失效交付使用新來源的票據。
     *
     * @param tableId 失效來源的桌子。
     * @param requestId 本次失效請求的唯一識別碼。
     * @return 符合請求身分的票據。已釋放或已取代時為 null。
     */
    fun removalTicket(tableId: Uuid, requestId: Uuid): TableStateTicket? = committed.load()[tableId]?.takeIf { it.requestId == requestId }

    /**
     * 檢查 session 與位置物件身分，不讀取原生世界。
     *
     * @param ticket 要檢查的來源。
     * @return 原來源仍存在時為 true。
     */
    private fun matchesSource(ticket: TableStateTicket): Boolean = environment.sessionId == ticket.sessionId && environment.locationEntry(ticket.tableId) === ticket.entry

    /**
     * 原子替換不可變移除標記快照，供清理及完成回呼在任意執行緒使用。
     *
     * @param update 由目前快照產生新快照的無副作用轉換。
     */
    private fun updateRemovals(update: (Map<Uuid, TableStateTicket>) -> Map<Uuid, TableStateTicket>) {
        while (true) {
            val current = removals.load()
            val next = update(current)
            if (removals.compareAndSet(current, next)) return
        }
    }
}
