package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableControllerState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyContribution
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusyKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.busy.TableBusySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.PresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import net.minecraft.core.BlockPos
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.uuid.Uuid

/**
 * 記錄各張牌桌是否仍有待執行的呈現工作、阻塞操作的時間軸或實體動畫，任何執行緒都能直接讀取，不查詢世界。
 *
 * - 每張桌一份不可變的 [TableBusySnapshot]，以原子方式整份替換。快照記著各個世界來源的忙碌時段與待執行工作的標記。
 * - 世界來源由伺服器主執行緒在改變當下發布：
 *   - 牌、骰子與擲骰演出實體（[TableBusySource]）在進入世界時登記，離開世界時移除，狀態改變時重新發布；
 *   - 麻將桌控制點以「維度與位置」登記，同一位置只認最後附加的那一次，較早附加的實例的通知不影響替換後的來源。
 *     控制點的時段都是遊戲時間的截止點，卸載之後時間照樣前進，到期自然結束，所以不另外移除。
 *     讀取時只算位置等於牌桌登記位置的控制點：同一張桌的舊複本、搬走或取消登記的牌桌不讓它忙碌。讀取前後登記位置改變時重新讀取，
 *     不會在搬移途中漏掉新位置的控制點。
 *   - 不在登記位置、時段也都已結束的控制點，在發布遊戲時間時定期移除，記錄不會隨造訪過的位置累積。
 *     被移除的控制點仍在世界裡時（例如之後被登記成牌桌位置），下一次改變會重新登記自己。
 * - 時段以伺服器主執行緒每 tick 結束時發布的各維度遊戲時間比較，最多落後一個 tick，只會讓忙碌多持續一點。
 * - 待執行工作以 [beginPending] 的標記追蹤，避免實體尚未生成時誤判為不忙碌。標記屬於一場對局，只有場次等於場地目前那一場的
 *   標記才讓桌子忙碌：舊場的工作在換場後不影響新場，第一次開局在提交前取得的預約等對局提交後才生效。標記可從任何執行緒完成。
 * - 獲准不阻塞整桌的中途和牌動畫不計入整桌忙碌。
 * - 開檔還沒完成第一次登記（[markSeeded]）之前與 [close] 之後，每張桌都算忙碌，也都算在播放中途和牌演出。
 *   讀取在讀完資料之後才確認狀態，所以與 [close] 同時進行的讀取不會看到清到一半的資料而回答不忙碌。
 *   [close] 之後的發布與 lease 不再生效；與 [close] 同時寫入的殘留資料也不會被讀到。
 * - 開發工具的預覽實體以預覽自己的識別碼登記，不屬於任何真實牌桌。
 *
 * @property matchLookup 查詢場地目前的場次。
 * @property tableLocations 牌桌登記的位置，用來只算登記位置上的控制點。
 */
