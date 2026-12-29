package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverBase
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.BeginEpochPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverAutomaticControlDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverBaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.ObserverViewPayloadDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTimerStatusDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.ObserverDecisionPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.toDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.DecisionTimerScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.MinecraftDecisionPrompt
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.ReadinessAnalysisDtoMapper
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * [ObserverViewSender] 的 Minecraft 實作。所有方法都只在伺服器主執行緒呼叫，送出前在同一段不中斷的工作中確認連線與來源。
 *
 * - 視圖：[MahjongChannels.observerView]。帶房間或對局內容時先送內容涉及的真人名稱與角色外觀，再送視圖；角色資料與 `source`
 *   不一致時整份不送。角色外觀經 [TableStateDelivery.sendRecorded] 送出並記下收件連線，所以只有角色外觀送到、視圖沒送成時，
 *   桌子移除仍會通知這條連線。只帶自動操作設定時不送名稱與角色外觀。[ObserverBase.Hidden] 不需要來源，一律可送。看不到或空桌的
 *   視圖送出後，讓這張桌子的角色外觀下次重送。
 * - 決策：[MahjongChannels.observerDecision]。以投影前捕捉的桌子來源送出，並記下收件連線供桌子移除通知使用。倒數速率取送出當下的
 *   [WorldSimulationTicks.countdownPace]；速率改變時由 [DecisionTimerScheduler] 重送仍持有的倒數。
 * - 同步輪次：[MahjongChannels.beginEpoch]。客戶端清掉所有桌子，角色外觀因此全部下次重送。之後由 [HandOrderDelivery.beginEpoch]
 *   送出本人手牌排列。
 * - 物理移除：[MahjongChannels.observerView] 的 [ObserverBaseDto.Removed]，不帶同步輪次，只在移除已確定時送出。
 *
 * @property serverHolder 目前伺服器。
 * @property tableStateDelivery 桌子來源的有效性與移除交付。
 * @property analysisDtoMapper 規則中立的手牌分析線路轉換器。
 * @property playerIdentities 視圖涉及的真人名稱。
 * @property characterSnapshots 視圖涉及的角色外觀。
 * @property json 封包序列化設定。
 * @property networkRegistries 規則擴充資料的線路轉換註冊表。
 * @property handOrders 同步輪次開始時送出本人手牌排列。
 * @property simulationTicks 決策倒數目前的速率。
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
    private val simulationTicks: WorldSimulationTicks,
) : ObserverViewSender {
    /**
     * 每次要送出已確定的桌子移除之前，以桌子 ID 呼叫，供除錯工具在排入之前暫停這次移除；沒有時為 null。
     *
     * - 暫停期間這張桌子的失效交付尚未結束，同一張桌子的新內容照常等在移除之後。
     * - 回呼結束後才重新確認移除仍是同一筆、再送出；回呼拋出的例外讓這次交付失敗，之後照常重試。
     * - 同時只有一個回呼；設定的一方負責在結束時恢復原本的值。
     */
    @Volatile var beforeRemovalSent: (suspend (tableId: Uuid) -> Unit)? = null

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
        val ticket = tableStateDelivery.capture(venueId)
        if (base != ObserverBase.Hidden && ticket == null) return false
        val baseDto = if (update.includesBase) baseDto(player, connection as MinecraftObserverConnection, ticket, venueId, base, source) ?: return false else null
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
                    pace = simulationTicks.countdownPace(),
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
        beforeRemovalSent?.invoke(venueId)
        return tableStateDelivery.sendRemoval(ticket) {
            val recorded = tableStateDelivery.takeRecordedRecipients(ticket)
            val unsent = (connections + recorded).toMutableSet()
            try {
                (connections + recorded).forEach { connection ->
                    currentPlayer(connection)?.let { player ->
                        MahjongChannels.observerView.sendTo(player, json, ObserverViewPayloadDto(venueId.toString(), epoch = null, base = ObserverBaseDto.Removed, automaticControl = null))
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
    private fun baseDto(
        player: ServerPlayer,
        connection: MinecraftObserverConnection,
        ticket: TableStateTicket?,
        venueId: Uuid,
        base: ObserverBase,
        source: Any?,
    ): ObserverBaseDto? = when (base) {
        ObserverBase.Hidden -> ObserverBaseDto.Hidden
        ObserverBase.Vacant -> ObserverBaseDto.Vacant
        is ObserverBase.Room -> {
            val room = base.room
            playerIdentities.sendNow(
                player = player,
                playerIds = room.playerIds.filterNot { it in room.aiPlayerIds } + room.excludedPlayerIds.filterNot { it in room.excludedAiPlayerIds },
            )
            if (!sendCharacters(player, connection, ticket, venueId, source)) null else ObserverBaseDto.Room(room.toDto(networkRegistries))
        }
        is ObserverBase.Game -> {
            playerIdentities.sendNow(player = player, playerIds = base.game.players.map { it.id }.filterNot { it in base.aiPlayerIds })
            if (!sendCharacters(player, connection, ticket, venueId, source)) {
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
                    spectatorHandAnalysis = base.spectatorHandAnalysis?.let(analysisDtoMapper::toDto),
                )
            }
        }
    }

    /**
     * 以這次送出取得的桌子來源送出角色外觀，並記下收件連線。
     *
     * @return 角色外觀已送出、內容未變或沒有可送的資料時為 true。來源已失效或角色資料與 [source] 不一致時為 false。
     */
    private fun sendCharacters(
        player: ServerPlayer,
        connection: MinecraftObserverConnection,
        ticket: TableStateTicket?,
        venueId: Uuid,
        source: Any?,
    ): Boolean {
        if (ticket == null || source == null) return false
        var authorized = false
        val recorded = tableStateDelivery.sendRecorded(ticket, connection) { authorized = characterSnapshots.sendAuthorized(player, venueId, source) }
        return recorded && authorized
    }

    /** 連線仍是玩家目前的連線時取得玩家。 */
    private fun currentPlayer(connection: ObserverConnection): ServerPlayer? {
        val server = serverHolder.current() ?: return null
        return (connection as MinecraftObserverConnection).currentPlayer(server)
    }
}
