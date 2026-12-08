@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResultKind
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.MatchResultPlayerDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPlayerDto
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * [ObserverResultSender] 的 Minecraft 實作。所有方法都只在伺服器主執行緒呼叫。
 *
 * - 局結算排出兩個封包：先 [MahjongChannels.roundResultIdentity]，緊接著 [MahjongChannels.roundResult] 的正文。
 * - 終局結果排出 [MahjongChannels.matchResult]。
 * - 連線還沒收過這一場的名稱描述時，在結果之前先排出 [MahjongChannels.resultNames]，計入封包數。
 * - 同一筆的封包在同一次 [TableStateDelivery.sendRecorded] 內依序排入原連線，以結果揭曉或終局事實登記時的來源確認，收件連線記入移除通知。
 *
 * 各種情況的回傳：
 * - 場地來源已換成別的、或正文超過線路上限：這一筆永遠送不出，回傳 [ObserverResultSendOutcome.Skipped]。
 * - 預算不夠排出這一筆的全部封包：回傳 [ObserverResultSendOutcome.BudgetShort]，封包數足夠時重試。
 * - 玩家暫時不在伺服器上、或排入時來源剛好失效：回傳 [ObserverResultSendOutcome.Deferred]，之後重試。
 * - 名稱描述超過上限：不送描述，結果照送，客戶端改用目前的名稱解析；之後的結果也不再送這一場的描述。
 * - 沒有這一場的名稱描述：結果照送，客戶端改用目前的名稱解析。
 *
 * 來源、玩家與最少封包數都確認過之後才編碼正文。
 *
 * @property serverHolder 目前伺服器。
 * @property tableStateDelivery 桌子來源的有效性與收件連線記錄。
 * @property names 各場的名稱描述。
 * @property json 封包序列化設定。
 */
class ObserverResultPacketSender(
    private val serverHolder: ServerHolder,
    private val tableStateDelivery: TableStateDelivery,
    private val names: ResultNameDescriptors,
    private val json: NetworkJson,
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
                logger.warn("Skipped a round result that exceeds the packet limit: venueId={} matchId={} sequence={}", venueId, matchId, sequence)
                return@send null
            }
            val identity = MahjongChannels.roundResultIdentity.encode(key)
            return@send { player ->
                MahjongChannels.roundResultIdentity.send(player, identity)
                MahjongChannels.roundResult.send(player, body)
            }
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
                logger.warn("Skipped a match result that exceeds the packet limit: venueId={} matchId={}", venueId, result.matchId)
                return@send null
            }
            return@send { player -> MahjongChannels.matchResult.send(player, body) }
        }
    }

    /**
     * 以原來源把一筆結果的封包依序排入連線，必要時先排名稱描述。
     *
     * @param connection 收件連線。
     * @param venueId 結果所屬的場地。
     * @param source 結果揭曉或終局事實登記時捕捉的來源。
     * @param match 結果所屬的場次身分。
     * @param packetBudget 最多可以排出的封包數。
     * @param resultPackets 結果本身的封包數。
     * @param encode 編碼結果本身，回傳依序排出封包的動作；正文超過上限時為 `null`。
     * @return 送出的結果。
     */
    private fun send(
        connection: ObserverConnection,
        venueId: Uuid,
        source: ObserverVenueSource,
        match: ResultMatchKey,
        packetBudget: Int,
        resultPackets: Int,
        encode: () -> ((ServerPlayer) -> Unit)?,
    ): ObserverResultSendOutcome {
        val ticket = source as TableStateTicket
        if (!tableStateDelivery.hasSameSource(ticket)) return ObserverResultSendOutcome.Skipped
        val minecraftConnection = connection as MinecraftObserverConnection
        val player = serverHolder.current()?.let(minecraftConnection::currentPlayer) ?: return ObserverResultSendOutcome.Deferred(packets = 0)
        if (resultPackets > packetBudget) return ObserverResultSendOutcome.BudgetShort
        val queue = encode() ?: return ObserverResultSendOutcome.Skipped
        val descriptor = if (sentNames[minecraftConnection]?.contains(match) == true) null else names.find(venueId, match)
        val namesPayload = descriptor?.let { MahjongChannels.resultNames.encode(json, match, it) }
        val packetCount = resultPackets + if (namesPayload != null) 1 else 0
        if (packetCount > packetBudget) return ObserverResultSendOutcome.BudgetShort
        val sent = tableStateDelivery.sendRecorded(ticket, minecraftConnection) {
            namesPayload?.let { MahjongChannels.resultNames.send(player, it) }
            queue(player)
        }
        if (!sent) return ObserverResultSendOutcome.Deferred(packets = 0)
        // 描述超過上限時同樣記下，之後的結果不再重新編碼。
        if (descriptor != null) {
            val keys = sentNames.getOrPut(minecraftConnection) { LinkedHashSet() }
            keys += match
            if (keys.size > ResultNameDescriptors.CAPACITY) keys.remove(keys.first())
        }
        return ObserverResultSendOutcome.Sent(packetCount)
    }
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
