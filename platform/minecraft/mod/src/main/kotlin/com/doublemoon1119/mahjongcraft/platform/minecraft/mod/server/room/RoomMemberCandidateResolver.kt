package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.excludedAppearancesFor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 依玩家目前所在房間，列出除房主外的所有候選成員，供 `kick`、`ai strategy` 等指令的目標引數共用。
 *
 * AI 玩家的序號依 [Room.playerIds] 的加入
 * 順序重新編號（每次呼叫都重新計算，不做跨呼叫的持久化）。
 *
 * @param authority 這個世界 session 的權威狀態、對局、房間與玩家佔用關係，全部屬於同一個 session。
 * @property serverHolder 用於將真人玩家 Uuid 解析成目前的 Minecraft 使用者名稱。
 * @property playerIdentities 被排除的真人可能已離線，以最後已知的使用者名稱列出。
 * @property persistence 被排除的 AI 的公開角色描述來源。
 * @property dispatchers 名稱查詢使用的伺服器主執行緒排程。
 */
class RoomMemberCandidateResolver(
    authority: ServerSessionAuthority,
    private val serverHolder: ServerHolder,
    private val playerIdentities: ServerPlayerIdentityStore,
    private val persistence: AuthoritativeStatePersistence,
    private val dispatchers: CoroutineDispatchers,
) {
    /** [authority] 的玩家佔用關係。 */
    private val membershipRepository = authority.memberships

    /** [authority] 的房間倉庫。 */
    private val roomRepository = authority.rooms

    /**
     * 取得 [playerId] 目前所在房間的規則設定。
     *
     * @param playerId 用來解析目前房間的玩家 UUID。
     * @return 房間的規則設定。玩家沒有房間或房間不存在時為 null。
     */
    suspend fun roomRuleConfig(playerId: Uuid): MahjongRuleConfig? = membershipRepository.getVenueId(playerId)?.let { roomRepository.getRoom(it) }?.gameConfig?.ruleConfig

    /**
     * 列出 [playerId] 目前所在房間內，除房主外的所有候選成員。
     *
     * @param playerId 用來解析目前房間的玩家 UUID。
     * @return 房間候選成員。玩家沒有房間或房間不存在時為空清單。
     */
    suspend fun listCandidates(playerId: Uuid): List<RoomMemberCandidate> {
        val tableId = membershipRepository.getVenueId(playerId) ?: return emptyList()
        val room = roomRepository.getRoom(tableId) ?: return emptyList()

        var aiSequence = 0
        return (room.playerIds - room.hostId).mapNotNull { memberId ->
            if (room.isAi(memberId)) {
                aiSequence += 1
                RoomMemberCandidate(
                    playerId = memberId,
                    token = "ai_$aiSequence",
                    aiSequence = aiSequence,
                    strategyKey = room.aiPlayerStrategyKeys[memberId],
                )
            } else {
                val name = serverHolder.findPlayer(memberId)?.gameProfile?.name ?: return@mapNotNull null
                RoomMemberCandidate(memberId, token = name)
            }
        }
    }

    /**
     * 列出 [playerId] 目前所在房間內，除房主外的所有 AI 候選成員。
     *
     * @param playerId 用來解析目前房間的玩家 UUID。
     * @return 房間內可作為 AI 策略變更目標的候選成員。
     */
    suspend fun listAiCandidates(playerId: Uuid): List<RoomMemberCandidate> = listCandidates(playerId)
        .filter { it.aiSequence != null }

    /**
     * 解析 [playerId] 目前所在房間內，與 [token] 完全相符的候選成員 Uuid。
     *
     * @param playerId 用來解析目前房間的玩家 UUID。
     * @param token 指令輸入的完整候選 token。
     * @return 相符的成員 UUID。找不到時為 null。
     */
    suspend fun resolve(playerId: Uuid, token: String): Uuid? = listCandidates(playerId)
        .firstOrNull { it.token == token }
        ?.playerId

    /**
     * 列出 [playerId] 以房主身分可以解除排除的參與者。
     *
     * @param playerId 用來解析目前房間的玩家 UUID。
     * @return 排除名單，或不能管理名單的原因。
     */
    suspend fun listExcluded(playerId: Uuid): ExcludedParticipants {
        val tableId = membershipRepository.getVenueId(playerId) ?: return ExcludedParticipants.NotInRoom
        val room = roomRepository.getRoom(tableId) ?: return ExcludedParticipants.GameStarted
        if (room.hostId != playerId) return ExcludedParticipants.NotHost
        return withContext(dispatchers.main) {
            ExcludedParticipants.Listed(
                candidates = excludedParticipantCandidates(
                    excluded = room.admission.excludedParticipants,
                    playerName = playerIdentities::resolveKnownName,
                    characters = persistence.characterSnapshot()?.excludedAppearancesFor(tableId, playerId).orEmpty(),
                    reservedTokens = setOf(ALLOW_ALL_TOKEN),
                ),
            )
        }
    }

    /** 排除名單的指令用字。 */
    companion object {
        /** `room allow` 中代表解除全部排除的文字，不能用來指定單一參與者。 */
        const val ALLOW_ALL_TOKEN: String = "all"
    }
}