class TablePresentationBusyTracker(
    private val matchLookup: PresentationMatchLookup,
    private val tableLocations: TableLocationRegistry,
) {
    /** 各張牌桌目前發布的快照。只經由 [update] 改變。 */
    private val tables: ConcurrentHashMap<Uuid, TableBusySnapshot> = ConcurrentHashMap()

    /** 各維度已發布的遊戲時間。 */
    private val gameTimes: AtomicReference<Map<String, Long>> = AtomicReference(emptyMap())

    /** 開檔後已完成第一次登記。 */
    @Volatile
    private var seeded: Boolean = false

    /** 已經關閉，不再接受寫入。 */
    @Volatile
    private var closed: Boolean = false

    /** 各個世界來源目前發布在哪張桌。 */
    private val sourceTables: ConcurrentHashMap<BusySourceKey, Uuid> = ConcurrentHashMap()

    /** 登記中的實體來源與它所在的維度。 */
    private val registeredSources: ConcurrentHashMap<BusySourceKey.Instance, String> = ConcurrentHashMap()

    /** 各個控制點位置最後一次附加的記號；不持有方塊實體。 */
    private val controllerOwners: ConcurrentHashMap<BusySourceKey.Controller, Any> = ConcurrentHashMap()

    /** 發布遊戲時間的次數，用來定期移除過期的控制點。只在伺服器主執行緒使用。 */
    private var publications: Int = 0

    /** 測試用：通過關閉檢查之後、進入 compute 之前呼叫。 */
    internal var beforeUpdate: () -> Unit = {}

    /** 測試用：讀完登記位置之後、讀快照之前呼叫。 */
    internal var afterLocationRead: () -> Unit = {}

    /** 跨 server session 單調遞增，避免舊 lease 遲到完成時命中新 session 的 ID。 */
    private val nextLeaseId = AtomicLong()

    /**
     * 發布各維度目前的遊戲時間。只在伺服器主執行緒呼叫。
     *
     * @param times 各維度識別碼與遊戲時間。
     */
    fun publishGameTimes(times: Map<String, Long>) {
        if (closed) return
        gameTimes.set(times.toMap())
        if (++publications % RETIREMENT_INTERVAL == 0) retireDetachedControllers(times)
    }

    /**
     * 移除不在登記位置、時段也都已結束的控制點。只在伺服器主執行緒呼叫。
     *
     * @param times 剛發布的遊戲時間。
     */
    private fun retireDetachedControllers(times: Map<String, Long>) {
        sourceTables.forEach { (key, tableId) ->
            if (key !is BusySourceKey.Controller || isRegisteredLocation(tableLocations.get(tableId), key)) return@forEach
            val contributions = snapshot(tableId).sources[key].orEmpty()
            if (contributions.any { it.isActive(times) }) return@forEach
            controllerOwners.remove(key)
            publish(key, null, emptyList())
        }
    }

    /** 開檔的第一次登記完成，之後依登記的來源判斷忙碌。關閉之後不做任何事。 */
    fun markSeeded() {
        if (!closed) seeded = true
    }

    /** 世界與執行期結束時關閉：之後每張桌都算忙碌，清除所有來源、lease 與遊戲時間，不再接受寫入。 */
    fun close() {
        closed = true
        seeded = false
        controllerOwners.clear()
        registeredSources.clear()
        sourceTables.clear()
        tables.clear()
        gameTimes.set(emptyMap())
    }

    /**
     * 登記進入世界的實體來源並發布它目前的時段。只在伺服器主執行緒呼叫。
     *
     * @param source 實體。
     * @param dimensionId 實體所在維度的識別碼。
     */
    fun registerSource(source: TableBusySource, dimensionId: String) {
        if (closed) return
        val key = BusySourceKey.Instance(source)
        registeredSources[key] = dimensionId
        publish(key, source.busyTableId, source.busyContributions(dimensionId))
    }

    /**
     * 重新發布實體來源目前的時段。只在伺服器主執行緒呼叫；這個實例沒有登記時不做任何事。
     *
     * @param source 實體。
     */
    fun refreshSource(source: TableBusySource) {
        if (closed) return
        val key = BusySourceKey.Instance(source)
        val dimensionId = registeredSources[key] ?: return
        publish(key, source.busyTableId, source.busyContributions(dimensionId))
    }

    /**
     * 移除離開世界的實體來源。只在伺服器主執行緒呼叫。
     *
     * @param source 實體。
     */
    fun unregisterSource(source: TableBusySource) {
        val key = BusySourceKey.Instance(source)
        if (registeredSources.remove(key) == null) return
        publish(key, null, emptyList())
    }

    /**
     * 登記附加到世界的控制點並發布它目前的時段，之後它的狀態改變時自動重新發布。只在伺服器主執行緒呼叫。
     *
     * 同一位置已附加過時改認這一次，較早附加的實例之後的通知不再發布。
     *
     * @param dimensionId 控制點所在維度的識別碼。
     * @param position 控制點位置的壓縮值。
     * @param state 控制點的狀態。
     */
    fun attachController(dimensionId: String, position: Long, state: MahjongTableControllerState) {
        if (closed) return
        val key = BusySourceKey.Controller(dimensionId, position)
        val token = Any()
        controllerOwners[key] = token
        state.busyObserver = { refreshController(key, token, state) }
        refreshController(key, token, state)
    }

    /**
     * 依控制點狀態重新發布。[token] 不是這個位置最後一次附加的記號時不做任何事；這個位置的記錄已被定期移除時，改認 [token]。
     *
     * @param key 控制點位置。
     * @param token 附加時配發的記號。
     * @param state 通知改變的狀態實例。
     */
    private fun refreshController(key: BusySourceKey.Controller, token: Any, state: MahjongTableControllerState) {
        if (closed) return
        // 被定期移除之後，同一個實例的下一次改變重新取得這個位置；被其他實例取代時不會是 null，舊實例照舊不發布。
        val owner = controllerOwners.putIfAbsent(key, token) ?: token
        if (owner !== token) return
        val contributions = buildList {
            if (state.presentationBusyUntilGameTime > 0L) {
                add(TableBusyContribution(TableBusyKind.WHOLE_TABLE, key.dimensionId, until = state.presentationBusyUntilGameTime))
            }
            if (state.continuingWinPresentationBusyUntilGameTime > 0L) {
                add(TableBusyContribution(TableBusyKind.CONTINUING_WIN, key.dimensionId, until = state.continuingWinPresentationBusyUntilGameTime))
            }
        }
        publish(key, state.tableId, contributions)
    }

    /**
     * 把一個世界來源發布到 [tableId]；來源原本在另一張桌時先從那張桌移除。
     *
     * @param key 來源。
     * @param tableId 來源目前所屬的牌桌。null 時只移除。
     * @param contributions 來源目前的時段。
     */
    private fun publish(key: BusySourceKey, tableId: Uuid?, contributions: List<TableBusyContribution>) {
        if (closed) return
        val previous = if (tableId == null) sourceTables.remove(key) else sourceTables.put(key, tableId)
        if (previous != null && previous != tableId) update(previous) { it.withoutSource(key) }
        if (tableId != null) update(tableId) { it.withSource(key, contributions) }
    }

    /**
     * 以原子方式替換一張桌的快照。
     *
     * @param tableId 牌桌。
     * @param transform 由目前快照算出新快照。
     */
    private fun update(tableId: Uuid, transform: (TableBusySnapshot) -> TableBusySnapshot) {
        if (closed) return
        beforeUpdate()
        // 在 compute 內再確認一次：close 先設定 closed 才清除，清除會等進行中的 compute 結束，所以不會在清除之後留下資料。
        tables.compute(tableId) { _, current -> if (closed) null else transform(current ?: TableBusySnapshot.EMPTY).takeUnless { it.isEmpty } }
    }

    /**
     * 一張牌桌目前發布的快照。
     *
     * @param tableId 牌桌。
     * @return 快照。沒有任何來源時為空快照。
     */
    internal fun snapshot(tableId: Uuid): TableBusySnapshot = tables[tableId] ?: TableBusySnapshot.EMPTY

    /**
     * 註冊表記著的來源、控制點與快照筆數的總和。供測試確認關閉之後沒有寫入。
     *
     * @return 筆數。
     */
    internal fun recordedSourceCount(): Int = sourceTables.size + controllerOwners.size + registeredSources.size + tables.size

    /**
     * 建立一張屬於單一非同步呈現工作的 lease。可從任何執行緒呼叫。
     *
     * @param tableId 需要暫時標記忙碌的牌桌識別碼。
     * @param matchId 這份工作所屬的場次。
     * @param operation 供診斷使用的工作名稱。
     * @return 完成時只會移除自己 token 的 lease。
     */
    fun beginPending(tableId: Uuid, matchId: Uuid, operation: String): PendingLease {
        val leaseId = nextLeaseId.incrementAndGet()
        update(tableId) { it.withLease(leaseId, PendingToken(matchId, operation)) }
        return PendingLease(tableId, leaseId, operation)
    }

    /** 清除目前所有牌桌的 pending token。世界來源不受影響。既有 lease 之後完成時不會影響新 lease。 */
    fun clearAll() {
        tables.keys.forEach { tableId -> update(tableId) { it.withoutLeases { true } } }
    }

    /**
     * 清除指定桌子上屬於 [matchId] 的待執行 lease。其他場次與其他桌子的呈現工作不受影響。
     *
     * @param tableId 桌子。
     * @param matchId 要清除的場次。
     */
    fun clear(tableId: Uuid, matchId: Uuid) {
        update(tableId) { it.withoutLeases { token -> token.matchId == matchId } }
    }

    /**
     * 一張只可完成一次的非同步呈現工作 lease。
     *
     * @property tableId lease 所屬桌子。
     * @property leaseId 此 tracker 配發的唯一 token。
     * @property operation 建立此 lease 時提供的診斷工作名稱。
     */
    inner class PendingLease internal constructor(
        private val tableId: Uuid,
        internal val leaseId: Long,
        val operation: String,
    ) {
        /** 防止同一 lease 重複完成時再次存取 tracker。 */
        private val completed = AtomicBoolean(false)

        /** 完成此 lease。重複呼叫不會影響其他工作的 token。可從任何執行緒呼叫。 */
        fun complete() {
            if (!completed.compareAndSet(false, true)) return
            update(tableId) { it.withoutLease(leaseId) }
        }
    }

    /**
     * 列出桌子上尚未完成的 lease 的工作名稱，不分場次。供開發工具觀察。
     *
     * @param tableId 要查詢的桌子。
     * @return 工作名稱，同名的工作各列一次。沒有時為空。
     */
    fun pendingOperations(tableId: Uuid): List<String> = snapshot(tableId).leases.values.map { it.operation }

    /**
     * 整桌是否仍被呈現工作或動畫占用，以場地目前已發布的場次過濾 lease。可從任何執行緒呼叫，只讀已發布的狀態。
     *
     * @param tableId 要查詢的桌子。
     * @param excluding 不算的 lease。null 時每張都算。
     * @return 開檔登記還沒完成、有屬於目前場次的待執行工作（[excluding] 除外），或有生效中的整桌時段時為 true。
     */
    fun isBusy(tableId: Uuid, excluding: PendingLease? = null): Boolean = isBusyFor(tableId, matchLookup.currentGame(tableId)?.matchId, excluding)

    /**
     * 整桌是否仍被呈現工作或動畫占用，以指定的場次過濾 lease，例如交易自己讀到的對局。可從任何執行緒呼叫，不讀權威狀態。
     *
     * @param tableId 要查詢的桌子。
     * @param matchId 算 lease 的場次。null 時不算任何 lease。
     * @param excluding 不算的 lease。null 時每張都算。
     * @return 開檔登記還沒完成、有屬於 [matchId] 的待執行工作（[excluding] 除外），或有生效中的整桌時段時為 true。
     */
    fun isBusyFor(tableId: Uuid, matchId: Uuid?, excluding: PendingLease? = null): Boolean = isBusyFor(tableId, matchId, excluding, includeContinuingWin = false)

    /**
     * 整桌是否仍被占用，或仍在播放中途和牌演出；兩項都從同一份快照判斷，用於讓對局往下一步推進的寫入。可從任何執行緒呼叫，
     * 不讀權威狀態。
     *
     * @param tableId 要查詢的桌子。
     * @param matchId 算 lease 的場次。null 時不算任何 lease。
     * @param excluding 不算的 lease。null 時每張都算。
     * @return [isBusyFor] 為 true，或中途和牌時段仍生效時為 true。
     */
    fun isProgressionBusyFor(tableId: Uuid, matchId: Uuid?, excluding: PendingLease? = null): Boolean = isBusyFor(tableId, matchId, excluding, includeContinuingWin = true)

    /**
     * 從同一份快照判斷整桌忙碌，必要時一併判斷中途和牌。
     *
     * @param tableId 要查詢的桌子。
     * @param matchId 算 lease 的場次。null 時不算任何 lease。
     * @param excluding 不算的 lease。
     * @param includeContinuingWin 一併算中途和牌時段。
     * @return 忙碌時為 true。
     */
    private fun isBusyFor(tableId: Uuid, matchId: Uuid?, excluding: PendingLease?, includeContinuingWin: Boolean): Boolean {
        val busy = readStable(tableId) { snapshot, times, location ->
            val counts = { key: BusySourceKey.Controller -> isRegisteredLocation(location, key) }
            (matchId != null && snapshot.leases.any { (leaseId, token) -> leaseId != excluding?.leaseId && token.matchId == matchId }) ||
                snapshot.isActive(TableBusyKind.WHOLE_TABLE, times, counts) ||
                (includeContinuingWin && snapshot.isActive(TableBusyKind.CONTINUING_WIN, times, counts))
        }
        return busy || !seeded
    }

    /**
     * 在登記位置沒有改變的情況下讀一次快照與遊戲時間，交給 [read] 判斷。讀取期間登記位置改變時重新讀取。
     *
     * @param tableId 牌桌。
     * @param read 以快照、遊戲時間與登記位置算出結果。
     * @return [read] 的結果。
     */
    private inline fun readStable(tableId: Uuid, read: (TableBusySnapshot, Map<String, Long>, TableLocationEntry?) -> Boolean): Boolean {
        while (true) {
            val before = tableLocations.get(tableId)
            afterLocationRead()
            val snapshot = snapshot(tableId)
            val times = gameTimes.get()
            if (tableLocations.get(tableId) == before) return read(snapshot, times, before)
        }
    }

    /**
     * 控制點是否位在牌桌登記的位置。
     *
     * @param entry 牌桌登記的位置。null 時沒有登記。
     * @param key 控制點。
     * @return 位置相符時為 true。
     */
    private fun isRegisteredLocation(entry: TableLocationEntry?, key: BusySourceKey.Controller): Boolean {
        val location = entry?.location ?: return false
        return location.dimensionId == key.dimensionId && BlockPos.asLong(location.x, location.y, location.z) == key.position
    }

    /**
     * [tableId] 是否仍在播放中途和牌演出。可從任何執行緒呼叫，只讀已發布的狀態。
     *
     * 只看中途和牌的時段，不看 [isBusy] 會看的實體動畫與整桌時段：中途和牌演出不擋其他人繼續打，只讓本局延後換局。
     *
     * @param tableId 要查詢的桌子。
     * @return 開檔登記還沒完成，或中途和牌時段仍生效時為 true。
     */
    fun isPresentingContinuingWin(tableId: Uuid): Boolean {
        val presenting = readStable(tableId) { snapshot, times, location ->
            snapshot.isActive(TableBusyKind.CONTINUING_WIN, times) { key -> isRegisteredLocation(location, key) }
        }
        return presenting || !seeded
    }

    private companion object {
        /** 每發布幾次遊戲時間移除一次過期的控制點，約一秒一次。 */
        const val RETIREMENT_INTERVAL = 20
    }
}

