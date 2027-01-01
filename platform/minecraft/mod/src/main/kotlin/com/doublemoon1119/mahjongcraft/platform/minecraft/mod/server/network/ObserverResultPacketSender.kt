package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResultKind
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ModPackets
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.PacketTransport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPlayerDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPlayerDto
import net.minecraft.network.FriendlyByteBuf
import kotlin.uuid.Uuid

/**
 * [ObserverResultSender] 的 Minecraft 實作。所有方法都只在伺服器主執行緒呼叫。
 *
 * - 局結算排出兩個封包：先 [MahjongChannels.roundResultIdentity]，緊接著 [MahjongChannels.roundResult] 的正文。
 * - 終局結果排出 [MahjongChannels.matchResult]。
 * - 連線還沒收過這一場的名稱描述時，在結果之前先排出 [MahjongChannels.resultNames]，計入封包數。
 * - 名稱描述與局結算身分是前段，最後一個封包是正文。
 *
 * 一筆結果的封包在送出任何一個之前，先全部編碼並以 [PacketTransport.prepare] 建立，再在同一次 [TableStateDelivery.sendRecorded]
 * 內依序 [PacketTransport.dispatch] 到原連線：以排定局結算時或終局事實登記時捕捉的來源確認，收件連線記入移除通知。
 *
 * 各種情況的回傳：
 * - 場地來源已換成別的、或正文超過線路上限：這一筆永遠送不出，回傳 [ObserverResultSendOutcome.Skipped]。
 * - 預算不夠排出這一筆的全部封包：一個都不送，回傳 [ObserverResultSendOutcome.BudgetShort]，封包數足夠時重試。
 * - 玩家暫時不在伺服器上、編碼或建立封包時發生可以隔離的失敗、或排入時來源暫時無效（例如正在移除）：回傳
 *   [ObserverResultSendOutcome.Deferred]，之後重試。
 * - 任一頻道對方不能收：一個都不送，回傳 [ObserverResultSendOutcome.Sent]，封包數為 0，與對方沒有安裝本 mod 相同。
 * - 前段送出時發生可以隔離的失敗：不送正文，回傳 [ObserverResultSendOutcome.Deferred]，之後重試；重送前段只會覆寫客戶端以鍵保存的資料。
 * - 正文送出時發生可以隔離的失敗：無法判斷是否已排入，記錄錯誤後回傳 [ObserverResultSendOutcome.Sent]，不重送，避免聊天出現兩次。
 * - 名稱描述超過上限：不送描述，結果照送，客戶端改用目前的名稱解析；這一場還在連線的名稱記號中時，之後的結果不再嘗試編碼它。
 * - 沒有這一場的名稱描述：結果照送，客戶端改用目前的名稱解析。
 *
 * 回傳的封包數是呼叫過 [PacketTransport.dispatch] 的次數，包括丟錯的那一次。來源、玩家與最少封包數都確認過之後才編碼正文。
 * 名稱記號維護與所有記錄丟出可以隔離的失敗時忽略，不改變回傳的結果。不能隔離的失敗一律原樣往外丟。
 *
 * @property serverHolder 目前伺服器。
 * @property tableStateDelivery 桌子來源的有效性與收件連線記錄。
 * @property names 各場的名稱描述。
 * @property json 封包序列化設定。
 * @property failurePolicy 判斷建立或送出封包時的失敗能否隔離。
 */
