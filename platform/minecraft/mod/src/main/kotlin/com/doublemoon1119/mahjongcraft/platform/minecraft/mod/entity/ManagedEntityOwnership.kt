package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid

/**
 * 由對局或等待室管理的 entity 判斷自己的擁有者是否仍是場地目前的擁有者。
 *
 * - 對局產生的 entity 屬於一個場次：場地目前的對局就是那一場時保留；場地沒有對局或換成別場時移除。
 *   同一場內換局、換開局的替換由各自的呈現機制處理，不在這裡判斷。
 * - 屬於一位玩家某個決策的 entity（例如選牌確認面板）還要那位玩家目前的決策仍是同一個，否則移除。
 * - 等待室資訊屬於房間：場地目前有房間時保留。
 * - 讀取 [AuthoritativeStateStore.state] 已發布的快照，不在主執行緒等待權威狀態的鎖，也不會落後於發布。
 * - 麻將資料無法讀取、沒有開啟中的存檔，或執行環境不在接收一般入口的階段時，結果是 [ManagedOwnership.UNKNOWN]，一律保留。
 * - 對局的 entity 所屬場地讀檔後還沒判斷能否接手存檔中的桌面時，結果也是
 *   [ManagedOwnership.UNKNOWN]：保留而不推進，判斷前不播放聲音、不開始移動，接手後從存檔時的進度接續。
 * - 每個 tick 都會判斷，所以只讀 [attach] 設定的存檔狀態來源，不查依賴注入容器。
 */
object ManagedEntityOwnership {
    /** 程序共用的存檔狀態來源，安裝生命週期時設定。未設定時判斷結果是 [ManagedOwnership.UNKNOWN]。 */
    @Volatile
    private var worlds: ((MinecraftServer) -> ManagedEntityWorld?)? = null

    /** 解析玩家目前操作情境。只讀桌況、不保存狀態。 */
    private val actionContexts = PlayerActionContextResolver()

    /**
     * 設定判斷時讀取的執行環境來源。整個遊戲程序只有一個來源，重複設定時以最後一次為準。
     *
     * @param lookup 找出伺服器目前開啟、可處理業務的存檔狀態。沒有時回傳 null。
     */
    internal fun attach(lookup: (MinecraftServer) -> ManagedEntityWorld?) {
        worlds = lookup
    }

    /**
     * 判斷屬於 [matchId] 這一場的 entity 是否仍屬於場地目前的場次。
     *
     * @param level entity 所在的伺服器世界。
     * @param tableId entity 所屬的場地。未指派時為 null。
     * @param matchId entity 所屬的場次。未指派時為 null。
     * @return 判斷結果。
     */
    fun ofMatch(level: ServerLevel, tableId: Uuid?, matchId: Uuid?): ManagedOwnership {
        val world = world(level) ?: return ManagedOwnership.UNKNOWN
        if (tableId != null && world.awaitsAdoption(tableId)) return ManagedOwnership.UNKNOWN
        return ofMatch(tableId, matchId, world.publishedState)
    }

    /**
     * 判斷屬於一位玩家某個決策的 entity 是否仍屬於場地目前的場次，且那位玩家目前的決策仍是它。
     *
     * @param level entity 所在的伺服器世界。
     * @param tableId entity 所屬的場地。未指派時為 null。
     * @param matchId entity 所屬的場次。未指派時為 null。
     * @param playerId 做決策的玩家。未指派時為 null。
     * @param decision entity 所屬的決策。未指派時為 null。
     * @return 判斷結果。
     */
    fun ofPlayerDecision(level: ServerLevel, tableId: Uuid?, matchId: Uuid?, playerId: Uuid?, decision: PlayerDecisionIdentity?): ManagedOwnership {
        val world = world(level) ?: return ManagedOwnership.UNKNOWN
        if (tableId != null && world.awaitsAdoption(tableId)) return ManagedOwnership.UNKNOWN
        return ofPlayerDecision(tableId, matchId, playerId, decision, world.publishedState)
    }

    /**
     * 判斷屬於 [tableId] 等待室的 entity 是否仍有房間。
     *
     * @param level entity 所在的伺服器世界。
     * @param tableId entity 所屬的場地。未指派時為 null。
     * @return 判斷結果。
     */
    fun ofRoom(level: ServerLevel, tableId: Uuid?): ManagedOwnership = ofRoom(tableId, snapshot(level))

    /**
     * 從同一張桌子找到的 entity 中取出屬於 [matchId] 的那些，並同步移除擁有者已不是場地目前場次的別場 entity。
     *
     * - [matchId] 為 null 時不分場次，原樣回傳。
     * - 別場 entity 平常由自己的 tick 判斷移除，所在區塊沒有 tick 時仍查得到；在請求場次的呈現、更新或清除時
     *   一併移除，新的一場不會與舊場的 entity 同時留在桌上。
     * - 擁有者仍是目前場次或無法判斷的別場 entity 不動。
     *
     * @param level entity 所在的伺服器世界。
     * @param entities 已確認屬於 [tableId] 的 entity。
     * @param tableId 場地。
     * @param matchId 請求的場次。null 表示不分場次（只用在整張桌子的清除）。
     * @param matchOf 讀取 entity 所屬場次。
     * @return 屬於 [matchId] 的 entity；[matchId] 為 null 時是全部。
     */
    internal fun <T : Entity> scopeToMatch(
        level: ServerLevel,
        entities: List<T>,
        tableId: Uuid,
        matchId: Uuid?,
        matchOf: (T) -> Uuid?,
    ): List<T> {
        if (matchId == null) return entities
        val scoped = classify(level, entities, tableId, matchId, matchOf)
        scoped.retired.forEach(Entity::discard)
        return scoped.requested
    }