/** 世界來源在註冊表中的身分。 */
internal sealed interface BusySourceKey {
    /**
     * 控制點，以所在維度與位置識別。
     *
     * @property dimensionId 維度識別碼。
     * @property position 位置的壓縮值。
     */
    data class Controller(val dimensionId: String, val position: Long) : BusySourceKey

    /**
     * 實體，以實例本身識別。
     *
     * @property source 實體。
     */
    class Instance(val source: TableBusySource) : BusySourceKey {
        override fun equals(other: Any?): Boolean = other is Instance && other.source === source

        override fun hashCode(): Int = System.identityHashCode(source)
    }
}

/**
 * 一張未完成的 lease。
 *
 * @property matchId lease 所屬的場次。
 * @property operation 建立 lease 時提供的工作名稱。
 */
internal data class PendingToken(val matchId: Uuid, val operation: String)

/**
 * 一張牌桌已發布的忙碌狀態，不可變。
 *
 * @property sources 各個世界來源目前的時段。
 * @property leases 尚未完成的 lease。
 */
internal class TableBusySnapshot(
    val sources: Map<BusySourceKey, List<TableBusyContribution>>,
    val leases: Map<Long, PendingToken>,
) {
    /** 沒有來源也沒有 lease。 */
    val isEmpty: Boolean get() = sources.isEmpty() && leases.isEmpty()

    /**
     * 是否有生效中的 [kind] 時段。
     *
     * @param kind 種類。
     * @param gameTimes 各維度已發布的遊戲時間。
     * @param countsController 控制點來源是否計入。
     * @return 有時為 true。
     */
    fun isActive(kind: TableBusyKind, gameTimes: Map<String, Long>, countsController: (BusySourceKey.Controller) -> Boolean): Boolean = sources.any { (key, contributions) ->
        (key !is BusySourceKey.Controller || countsController(key)) && contributions.any { it.kind == kind && it.isActive(gameTimes) }
    }

    /**
     * 換上一個來源的時段；沒有時段時移除。內容不變時回傳自己。
     *
     * @param key 來源。
     * @param contributions 時段。
     * @return 新快照。
     */
    fun withSource(key: BusySourceKey, contributions: List<TableBusyContribution>): TableBusySnapshot {
        if (contributions.isEmpty()) {
            return withoutSource(key)
        }
        if (sources[key] == contributions) return this
        return TableBusySnapshot(sources + (key to contributions), leases)
    }

    /**
     * 移除一個來源。不存在時回傳自己。
     *
     * @param key 來源。
     * @return 新快照。
     */
    fun withoutSource(key: BusySourceKey): TableBusySnapshot = if (key !in sources) this else TableBusySnapshot(sources - key, leases)

    /**
     * 加上一張 lease。
     *
     * @param leaseId lease。
     * @param token 內容。
     * @return 新快照。
     */
    fun withLease(leaseId: Long, token: PendingToken): TableBusySnapshot = TableBusySnapshot(sources, leases + (leaseId to token))

    /**
     * 移除一張 lease。
     *
     * @param leaseId lease。
     * @return 新快照。
     */
    fun withoutLease(leaseId: Long): TableBusySnapshot = if (leaseId !in leases) this else TableBusySnapshot(sources, leases - leaseId)

    /**
     * 移除符合條件的 lease。
     *
     * @param predicate 要移除的 lease。
     * @return 新快照。
     */
    fun withoutLeases(predicate: (PendingToken) -> Boolean): TableBusySnapshot = TableBusySnapshot(sources, leases.filterValues { !predicate(it) })

    companion object {
        /** 沒有任何來源的快照。 */
        val EMPTY: TableBusySnapshot = TableBusySnapshot(emptyMap(), emptyMap())
    }
}
