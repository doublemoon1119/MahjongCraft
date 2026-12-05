@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerAutomaticControlSnapshot
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.AutomaticControlSnapshotDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 使用 S2C 頻道送出只屬於連線玩家本人的本局自動操作權威快照。
 *
 * @property serverHolder 查找目前連線玩家。
 * @property stateStore 提供當前已發布對局與自動操作狀態。
 * @property memberships 確認收件玩家仍屬於此桌，不清除他正在另一桌使用的狀態。
 * @property tableStateDelivery 送出前確認桌子來源仍有效的共同交付序列，並記下收件連線供桌子移除通知使用。
 * @property connections 玩家目前的連線。
 * @property moduleRegistry 解析規則支援的自動操作項目。
 * @property json 序列化網路訊息的設定。
 */
class AutomaticControlSnapshotPacketSender(
    private val serverHolder: ServerHolder,
    private val stateStore: AuthoritativeStateStore,
    private val memberships: PlayerMembershipRepository,
    private val tableStateDelivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val moduleRegistry: MahjongModuleRegistry,
    private val json: NetworkJson,
) : AutomaticControlSnapshotSender {
    override suspend fun send(gameId: Uuid, playerId: Uuid) = send(gameId, playerId) { serverHolder.findPlayer(playerId) }

    override suspend fun sendTo(reply: PlayerReplyTarget, gameId: Uuid) = send(gameId, reply.playerId, reply::currentPlayer)

    override suspend fun clearFor(reply: PlayerReplyTarget) {
        reply.send { player ->
            // 送出當下以同一份權威快照確認這位玩家不在任何對局中才清除；等待期間開始或加入的對局不會被清掉。
            val inGame = stateStore.state.value.games.values.any { game -> game.tableState.players.any { it.id == reply.playerId } }
            if (!inGame) MahjongChannels.automaticControlSnapshot.sendTo(player, json, null)
        }
    }

    /**
     * 建立並送出玩家自己的快照。
     *
     * @param gameId 權威對局 UUID。
     * @param playerId 接收快照的玩家 UUID。
     * @param recipient 在主執行緒取得收件玩家；找不到時不送。
     */
    private suspend fun send(gameId: Uuid, playerId: Uuid, recipient: () -> ServerPlayer?) {
        val ticket = tableStateDelivery.capture(gameId) ?: return
        tableStateDelivery.prepareAndSend(
            ticket = ticket,
            prepare = {
                if (memberships.getVenueId(playerId) != gameId) return@prepareAndSend null
                val player = recipient() ?: return@prepareAndSend null
                val game = stateStore.state.value.games[gameId] ?: return@prepareAndSend null
                if (game.tableState.players.none { it.id == playerId }) return@prepareAndSend null
                val snapshot = if (game.isMatchOver) {
                    null
                } else {
                    val module = moduleRegistry.getModule(game.tableState.config)
                    PlayerAutomaticControlSnapshot(
                        gameId = game.id,
                        ruleModuleId = module.id,
                        revision = game.automaticControlRevision,
                        supportedControlIds = module.getSupportedAutomaticControlIds(),
                        enabledControlIds = game.enabledAutomaticControlIdsByPlayerId[playerId].orEmpty(),
                    ).toDto()
                }
                PreparedControl(player, snapshot)
            },
            send = { prepared ->
                val connection = connections.of(prepared.player) ?: return@prepareAndSend
                tableStateDelivery.sendRecorded(ticket, connection) {
                    MahjongChannels.automaticControlSnapshot.sendTo(prepared.player, json, prepared.snapshot)
                }
            },
        )
    }

    override fun clear(playerId: Uuid) {
        val server = serverHolder.current() ?: return
        val sessionId = serverHolder.sessionId()
        server.execute {
            if (serverHolder.current() !== server || serverHolder.sessionId() != sessionId) return@execute
            val player = serverHolder.findPlayer(playerId) ?: return@execute
            MahjongChannels.automaticControlSnapshot.sendTo(player, json, null)
        }
    }

    /**
     * 已完成本人與來源檢查的自動操作交付資料。
     *
     * @property player 仍在本次啟動連線中的收件玩家。
     * @property snapshot 本人目前的操作集合。終局時為 null。
     */
    private class PreparedControl(val player: ServerPlayer, val snapshot: AutomaticControlSnapshotDto?)
}