class ObserverResultPacketSender(
    private val serverHolder: ServerHolder,
    private val tableStateDelivery: TableStateDelivery,
    private val names: ResultNameDescriptors,
    private val json: NetworkJson,
    private val failurePolicy: ExtensionFailurePolicy,
) : ObserverResultSender {
    /** 記錄送不出的結果。 */
    private val logger = mahjongCraftLogger(ObserverResultPacketSender::class)

    /** 各連線已收過名稱描述的場次，依收到順序排列，每條連線保留最近 [ResultNameDescriptors.CAPACITY] 場。 */
    private val sentNames = mutableMapOf<MinecraftObserverConnection, LinkedHashSet<ResultMatchKey>>()

    /**
     * 登記斷線時清除該連線的名稱記號。
     *
     * @param events 登記事件用的伺服器事件來源。
     */
    fun registerEvents(events: ServerEvents) {
        events.withEntryKind(WorldEntryKind.CLEANUP).onPlayerDisconnect { player -> sentNames.keys.removeAll { it.listener === player.connection } }
    }

    /** 清除所有名稱記號。換伺服器工作階段時呼叫。 */
    fun clear() {
        sentNames.clear()
    }

    override fun hasSameSource(source: ObserverVenueSource): Boolean = tableStateDelivery.hasSameSource(source as TableStateTicket)

    override fun sendRoundResult(
        connection: ObserverConnection,
        venueId: Uuid,
        loadGeneration: Long,
        matchId: Uuid,
        sequence: Int,
        result: RoundResult,
        source: ObserverVenueSource,
        packetBudget: Int,
    ): ObserverResultSendOutcome {
        val key = RoundResultKey(ResultMatchKey(loadGeneration, matchId), sequence)
        return send(connection = connection, venueId = venueId, source = source, match = key.match, packetBudget = packetBudget, resultPackets = 2) {
            val body = MahjongChannels.roundResult.encode(json, roundResultPayload(venueId, result)) ?: run {
                quietly { logger.warn("Skipped a round result that exceeds the packet limit: venueId={} matchId={} sequence={}", venueId, matchId, sequence) }
                return@send null
            }
            listOf(
                OutgoingPacket(MahjongChannels.roundResultIdentity.channelId, MahjongChannels.roundResultIdentity.encode(key)),
                OutgoingPacket(MahjongChannels.roundResult.channelId, body),
            )
        }
    }

    override fun sendMatchResult(
        connection: ObserverConnection,
        venueId: Uuid,
        loadGeneration: Long,
        result: MatchResult,
        source: ObserverVenueSource,
        packetBudget: Int,
    ): ObserverResultSendOutcome {
        val match = ResultMatchKey(loadGeneration, result.matchId)
        return send(connection = connection, venueId = venueId, source = source, match = match, packetBudget = packetBudget, resultPackets = 1) {
            val body = MahjongChannels.matchResult.encode(json, match, matchResultPayload(venueId, result)) ?: run {
                quietly { logger.warn("Skipped a match result that exceeds the packet limit: venueId={} matchId={}", venueId, result.matchId) }
                return@send null
            }
            listOf(OutgoingPacket(MahjongChannels.matchResult.channelId, body))
        }
    }

    /**
     * 以原來源把一筆結果的封包依序排入連線，必要時先排名稱描述。規則見類別說明。
     *
     * @param connection 收件連線。
     * @param venueId 結果所屬的場地。
     * @param source 排定局結算時或終局事實登記時捕捉的來源。
     * @param match 結果所屬的場次身分。
     * @param packetBudget 最多可以排出的封包數。
     * @param resultPackets 結果本身的封包數。
     * @param encode 依序編碼結果本身的封包，最後一個是正文；正文超過上限時為 `null`。
     * @return 送出的結果。
     */
    private fun send(
        connection: ObserverConnection,
        venueId: Uuid,
        source: ObserverVenueSource,
        match: ResultMatchKey,
        packetBudget: Int,
        resultPackets: Int,
        encode: () -> List<OutgoingPacket>?,
    ): ObserverResultSendOutcome {
        val ticket = source as TableStateTicket
        if (!tableStateDelivery.hasSameSource(ticket)) return ObserverResultSendOutcome.Skipped
        val minecraftConnection = connection as MinecraftObserverConnection
        val player = serverHolder.current()?.let(minecraftConnection::currentPlayer) ?: return ObserverResultSendOutcome.Deferred(packets = 0)
        if (resultPackets > packetBudget) return ObserverResultSendOutcome.BudgetShort
        val descriptor = if (sentNames[minecraftConnection]?.contains(match) == true) null else names.find(venueId, match)
        val transport = ModPackets.transport
        var buildFailure: Throwable? = null
        val built = isolate(venueId = venueId, match = match, onFailure = { buildFailure = it }) {
            val result = encode() ?: return ObserverResultSendOutcome.Skipped
            val namesPacket = descriptor?.let { MahjongChannels.resultNames.encode(json, match, it) }?.let { OutgoingPacket(MahjongChannels.resultNames.channelId, it) }
            val packets = listOfNotNull(namesPacket) + result
            if (packets.size > packetBudget) return ObserverResultSendOutcome.BudgetShort
            if (packets.any { !transport.isAvailable(player, it.channelId) }) return ObserverResultSendOutcome.Sent(packets = 0)
            (namesPacket != null) to packets.map { transport.prepare(it.channelId, it.buf) }
        } ?: return ObserverResultSendOutcome.Deferred(packets = 0, failure = buildFailure)
        val (hasNamesPacket, prepared) = built
        var dispatched = 0
        var failure: Throwable? = null
        val recorded = tableStateDelivery.sendRecorded(ticket, minecraftConnection) {
            for (packet in prepared) {
                dispatched++
                try {
                    transport.dispatch(player, packet)
                } catch (thrown: Throwable) {
                    if (!failurePolicy.isIsolatableInSynchronousCall(thrown)) throw thrown
                    failure = thrown
                    return@sendRecorded
                }
            }
        }
        if (!recorded) return if (tableStateDelivery.hasSameSource(ticket)) ObserverResultSendOutcome.Deferred(packets = 0) else ObserverResultSendOutcome.Skipped
        val bodyReached = dispatched == prepared.size
        val outcome = if (bodyReached) ObserverResultSendOutcome.Sent(dispatched) else ObserverResultSendOutcome.Deferred(packets = dispatched, failure = failure)
        quietly {
            // 描述超過上限時同樣記下，記號還在時不再重新編碼。
            val namesDelivered = descriptor != null && (!hasNamesPacket || dispatched > 1 || failure == null)
            if (namesDelivered) rememberNames(minecraftConnection, match)
            failure?.let { logDispatchFailure(venueId = venueId, match = match, body = bodyReached, failure = it) }
        }
        return outcome
    }

    /**
     * 執行建立封包的步驟，可以隔離的失敗記錄並交給 [onFailure] 後回傳 `null`，不能隔離的往外丟。
     *
     * @param venueId 結果所屬的場地。
     * @param match 結果所屬的場次身分。
     * @param onFailure 收到可以隔離的失敗。
     * @param block 編碼並建立封包。
     * @return [block] 的結果。可以隔離的失敗時為 `null`。
     */
    private inline fun <T> isolate(venueId: Uuid, match: ResultMatchKey, onFailure: (Throwable) -> Unit, block: () -> T): T? = try {
        block()
    } catch (failure: Throwable) {
        if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
        quietly { logger.warn("Failed to prepare a result; it will be retried: venueId={} matchId={}", venueId, match.matchId, failure) }
        onFailure(failure)
        null
    }

    /**
     * 執行維護或記錄。可以隔離的失敗略過，不能隔離的原樣往外丟。
     *
     * @param block 維護或記錄。
     */
    private inline fun quietly(block: () -> Unit) {
        try {
            block()
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
        }
    }

    /**
     * 記下連線已處理這一場的名稱描述，包括因超過上限而沒送的描述。每條連線只保留最近加入的 [ResultNameDescriptors.CAPACITY] 場。
     *
     * @param connection 收件連線。
     * @param match 場次身分。
     */
    private fun rememberNames(connection: MinecraftObserverConnection, match: ResultMatchKey) {
        val keys = sentNames.getOrPut(connection) { LinkedHashSet() }
        keys += match
        if (keys.size > ResultNameDescriptors.CAPACITY) keys.remove(keys.first())
    }

    /**
     * 記錄送出封包時的失敗。
     *
     * @param venueId 結果所屬的場地。
     * @param match 結果所屬的場次身分。
     * @param body 失敗的是正文時為 true；這時不重送。
     * @param failure 失敗原因。
     */
    private fun logDispatchFailure(venueId: Uuid, match: ResultMatchKey, body: Boolean, failure: Throwable) {
        if (body) {
            logger.error("Failed to send a result body; it is not sent again: venueId={} matchId={}", venueId, match.matchId, failure)
        } else {
            logger.warn("Failed to send the packets before a result; it will be retried: venueId={} matchId={}", venueId, match.matchId, failure)
        }
    }

    /**
     * 一個要送出的封包。
     *
     * @property channelId 頻道識別碼。
     * @property buf 編碼好的封包內容。
     */
    private class OutgoingPacket(val channelId: Identifier, val buf: FriendlyByteBuf)
}

