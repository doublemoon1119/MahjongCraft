package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.uuid.Uuid

/**
 * 已載入實體與待重新判斷的工作。只在伺服器主執行緒使用。
 *
 * - 登記與移除以實例為準：同一個 UUID 的新實例已登記時，移除舊實例不影響新的。已移出世界的實例不登記
 *   （加入通知可能在它已經移出之後才到）。
 * - 待判斷分三種：單一實體、整個場地、全部。[run] 一次處理並清空；場地以判斷當下實體的所屬場地比對。
 * - [runVenue] 立即判斷一個場地的實體，不處理也不清除其他待判斷的工作。
 * - 判斷可能讓實體移出世界並同步移除登記，所以走訪的是複本。
 * - 每個實體各自判斷：一個實體判斷失敗交給 [onFailure]，其餘照常判斷。
 *
 * @param T 實體型別。
 * @property venueOf 讀取實體目前的所屬場地。
 * @property isRemoved 實體是否已移出世界。
 * @property recheck 重新判斷一個實體。
 * @property onFailure 收到判斷失敗的實體與原因。
 */
internal class LoadedEntityRechecks<T : Any>(
    private val venueOf: (T) -> Uuid?,
    private val isRemoved: (T) -> Boolean,
    private val recheck: (T) -> Unit,
    private val onFailure: (T, Exception) -> Unit,
) {
    /** 登記中的實體。 */
    private val loaded: MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())

    /** 待判斷的實體。 */
    private val pendingEntities: MutableSet<T> = Collections.newSetFromMap(IdentityHashMap())

    /** 待判斷的場地。 */
    private val pendingVenues = mutableSetOf<Uuid>()

    /** 是否待全部判斷。 */
    private var pendingAll = false

    /** 登記中的實體數。 */
    val size: Int get() = loaded.size

    /**
     * 登記一個實體。
     *
     * @param entity 加入世界的實體。
     */
    fun register(entity: T) {
        if (!isRemoved(entity)) loaded += entity
    }

    /**
     * 移除一個實體的登記。
     *
     * @param entity 移出世界的實體。
     */
    fun unregister(entity: T) {
        loaded -= entity
        pendingEntities -= entity
    }

    /**
     * 排定重新判斷一個登記中的實體。沒有登記的不排。
     *
     * @param entity 要判斷的實體。
     */
    fun markEntity(entity: T) {
        if (entity in loaded) pendingEntities += entity
    }

    /**
     * 排定重新判斷屬於這些場地的實體。
     *
     * @param venues 場地。
     */
    fun markVenues(venues: Collection<Uuid>) {
        pendingVenues += venues
    }

    /** 排定重新判斷全部登記中的實體。 */
    fun markAll() {
        pendingAll = true
    }

    /** 重新判斷所有待判斷的實體，並清空待判斷的工作。 */
    fun run() {
        if (!pendingAll && pendingVenues.isEmpty() && pendingEntities.isEmpty()) return
        val targets: List<T> = when {
            pendingAll -> loaded.toList()
            pendingVenues.isEmpty() -> pendingEntities.toList()
            else -> loaded.filter { it in pendingEntities || venueOf(it) in pendingVenues }
        }
        pendingAll = false
        pendingVenues.clear()
        pendingEntities.clear()
        recheckAll(targets)
    }

    /**
     * 立即重新判斷目前屬於 [venueId] 的登記中實體。其他待判斷的工作留著，等 [run]。
     *
     * @param venueId 場地。
     */
    fun runVenue(venueId: Uuid) {
        recheckAll(loaded.filter { venueOf(it) == venueId })
    }

    /**
     * 逐一判斷還在世界裡的實體，一個失敗不影響其他。
     *
     * @param targets 要判斷的實體。
     */
    private fun recheckAll(targets: List<T>) {
        targets.forEach { entity ->
            if (isRemoved(entity)) return@forEach
            try {
                recheck(entity)
            } catch (cause: Exception) {
                onFailure(entity, cause)
            }
        }
    }
}

/**
 * 已發布權威狀態中各場地的擁有者：目前的場次與是否有房間。比對兩份狀態找出擁有者改變的場地。
 */
internal class PublishedVenueOwners {
    /** 上次比對的狀態。 */
    private var last: AuthoritativeStateSnapshot? = null

    /**
     * 記下 [snapshot]，不回報改變。
     *
     * @param snapshot 目前已發布的權威狀態。
     */
    fun reset(snapshot: AuthoritativeStateSnapshot) {
        last = snapshot
    }

    /**
     * 與上次比對的狀態相比，目前場次或房間有無改變的場地，並記下 [snapshot]。
     *
     * @param snapshot 目前已發布的權威狀態。
     * @return 擁有者改變的場地。同一份狀態或還沒記下任何狀態時是空的。
     */
    fun changedSince(snapshot: AuthoritativeStateSnapshot): Set<Uuid> {
        val previous = last
        last = snapshot
        if (previous == null || previous === snapshot) return emptySet()
        val venues = previous.games.keys + snapshot.games.keys + previous.rooms.keys + snapshot.rooms.keys
        return venues.filterTo(mutableSetOf()) { venue ->
            previous.games[venue]?.matchId != snapshot.games[venue]?.matchId || (venue in previous.rooms) != (venue in snapshot.rooms)
        }
    }
}