    /**
     * 把同一張桌子的 entity 分成屬於 [matchId] 的與擁有者已不是場地目前場次的別場 entity，不移除任何 entity。
     * 給要等新的 entity 生成成功後才移除舊 entity 的呼叫端使用。
     *
     * @param level entity 所在的伺服器世界。
     * @param entities 已確認屬於 [tableId] 的 entity。
     * @param tableId 場地。
     * @param matchId 請求的場次。
     * @param matchOf 讀取 entity 所屬場次。
     * @return 分類結果。
     */
    internal fun <T : Entity> classify(
        level: ServerLevel,
        entities: List<T>,
        tableId: Uuid,
        matchId: Uuid,
        matchOf: (T) -> Uuid?,
    ): MatchScopedEntities<T> = scopeToMatch(entities, tableId, matchId, matchOf) { snapshot(level) }

    /**
     * 把同一張桌子的 entity 分成屬於 [matchId] 的與擁有者已不是場地目前場次的別場 entity。
     *
     * @param entities 已確認屬於 [tableId] 的 entity。
     * @param tableId 場地。
     * @param matchId 請求的場次。
     * @param matchOf 讀取 entity 所屬場次。
     * @param snapshot 讀取已發布的權威狀態；只有出現別場 entity 時才讀，無法讀取時為 null。
     * @return 分類結果。擁有者仍是目前場次或無法判斷的別場 entity 兩邊都不在。
     */
    internal fun <T> scopeToMatch(
        entities: List<T>,
        tableId: Uuid,
        matchId: Uuid,
        matchOf: (T) -> Uuid?,
        snapshot: () -> AuthoritativeStateSnapshot?,
    ): MatchScopedEntities<T> {
        val (requested, others) = entities.partition { matchOf(it) == matchId }
        if (others.isEmpty()) return MatchScopedEntities(requested = requested, retired = emptyList())
        val published = snapshot()
        return MatchScopedEntities(requested = requested, retired = others.filter { ofMatch(tableId, matchOf(it), published) == ManagedOwnership.GONE })
    }

    /**
     * 依一份已發布的權威狀態判斷場次擁有者。
     *
     * @param tableId entity 所屬的場地。
     * @param matchId entity 所屬的場次。
     * @param snapshot 已發布的權威狀態；無法讀取時為 null。
     * @return 判斷結果。
     */
    internal fun ofMatch(tableId: Uuid?, matchId: Uuid?, snapshot: AuthoritativeStateSnapshot?): ManagedOwnership = when {
        snapshot == null -> ManagedOwnership.UNKNOWN
        tableId == null || matchId == null -> ManagedOwnership.GONE
        snapshot.games[tableId]?.matchId == matchId -> ManagedOwnership.CURRENT
        else -> ManagedOwnership.GONE
    }

    /**
     * 依一份已發布的權威狀態判斷屬於一位玩家某個決策的 entity 的擁有者。
     *
     * @param tableId entity 所屬的場地。
     * @param matchId entity 所屬的場次。
     * @param playerId 做決策的玩家。
     * @param decision entity 所屬的決策。
     * @param snapshot 已發布的權威狀態；無法讀取時為 null。
     * @return 場次不是目前場次，或玩家目前的決策已不是 [decision] 時為 [ManagedOwnership.GONE]。
     */
    internal fun ofPlayerDecision(
        tableId: Uuid?,
        matchId: Uuid?,
        playerId: Uuid?,
        decision: PlayerDecisionIdentity?,
        snapshot: AuthoritativeStateSnapshot?,
    ): ManagedOwnership {
        val match = ofMatch(tableId, matchId, snapshot)
        if (match != ManagedOwnership.CURRENT) return match
        val game = snapshot?.games?.get(tableId) ?: return ManagedOwnership.GONE
        val current = playerId?.let { game.playerDecisionIdentity(it, actionContexts) }
        return if (decision != null && current == decision) ManagedOwnership.CURRENT else ManagedOwnership.GONE
    }

    /**
     * 依一份已發布的權威狀態判斷等待室擁有者。
     *
     * @param tableId entity 所屬的場地。
     * @param snapshot 已發布的權威狀態；無法讀取時為 null。
     * @return 判斷結果。
     */
    internal fun ofRoom(tableId: Uuid?, snapshot: AuthoritativeStateSnapshot?): ManagedOwnership = when {
        snapshot == null -> ManagedOwnership.UNKNOWN
        tableId != null && tableId in snapshot.rooms -> ManagedOwnership.CURRENT
        else -> ManagedOwnership.GONE
    }

    /**
     * 取得 entity 所屬存檔目前已發布的權威狀態。
     *
     * @param level entity 所在的伺服器世界。
     * @return 已發布的權威狀態；執行環境不在接收一般入口的階段或資料無法讀取時為 null。
     */
    private fun snapshot(level: ServerLevel): AuthoritativeStateSnapshot? = world(level)?.publishedState

    /**
     * [level] 所在伺服器接收一般入口的存檔狀態。
     *
     * @param level 伺服器世界。
     * @return 存檔狀態。沒有開啟中的存檔或不在接收一般入口的階段時為 null。
     */
    private fun world(level: ServerLevel): ManagedEntityWorld? = worlds?.invoke(level.server)
}

/**
 * [ManagedEntityOwnership.scopeToMatch] 的分類結果。
 *
 * @property requested 屬於請求場次的 entity。
 * @property retired 擁有者已不是場地目前場次、要移除的別場 entity。
 */
internal data class MatchScopedEntities<T>(val requested: List<T>, val retired: List<T>)
