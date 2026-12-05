@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.AutomaticControlResyncReplyDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.AutomaticControlResyncRequestDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.AutomaticControlSnapshotDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.game.service.automaticControlSnapshotFor
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionProjector
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ClientRequestIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 回覆客戶端的自動操作重新同步請求，只送回原請求的連線。
 *
 * - 有快照的回覆：玩家唯一的場地歸屬是請求的桌，送出當下以權威狀態確認他是那一場的在場真人、對局尚未結束、場次就是請求的場次。
 *   以請求時捕捉的桌子來源送出，並記下收件連線供桌子移除通知使用。
 * - 其餘情況回覆沒有快照：取不到桌子來源、來源在等待或送出前失效、玩家不在那一場、場次已換或對局已結束，以及請求的對局或場次
 *   識別碼不是 UUID。客戶端據此結束等待，不改動它保存的自動操作狀態。
 * - 請求識別碼本身無效（空白或過長）時不回覆，因為回覆要原樣帶回它。
 *
 * @property stateStore 提供已發布的權威對局。
 * @property memberships 確認玩家仍屬於請求的桌。
 * @property tableStateDelivery 以請求時的桌子來源送出，並記下收件連線。
 * @property connections 玩家目前的連線。
 * @property moduleRegistry 解析規則支援的自動操作項目。
 * @property json 序列化網路訊息的設定。
 */
class AutomaticControlResyncReplySender(
    private val stateStore: AuthoritativeStateStore,
    private val memberships: PlayerMembershipRepository,
    private val tableStateDelivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val moduleRegistry: MahjongModuleRegistry,
    private val json: NetworkJson,
) {
    /**
     * 回覆一次重新同步請求。
     *
     * @param reply 原請求的回覆對象。
     * @param request 客戶端的請求。
     */
    suspend fun reply(reply: PlayerReplyTarget, request: AutomaticControlResyncRequestDto) {
        if (!ClientRequestIds.isValid(request.requestId)) return
        val gameId = parseCanonicalUuidOrNull(request.gameId)
        val matchId = parseCanonicalUuidOrNull(request.matchId)
        val ticket = gameId?.let(tableStateDelivery::capture)
        if (gameId != null && matchId != null && ticket != null) {
            var replied = false
            tableStateDelivery.prepareAndSend(
                ticket = ticket,
                prepare = { reply.currentPlayer()?.takeIf { memberships.getVenueId(reply.playerId) == gameId } },
                send = { player ->
                    val snapshot = currentSnapshot(gameId, matchId, reply.playerId)
                    val connection = connections.of(player)
                    replied = if (snapshot == null || connection == null) {
                        sendReply(player, request, snapshot = null)
                        true
                    } else {
                        tableStateDelivery.sendRecorded(ticket, connection) { sendReply(player, request, snapshot) }
                    }
                },
            )
            if (replied) return
        }
        reply.send { player -> sendReply(player, request, snapshot = null) }
    }

    /**
     * 以目前的權威狀態建立玩家在請求那一場的快照。在伺服器主執行緒呼叫。
     *
     * @return 玩家是那一場的在場真人、對局尚未結束時的快照；否則為 null。
     */
    private fun currentSnapshot(gameId: Uuid, matchId: Uuid, playerId: Uuid): AutomaticControlSnapshotDto? {
        val game: Game = stateStore.state.value.games[gameId] ?: return null
        if (game.matchId != matchId || game.isMatchOver || !ObserverDecisionProjector.isSeated(game, playerId)) return null
        return game.automaticControlSnapshotFor(playerId, moduleRegistry).toDto()
    }

    /** 送出回覆。 */
    private fun sendReply(player: ServerPlayer, request: AutomaticControlResyncRequestDto, snapshot: AutomaticControlSnapshotDto?) {
        MahjongChannels.automaticControlResyncReply.sendTo(player, json, AutomaticControlResyncReplyDto(request.requestId, snapshot))
    }
}
