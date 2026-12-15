package com.doublemoon1119.mahjongcraft.flow.client.observer

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTileSnapshot
import kotlin.uuid.Uuid

/**
 * 用戶端持有的各桌最新內容，依桌子 UUID 各自保存。
 *
 * - 一個用戶端同時可能看到好幾張桌子：自己所在的房間，以及只是在旁觀的其他桌子。各桌分開保存，不相干的桌子互不覆蓋。
 * - 內容依同步輪次接受：開始新的一輪時清掉所有桌子，之後只接受這一輪的內容，見 [beginEpoch]。
 * - 每張桌子有存取世代：用戶端失去這張桌子的內容時加一，桌子內容移除後仍保留，不會重用舊值。畫面開啟時記下，世代改變
 *   代表畫面與返回目標已失效。
 * - 不是執行緒安全的，只在用戶端的同一個執行緒上使用。
 */
class ClientObserverStateStore {
    /** 已收到內容的桌子：房間、對局或空桌。 */
    private val venues = mutableMapOf<Uuid, ClientVenueContent>()

    /** 各桌的存取世代。 */
    private val accessGenerations = mutableMapOf<Uuid, Long>()

    /** 目前接受的同步輪次。還沒開始任何一輪時為 null，此時不接受內容。 */
    var currentEpoch: Long? = null
        private set

    /**
     * 桌子目前的存取世代。
     *
     * @param venueId 桌子 UUID。
     * @return 存取世代。
     */
    fun accessGeneration(venueId: Uuid): Long = accessGenerations[venueId] ?: 0L

    /**
     * 桌子目前的內容。
     *
     * @param venueId 桌子 UUID。
     * @return 內容。沒收到或看不到時為 null。
     */
    fun content(venueId: Uuid): ClientVenueContent? = venues[venueId]

    /**
     * 桌子的等待室快照。
     *
     * @param venueId 桌子 UUID。
     * @return 快照。不是等待室時為 null。
     */
    fun room(venueId: Uuid): RoomSnapshot? = (venues[venueId] as? ClientVenueContent.Room)?.room

    /**
     * 桌子的對局內容。
     *
     * @param venueId 桌子 UUID。
     * @return 對局內容。沒有對局時為 null。
     */
    fun game(venueId: Uuid): ClientGameView? = (venues[venueId] as? ClientVenueContent.Game)?.view

    /**
     * 目前有對局內容的桌子，包含本人所坐與正在旁觀的桌子。
     *
     * @return 桌子 UUID。
     */
    fun gameVenueIds(): Set<Uuid> = venues.filterValues { it is ClientVenueContent.Game }.keys.toSet()

    /**
     * 依牌 UUID 查詢桌子目前對局快照中的牌。牌所屬的場次不是目前這一場時，視為不在快照中。
     *
     * @param venueId 桌子 UUID。
     * @param matchId 牌所屬的場次。未知時為 null。
     * @param tileId 牌 UUID。未知時為 null。
     * @return 快照中的牌。查不到時為 null。
     */
    fun findTile(venueId: Uuid, matchId: Uuid?, tileId: Uuid?): IdentifiedTileSnapshot? {
        val game = game(venueId) ?: return null
        if (matchId == null || tileId == null || game.matchId != matchId) return null
        return game.tilesById[tileId]
    }

    /**
     * 本地玩家目前真正身處（不是旁觀）的桌子：等待室看 [RoomSnapshot.isInRoom]，對局看玩家是否在座位名單裡。
     *
     * @param localPlayerId 本地玩家 UUID。
     * @return 桌子 UUID。不在任何桌子時為 null。
     */
    fun findVenueWhereSeated(localPlayerId: Uuid): Uuid? = venues.entries.firstOrNull { (_, content) ->
        when (content) {
            is ClientVenueContent.Room -> content.room.isInRoom
            is ClientVenueContent.Game -> content.view.game.players.any { it.id == localPlayerId }
            else -> false
        }
    }?.key

    /**
     * 開始一輪新的同步：清掉所有桌子的內容並讓它們失效。輪次不大於目前輪次時不做任何事。
     *
     * @param newEpoch 新的同步輪次。
     * @return 清掉內容的桌子。輪次被拒絕時為 null。
     */
    fun beginEpoch(newEpoch: Long): Set<Uuid>? {
        currentEpoch?.let { current -> if (newEpoch <= current) return null }
        currentEpoch = newEpoch
        val cleared = venues.keys.toSet()
        cleared.forEach(::loseAccess)
        venues.clear()
        return cleared
    }

    /**
     * 以一般更新整份取代一張桌子的內容。不是目前同步輪次的更新直接丟棄。
     *
     * - [ClientVenueContent.Hidden]：移除這張桌子的內容並讓它失效。
     * - 其他：取代內容。
     * - 沒有帶內容（`null`）：只確認同步輪次。
     *
     * @param venueId 桌子 UUID。
     * @param epoch 更新所屬的同步輪次。
     * @param content 新的內容。`null` 表示不變。
     * @return 已套用時為 true。
     * @throws IllegalArgumentException 房間或對局快照的 UUID 不是 [venueId]。
     */
    fun apply(venueId: Uuid, epoch: Long, content: ClientVenueContent?): Boolean {
        if (epoch != currentEpoch) return false
        when (content) {
            null -> Unit
            ClientVenueContent.Hidden -> remove(venueId)
            ClientVenueContent.Vacant -> venues[venueId] = content
            is ClientVenueContent.Room -> {
                require(content.room.id == venueId) { "Room snapshot ID does not match its venue ID." }
                venues[venueId] = content
            }
            is ClientVenueContent.Game -> {
                require(content.view.game.id == venueId) { "Game snapshot ID does not match its venue ID." }
                venues[venueId] = content
            }
        }
        return true
    }

    /**
     * 移除一張桌子的內容並讓它失效，例如收到場地移除時。不比對同步輪次。
     *
     * @param venueId 桌子 UUID。
     */
    fun remove(venueId: Uuid) {
        loseAccess(venueId)
        venues.remove(venueId)
    }

    /** 清除所有內容並讓它們失效。之後要等新的同步輪次才接受內容。 */
    fun clear() {
        venues.keys.forEach(::loseAccess)
        venues.clear()
        currentEpoch = null
    }

    /**
     * 讓桌子目前的畫面與返回目標失效。
     *
     * @param venueId 桌子 UUID。
     */
    private fun loseAccess(venueId: Uuid) {
        accessGenerations[venueId] = accessGeneration(venueId) + 1
    }
}
