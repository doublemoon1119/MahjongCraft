package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GameEventPublisher
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.network.dto.command.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.GameUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.AiCharacterSnapshotDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.PlayerIdentitySender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * [GameEventPublisher] 的 Minecraft 實作。
 *
 * - 呼叫端（各 use case）在呼叫 `publish` 前已經把最新快照寫進 [gameSnapshotRepository]。
 *   這裡只讀出來組 DTO 送出，不重新呼叫任何 sync use case。
 * - 目標玩家不在線或沒有可見快照時不送出。後續同步可取得最新狀態，但不補發這次動作事件。
 * - 對局結束時，場次參與者與記錄決策在交付前依已發布的權威狀態記下一次，不受個別封包是否送出影響。
 *
 * @property gameSnapshotRepository 已登記的對局觀察者。只用來判斷收件人是否觀察這場對局，送出的桌況不取自這裡。
 * @property visibilityPolicy 依收件人裁切桌況的觀看政策，與主動同步使用同一個。
 * @property tableStateDelivery 統一檢查桌子來源並序列化桌況封包交付的邊界。
 * @property authoritativeStateStore 讀取仍存在的權威對局與歷史記錄資格。
 * @property serverHolder 目前伺服器與有效收件玩家。
 * @property playerIdentities 已授權快照參與者的普通名稱同步器。
 * @property historyWriter 最近結束場次的保存狀態授權索引。
 * @property json 封包序列化設定。
 * @property characterSnapshots 已授權桌子角色的公開同步。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 */
class GameEventPublisherImpl(
    private val gameSnapshotRepository: GameSnapshotRepository,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val tableStateDelivery: TableStateDelivery,
    private val authoritativeStateStore: AuthoritativeStateStore,
    private val serverHolder: ServerHolder,
    private val playerIdentities: PlayerIdentitySender,
    private val historyWriter: HistoryOutboxWriter,
    private val json: NetworkJson,
    private val characterSnapshots: AiCharacterSnapshotDelivery,
    private val networkRegistries: NetworkDtoRegistries,
) : GameEventPublisher {
    override suspend fun publish(gameId: Uuid, targetPlayerId: Uuid, actorId: Uuid, action: GameAction) {
        rememberEndedMatch(gameId, action)
        val ticket = tableStateDelivery.capture(gameId) ?: return
        publish(ticket, gameId, targetPlayerId, actorId, action)
    }

    /**
     * 對局結束時記下場次參與者與記錄決策，讓客戶端收到結束事件後即可查詢保存狀態。
     *
     * @param gameId 結束的對局。
     * @param action 本次發布的動作。不是對局結束時不做事。
     */
    private fun rememberEndedMatch(gameId: Uuid, action: GameAction) {
        if (action !is GameAction.MatchEnded) return
        val state = authoritativeStateStore.state.value
        val game = state.games[gameId] ?: return
        historyWriter.rememberEndedMatch(
            matchId = game.matchId,
            participantIds = game.tableState.players.mapTo(mutableSetOf()) { it.id },
            decision = state.historyRecordingState.decisionsByMatchId[game.matchId],
        )
    }

    /**
     * 依同一份權威狀態產生送給 [targetPlayerId] 的對局更新。
     *
     * 桌況與版本從 [state] 現算，和主動同步使用同一組版本；快照倉庫的內容可能落後於權威狀態。
     *
     * @param state 目前的權威狀態。
     * @param gameId 對局識別碼。
     * @param targetPlayerId 收件玩家。
     * @param actorId 本次動作的執行者。
     * @param action 已完成的權威動作。
     * @return 對局更新。對局不存在時為 null。
     */
    internal fun gameUpdatePayload(
        state: AuthoritativeStateSnapshot,
        gameId: Uuid,
        targetPlayerId: Uuid,
        actorId: Uuid,
        action: GameAction,
    ): GameUpdatePayloadDto? {
        val game = state.games[gameId] ?: return null
        return GameUpdatePayloadDto(
            gameId = gameId.toString(),
            actorId = actorId.toString(),
            action = action.toDto(networkRegistries),
            snapshot = visibilityPolicy.snapshotFor(game, targetPlayerId).toDto(networkRegistries),
            revision = state.gameRevisions.getValue(gameId),
            aiPlayerIds = game.aiPlayerIds.map(Uuid::toString),
            historyMatchId = game.takeIf { action is GameAction.MatchEnded }?.matchId?.toString(),
        )
    }

    /** 使用呼叫端捕捉的同一張桌子來源票據發布對局事件。 */
    private suspend fun publish(
        ticket: TableStateTicket,
        gameId: Uuid,
        targetPlayerId: Uuid,
        actorId: Uuid,
        action: GameAction,
    ) {
        tableStateDelivery.prepareAndSend(
            ticket = ticket,
            prepare = {
                val player = serverHolder.findPlayer(targetPlayerId) ?: return@prepareAndSend null
                gameSnapshotRepository.getSnapshot(gameId, targetPlayerId) ?: return@prepareAndSend null
                val state = authoritativeStateStore.state.value
                val game = state.games[gameId] ?: return@prepareAndSend null
                val payload = gameUpdatePayload(state, gameId, targetPlayerId, actorId, action) ?: return@prepareAndSend null
                playerIdentities.send(targetPlayerId, payload.snapshot.players.map { parseCanonicalUuid(it.id) }.filterNot { it in game.aiPlayerIds })
                PreparedGameUpdate(player = player, matchId = game.matchId, payload = payload)
            },
            send = { prepared ->
                characterSnapshots.sendAuthorized(prepared.player, gameId, prepared.matchId, prepared.payload.snapshot.players.map { parseCanonicalUuid(it.id) }.toSet())
                MahjongChannels.gameUpdate.sendTo(prepared.player, json, prepared.payload)
            },
        )
    }

    override suspend fun publishToAllObservers(gameId: Uuid, seatedPlayerIds: Collection<Uuid>, actorId: Uuid, action: GameAction) {
        rememberEndedMatch(gameId, action)
        val ticket = tableStateDelivery.capture(gameId) ?: return
        val targetPlayerIds = seatedPlayerIds.toMutableSet()
        targetPlayerIds += gameSnapshotRepository.getAllObservers(gameId)
        targetPlayerIds.forEach { targetPlayerId -> publish(ticket, gameId, targetPlayerId, actorId, action) }
    }

    /**
     * 已在主執行緒準備完成、可在最後檢查後立即送出的對局更新。
     *
     * @property player 已驗證仍在線的收件玩家。
     * @property matchId 準備快照時的權威場次。
     * @property payload 已序列化所需內容的對局更新 payload。
     */
    private data class PreparedGameUpdate(
        val player: ServerPlayer,
        val matchId: Uuid,
        val payload: GameUpdatePayloadDto,
    )
}
