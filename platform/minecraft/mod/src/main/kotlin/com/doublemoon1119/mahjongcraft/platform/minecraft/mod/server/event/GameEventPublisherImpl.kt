package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GameEventPublisher
import com.doublemoon1119.mahjongcraft.flow.network.dto.command.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.GameUpdatePayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * [GameEventPublisher] 的 Minecraft 實作。
 *
 * - 只送出對局結束，供客戶端顯示終局聊天訊息。客戶端的桌況由觀察者視圖同步送達，其他動作不送封包。
 * - 發布開始時讀一次場地上的對局與它的版本，只在它仍是呼叫端指定、已結束的那一場時繼續；所有收件人的封包與場次記錄
 *   都由這份資料產生。
 * - 取得桌子來源後再確認場地仍是同一場，因此送出用的來源屬於這場對局，不屬於之後在同一張桌子登記的新來源。
 * - 目標玩家不在線，或沒有這張桌子的對局快照時不送出。
 * - 場次參與者與記錄決策以結束的場次記下，不受個別封包是否送出影響。
 *
 * @property gameSnapshotRepository 已登記的對局觀察者。只用來判斷收件人是否有這張桌子的對局快照，送出的桌況不取自這裡。
 * @property visibilityPolicy 依收件人裁切桌況的觀看政策，與主動同步使用同一個。
 * @property tableStateDelivery 統一檢查桌子來源並序列化桌況封包交付的邊界。送出的收件連線會記錄下來，桌子移除時一併通知。
 * @property connections 玩家目前的連線。
 * @property authoritativeStateStore 讀取結束的對局與歷史記錄資格。
 * @property serverHolder 目前伺服器與有效收件玩家。
 * @property historyWriter 最近結束場次的保存狀態授權索引。
 * @property json 封包序列化設定。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 */
class GameEventPublisherImpl(
    private val gameSnapshotRepository: GameSnapshotRepository,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val tableStateDelivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val authoritativeStateStore: AuthoritativeStateStore,
    private val serverHolder: ServerHolder,
    private val historyWriter: HistoryOutboxWriter,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
) : GameEventPublisher {
    override suspend fun publish(gameId: Uuid, targetPlayerId: Uuid, actorId: Uuid, action: GameAction) = Unit

    override suspend fun publishToAllObservers(gameId: Uuid, seatedPlayerIds: Collection<Uuid>, actorId: Uuid, action: GameAction) = Unit

    override suspend fun publishMatchEnded(gameId: Uuid, matchId: Uuid, seatedPlayerIds: Collection<Uuid>, actorId: Uuid) {
        val state = authoritativeStateStore.state.value
        val ended = state.games[gameId]?.takeIf { it.matchId == matchId && it.isMatchOver } ?: return
        val revision = state.gameRevisions.getValue(gameId)
        historyWriter.rememberEndedMatch(
            matchId = ended.matchId,
            participantIds = ended.tableState.players.mapTo(mutableSetOf()) { it.id },
            decision = state.historyRecordingState.decisionsByMatchId[ended.matchId],
        )
        val ticket = tableStateDelivery.capture(gameId) ?: return
        if (authoritativeStateStore.state.value.games[gameId]?.matchId != matchId) return
        val targetPlayerIds = seatedPlayerIds.toSet() + gameSnapshotRepository.getAllObservers(gameId)
        targetPlayerIds.forEach { targetPlayerId -> publish(ticket, ended, revision, targetPlayerId, actorId) }
    }

    /**
     * 由結束的對局產生送給 [targetPlayerId] 的對局結束更新。
     *
     * @param ended 結束的對局。
     * @param revision [ended] 的權威對局版本。
     * @param targetPlayerId 收件玩家。
     * @param actorId 本次動作的執行者。
     * @return 對局結束更新。
     */
    private fun matchEndedPayload(
        ended: Game,
        revision: Long,
        targetPlayerId: Uuid,
        actorId: Uuid,
    ): GameUpdatePayloadDto = GameUpdatePayloadDto(
        gameId = ended.id.toString(),
        actorId = actorId.toString(),
        action = GameAction.MatchEnded.toDto(networkRegistries),
        snapshot = visibilityPolicy.snapshotFor(ended, targetPlayerId).toDto(networkRegistries),
        revision = revision,
        aiPlayerIds = ended.aiPlayerIds.map(Uuid::toString),
        historyMatchId = ended.matchId.toString(),
    )

    /**
     * 以發布開始時捕捉的桌子來源，把結束的對局送給一位玩家目前的連線。
     *
     * @param ticket 發布開始時捕捉的桌子來源。
     * @param ended 結束的對局。
     * @param revision [ended] 的權威對局版本。
     * @param targetPlayerId 收件玩家。
     * @param actorId 本次動作的執行者。
     */
    private suspend fun publish(
        ticket: TableStateTicket,
        ended: Game,
        revision: Long,
        targetPlayerId: Uuid,
        actorId: Uuid,
    ) {
        tableStateDelivery.prepareAndSend(
            ticket = ticket,
            prepare = {
                val player = serverHolder.findPlayer(targetPlayerId) ?: return@prepareAndSend null
                gameSnapshotRepository.getSnapshot(ended.id, targetPlayerId) ?: return@prepareAndSend null
                PreparedGameUpdate(player = player, payload = matchEndedPayload(ended, revision, targetPlayerId, actorId))
            },
            send = { prepared ->
                val connection = connections.of(prepared.player) ?: return@prepareAndSend
                tableStateDelivery.sendRecorded(ticket, connection) { MahjongChannels.gameUpdate.sendTo(prepared.player, json, prepared.payload) }
            },
        )
    }

    /**
     * 已在主執行緒準備完成、可在最後檢查後立即送出的對局更新。
     *
     * @property player 已驗證仍在線的收件玩家。
     * @property payload 已序列化所需內容的對局更新 payload。
     */
    private data class PreparedGameUpdate(
        val player: ServerPlayer,
        val payload: GameUpdatePayloadDto,
    )
}
