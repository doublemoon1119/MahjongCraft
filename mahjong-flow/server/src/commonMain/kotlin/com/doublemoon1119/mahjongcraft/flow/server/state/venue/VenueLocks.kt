package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * 每個場地各自一把的互斥鎖，讓一個場地的工作卡住時不影響其他場地。
 *
 * - 等待與持有一把鎖的呼叫都算使用者；最後一位使用者離開時移除這把鎖。
 * - 同一個場地任何時刻最多只有一把鎖：還有使用者時，新的呼叫一律取得同一把。
 * - 索引以原子方式更新，取得與歸還之間不持有任何共用鎖，也不等待其他場地。
 * - 持有一把場地鎖時不可再取得同一個實例的另一個場地的鎖；不同實例依呼叫端記載的鎖順序巢狀。
 */
@OptIn(ExperimentalAtomicApi::class)
internal class VenueLocks {
    /** 以場地索引、目前有使用者的鎖。 */
    private val entries = AtomicReference(emptyMap<Uuid, Entry>())

    /** 目前有使用者的場地數。 */
    val size: Int get() = entries.load().size

    /**
     * 目前等待或持有 [venueId] 這把鎖的呼叫數。
     *
     * @param venueId 場地。
     * @return 使用者數。沒有使用者時為 0。
     */
    fun usersOf(venueId: Uuid): Int = entries.load()[venueId]?.users ?: 0

    /**
     * 確認沒有持有場地寫入後，持有 [venueId] 的鎖執行 [block]，見 [requireNoHeldVenueWrite]。
     *
     * @param T [block] 的結果型別。
     * @param venueId 場地。
     * @param block 持有鎖時執行的動作。
     * @return [block] 的結果。
     */
    suspend fun <T> withLock(venueId: Uuid, block: suspend () -> T): T {
        requireNoHeldVenueWrite()
        val mutex = join(venueId)
        try {
            return mutex.withLock { block() }
        } finally {
            leave(venueId)
        }
    }

    /**
     * 成為 [venueId] 這把鎖的使用者。
     *
     * @param venueId 場地。
     * @return 這個場地目前的鎖。
     */
    private fun join(venueId: Uuid): Mutex {
        while (true) {
            val current = entries.load()
            val entry = current[venueId]?.let { it.copy(users = it.users + 1) } ?: Entry(Mutex(), users = 1)
            if (entries.compareAndSet(current, current + (venueId to entry))) return entry.mutex
        }
    }

    /**
     * 不再是 [venueId] 這把鎖的使用者；最後一位離開時移除這把鎖。
     *
     * @param venueId 場地。
     */
    private fun leave(venueId: Uuid) {
        while (true) {
            val current = entries.load()
            val entry = checkNotNull(current[venueId]) { "Venue lock left without joining" }
            val next = if (entry.users == 1) current - venueId else current + (venueId to entry.copy(users = entry.users - 1))
            if (entries.compareAndSet(current, next)) return
        }
    }

    /**
     * 一個場地的鎖與使用者數。
     *
     * @property mutex 鎖本身。
     * @property users 等待或持有這把鎖的呼叫數。
     */
    private data class Entry(val mutex: Mutex, val users: Int)
}
