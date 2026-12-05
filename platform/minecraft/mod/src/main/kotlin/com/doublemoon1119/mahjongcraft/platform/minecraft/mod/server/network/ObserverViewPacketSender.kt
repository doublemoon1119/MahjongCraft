@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.network.dto.config.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.BeginEpochPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableRemovedPayloadDto
import kotlinx.coroutines.launch
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * [ObserverViewSender] 的 Minecraft 實作。所有方法都只在伺服器主執行緒呼叫，送出前在同一段不中斷的工作中確認連線與來源。
 *
 * - 視圖：[MahjongChannels.observerView]。房間與對局先送內容涉及的真人名稱與角色外觀，再送視圖；角色資料與 `source` 不一致時
 *   整份不送。[ObserverBase.Hidden] 不需要來源，一律可送。看不到或空桌的視圖送出後，讓這張桌子的角色外觀下次重送。
 * - 同步輪次：[MahjongChannels.beginEpoch]。客戶端清掉所有桌子，角色外觀因此全部下次重送。
 * - 物理移除：[MahjongChannels.tableRemoved]，只在原來源已移除時送出。
 *
 * 對局視圖送達後，在同步之外依原連線補送自動操作狀態。
 *
 * @property serverHolder 目前伺服器。
 * @property tableStateDelivery 桌子來源的有效性與移除交付。
 * @property analysisDtoMapper 規則中立的手牌分析線路轉換器。
 * @property playerIdentities 視圖涉及的真人名稱。
 * @property characterSnapshots 視圖涉及的角色外觀。
 * @property automaticControlSnapshotSender 自動操作狀態。
 * @property replyGate 自動操作狀態只送回原連線。
 * @property scope 自動操作狀態的送出工作。
 * @property json 封包序列化設定。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 */
class ObserverViewPacketSender(
    private val serverHolder: ServerHolder,
    private val tableStateDelivery: TableStateDelivery,
    private val analysisDtoMapper: ReadinessAnalysisDtoMapper,
    private val playerIdentities: PlayerIdentitySender,
    private val characterSnapshots: AiCharacterSnapshotDelivery,
    private val automaticControlSnapshotSender: AutomaticControlSnapshotSender,
    private val replyGate: WorldReplyGate,
    private val scope: AppCoroutineScope,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
) : ObserverViewSender {
    override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean {
        val player = currentPlayer(connection) ?: return false
        MahjongChannels.beginEpoch.sendTo(player, json, BeginEpochPayloadDto(epoch))
        characterSnapshots.forgetAll(player)
        return true
    }

    override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, view: ObserverView, source: Any?): Boolean {
        val player = currentPlayer(connection) ?: return false
        val base = view.base
        if (base != ObserverBase.Hidden && tableStateDelivery.capture(venueId) == null) return false
        val dto = when (base) {
            ObserverBase.Hidden -> ObserverBaseDto.Hidden
            ObserverBase.Vacant -> ObserverBaseDto.Vacant
            is ObserverBase.Room -> {
                val room = base.room
                playerIdentities.sendNow(
                    player = player,
                    playerIds = room.playerIds.filterNot { it in room.aiPlayerIds } + room.excludedPlayerIds.filterNot { it in room.excludedAiPlayerIds },
                )
                if (source == null || !characterSnapshots.sendAuthorized(player, venueId, source)) return false
                ObserverBaseDto.Room(room.toDto(networkRegistries))
            }
            is ObserverBase.Game -> {
                playerIdentities.sendNow(player = player, playerIds = base.game.players.map { it.id }.filterNot { it in base.aiPlayerIds })
                if (source == null || !characterSnapshots.sendAuthorized(player, venueId, source)) return false
                ObserverBaseDto.Game(
                    matchId = base.matchId.toString(),
                    revision = base.revision,
                    config = base.config.toDto(networkRegistries),
                    snapshot = base.game.toDto(networkRegistries),
                    aiPlayerIds = base.aiPlayerIds.map(Uuid::toString),
                    ruleDecision = base.ruleDecision?.toDto(),
                    handReadinessAnalysis = base.handReadinessAnalysis?.let { analysisDtoMapper.toDto(it.ruleModuleId, it.analysis) },
                )
            }
        }
        MahjongChannels.observerView.sendTo(player, json, ObserverViewPayloadDto(venueId.toString(), epoch, dto))
        if (base == ObserverBase.Hidden || base == ObserverBase.Vacant) characterSnapshots.forget(player, venueId)
        if (base is ObserverBase.Game) {
            val reply = replyGate.replyTo(player)
            scope.launch { automaticControlSnapshotSender.sendTo(reply, venueId) }
        }
        return true
    }

    override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
        val ticket = tableStateDelivery.removalTicket(venueId, requestId) ?: return false
        return tableStateDelivery.sendRemoval(ticket) {
            (connections + tableStateDelivery.takeRecordedRecipients(ticket)).forEach { connection ->
                val player = currentPlayer(connection) ?: return@forEach
                MahjongChannels.tableRemoved.sendTo(player, json, TableRemovedPayloadDto(venueId.toString()))
                characterSnapshots.forget(player, venueId)
            }
        }
    }

    /** 連線仍是玩家目前的連線時取得玩家。 */
    private fun currentPlayer(connection: ObserverConnection): ServerPlayer? {
        val server = serverHolder.current() ?: return null
        return (connection as MinecraftObserverConnection).currentPlayer(server)
    }
}
