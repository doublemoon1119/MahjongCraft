@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.network.dto.config.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.BeginEpochPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.toDto
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.network.dto.snapshot.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTimerStatusDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.MinecraftDecisionPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableRemovedPayloadDto
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * [ObserverViewSender] 的 Minecraft 實作。所有方法都只在伺服器主執行緒呼叫，送出前在同一段不中斷的工作中確認連線與來源。
 *
 * - 視圖：[MahjongChannels.observerView]。帶房間或對局內容時先送內容涉及的真人名稱與角色外觀，再送視圖；角色資料與 `source`
 *   不一致時整份不送。只帶自動操作設定時不送名稱與角色外觀。[ObserverBase.Hidden] 不需要來源，一律可送。看不到或空桌的視圖送出後，
 *   讓這張桌子的角色外觀下次重送。
 * - 決策：[MahjongChannels.observerDecision]。以投影前捕捉的桌子來源送出，並記下收件連線供桌子移除通知使用。
 * - 同步輪次：[MahjongChannels.beginEpoch]。客戶端清掉所有桌子，角色外觀因此全部下次重送。之後由 [HandOrderDelivery.beginEpoch]
 *   送出本人手牌排列。
 * - 物理移除：[MahjongChannels.tableRemoved]，只在原來源已移除時送出。
 *
 * @property serverHolder 目前伺服器。
 * @property tableStateDelivery 桌子來源的有效性與移除交付。
 * @property analysisDtoMapper 規則中立的手牌分析線路轉換器。
 * @property playerIdentities 視圖涉及的真人名稱。
 * @property characterSnapshots 視圖涉及的角色外觀。
 * @property json 封包序列化設定。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 * @property handOrders 同步輪次開始時送出本人手牌排列。
 */
class ObserverViewPacketSender(
    private val serverHolder: ServerHolder,
    private val tableStateDelivery: TableStateDelivery,
    private val analysisDtoMapper: ReadinessAnalysisDtoMapper,
    private val playerIdentities: PlayerIdentitySender,
    private val characterSnapshots: AiCharacterSnapshotDelivery,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
    private val handOrders: HandOrderDelivery,
) : ObserverViewSender {
    override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean {
        val player = currentPlayer(connection) ?: return false
        MahjongChannels.beginEpoch.sendTo(player, json, BeginEpochPayloadDto(epoch))
        characterSnapshots.forgetAll(player)
        handOrders.beginEpoch(connection as MinecraftObserverConnection, epoch)
        return true
    }

    override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, update: ObserverViewUpdate, source: Any?): Boolean {
        val player = currentPlayer(connection) ?: return false
        val view = update.view
        val base = view.base
        if (base != ObserverBase.Hidden && tableStateDelivery.capture(venueId) == null) return false
        val baseDto = if (update.includesBase) baseDto(player, venueId, base, source) ?: return false else null
        val automaticControl = if (update.includesAutomaticControl) {
            view.automaticControl?.let { ObserverAutomaticControlDto.Active(it.toDto()) } ?: ObserverAutomaticControlDto.None
        } else {
            null
        }
        MahjongChannels.observerView.sendTo(player, json, ObserverViewPayloadDto(venueId.toString(), epoch, baseDto, automaticControl))
        if (update.includesBase && (base == ObserverBase.Hidden || base == ObserverBase.Vacant)) characterSnapshots.forget(player, venueId)
        return true
    }

    override fun captureSource(venueId: Uuid): ObserverVenueSource? = tableStateDelivery.capture(venueId)

    override fun sendDecision(
        connection: ObserverConnection,
        venueId: Uuid,
        epoch: Long,
        decision: ObserverDecisionDelivery,
        source: ObserverVenueSource,
    ): Boolean {
        val player = currentPlayer(connection) ?: return false
        val dto = when (decision) {
            ObserverDecisionDelivery.None -> ObserverDecisionDto.None
            is ObserverDecisionDelivery.Active -> ObserverDecisionDto.Active(
                status = DecisionTimerStatusDto(
                    phase = decision.phase.toDto(),
                    baseRemaining = decision.remaining.baseRemaining,
                    reserveRemaining = decision.remaining.reserveRemaining,
                    prompt = decision.prompt?.let { (it as MinecraftDecisionPrompt).dto },
                ),
            )
        }
        val payload = ObserverDecisionPayloadDto(venueId.toString(), epoch, dto)
        return tableStateDelivery.sendRecorded(source as TableStateTicket, connection as MinecraftObserverConnection) {
            MahjongChannels.observerDecision.sendTo(player, json, payload)
        }
    }

    override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
        val ticket = tableStateDelivery.removalTicket(venueId, requestId) ?: return false
        return tableStateDelivery.sendRemoval(ticket) {
            val recorded = tableStateDelivery.takeRecordedRecipients(ticket)
            val unsent = (connections + recorded).toMutableSet()
            try {
                (connections + recorded).forEach { connection ->
                    currentPlayer(connection)?.let { player ->
                        MahjongChannels.tableRemoved.sendTo(player, json, TableRemovedPayloadDto(venueId.toString()))
                        characterSnapshots.forget(player, venueId)
                    }
                    unsent -= connection
                }
            } catch (failure: Exception) {
                // 重試時仍要送給只記在收件記錄裡的連線。
                tableStateDelivery.restoreRecordedRecipients(ticket, recorded.filterTo(mutableSetOf()) { it in unsent })
                throw failure
            }
        }
    }

    /**
     * 建立房間或對局內容。房間與對局先送內容涉及的真人名稱與角色外觀。
     *
     * @return 線路內容。角色資料與 [source] 不一致時為 null。
     */
    private fun baseDto(player: ServerPlayer, venueId: Uuid, base: ObserverBase, source: Any?): ObserverBaseDto? = when (base) {
        ObserverBase.Hidden -> ObserverBaseDto.Hidden
        ObserverBase.Vacant -> ObserverBaseDto.Vacant
        is ObserverBase.Room -> {
            val room = base.room
            playerIdentities.sendNow(
                player = player,
                playerIds = room.playerIds.filterNot { it in room.aiPlayerIds } + room.excludedPlayerIds.filterNot { it in room.excludedAiPlayerIds },
            )
            if (source == null || !characterSnapshots.sendAuthorized(player, venueId, source)) null else ObserverBaseDto.Room(room.toDto(networkRegistries))
        }
        is ObserverBase.Game -> {
            playerIdentities.sendNow(player = player, playerIds = base.game.players.map { it.id }.filterNot { it in base.aiPlayerIds })
            if (source == null || !characterSnapshots.sendAuthorized(player, venueId, source)) {
                null
            } else {
                ObserverBaseDto.Game(
                    matchId = base.matchId.toString(),
                    openingGeneration = base.openingGeneration,
                    revision = base.revision,
                    config = base.config.toDto(networkRegistries),
                    snapshot = base.game.toDto(networkRegistries),
                    aiPlayerIds = base.aiPlayerIds.map(Uuid::toString),
                    ruleDecision = base.ruleDecision?.toDto(),
                    handReadinessAnalysis = base.handReadinessAnalysis?.let { analysisDtoMapper.toDto(it.ruleModuleId, it.analysis) },
                )
            }
        }
    }

    /** 連線仍是玩家目前的連線時取得玩家。 */
    private fun currentPlayer(connection: ObserverConnection): ServerPlayer? {
        val server = serverHolder.current() ?: return null
        return (connection as MinecraftObserverConnection).currentPlayer(server)
    }
}