/**
 * 由局結算組成送給客戶端的正文。
 *
 * @param venueId 對局所在的場地。
 * @param result 局結算。
 * @return 依固定座位順序排列玩家的正文。
 */
internal fun roundResultPayload(venueId: Uuid, result: RoundResult): RoundResultPayloadDto = RoundResultPayloadDto(
    gameId = venueId.toString(),
    ruleModuleId = result.ruleModuleId,
    outcomeId = result.outcomeId,
    kind = when (result.kind) {
        RoundResultKind.WIN -> RoundResultKindDto.WIN
        RoundResultKind.DRAW -> RoundResultKindDto.DRAW
        RoundResultKind.WALL_EXHAUSTED_AFTER_WINS -> RoundResultKindDto.WALL_EXHAUSTED_AFTER_WINS
    },
    roundContinues = result.roundContinues,
    players = result.ranking.players.sortedBy { it.seatIndex }.map { player ->
        RoundResultPlayerDto(
            playerId = player.playerId.toString(),
            seatIndex = player.seatIndex,
            isAi = player.isAi,
            previousScore = player.previousScore,
            currentScore = player.currentScore,
            previousRank = player.previousRank,
            currentRank = player.currentRank,
        )
    },
)

/**
 * 由終局結果組成送給客戶端的正文。
 *
 * @param venueId 對局所在的場地。
 * @param result 終局結果。
 * @return 依最終名次排列玩家的正文。
 */
internal fun matchResultPayload(venueId: Uuid, result: MatchResult): MatchResultPayloadDto = MatchResultPayloadDto(
    gameId = venueId.toString(),
    players = result.players.sortedBy { it.rank }.map { player ->
        MatchResultPlayerDto(playerId = player.playerId.toString(), isAi = player.isAi, finalScore = player.finalScore, rank = player.rank)
    },
)
