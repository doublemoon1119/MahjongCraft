package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ScoreRankingPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.RoundResultPlayerDto
import kotlin.uuid.Uuid

/**
 * 在和牌或流局結算當下，把結算前後的分數與名次送給入座的真人玩家。
 *
 * 數值取自結算呈現請求的 [ScoreRankingPresentation]，由伺服器依結算前後的權威狀態決定。client 不需要比對自己保存的快照。
 *
 * 呼叫端在伺服器主執行緒確認結算仍屬於場地目前那一場後才呼叫，並傳入確認時讀到的對局，以及排定結算時捕捉的桌子來源。
 * 來源已被取代或開始移除時不送；送出的收件連線會記錄下來，桌子移除時一併通知。
 *
 * @property serverHolder 查找目前有效的收件玩家。
 * @property tableStateDelivery 驗證桌子來源並記錄收件連線。
 * @property connections 玩家目前的連線。
 * @property moduleRegistry 由規則設定取得規則模組 ID。
 * @property json 線路序列化設定。
 */
class RoundResultSender(
    private val serverHolder: ServerHolder,
    private val tableStateDelivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val moduleRegistry: MahjongModuleRegistry,
    private val json: NetworkJson,
) {
    /**
     * 送出一次和牌結算。
     *
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算所屬的對局，取它的場地與規則。
     * @param request 和牌結算呈現請求。
     * @param roundContinues 本局是否在這次和牌之後仍然繼續。
     */
    fun sendWin(ticket: TableStateTicket, game: Game, request: WinSettlementPresentationRequest, roundContinues: Boolean) = send(
        ticket = ticket,
        game = game,
        outcomeId = request.outcomeId,
        kind = RoundResultKindDto.WIN,
        roundContinues = roundContinues,
        ranking = request.ranking,
    )

    /**
     * 送出一次流局結算，包含途中流局。
     *
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算所屬的對局，取它的場地與規則。
     * @param request 流局結算呈現請求。
     */
    fun sendDraw(ticket: TableStateTicket, game: Game, request: ExhaustiveDrawSettlementPresentationRequest) = send(
        ticket = ticket,
        game = game,
        outcomeId = request.reasonId,
        kind = RoundResultKindDto.DRAW,
        roundContinues = false,
        ranking = request.scoreRanking,
    )

    /**
     * 組成結算結果並送給 [ranking] 中的真人玩家目前的連線。
     *
     * @param ticket 排定結算時捕捉的桌子來源。
     * @param game 結算所屬的對局。
     * @param outcomeId 和牌結果或流局原因 ID。
     * @param kind 和牌或流局類型。
     * @param roundContinues 結算後本局是否繼續。
     * @param ranking 結算前後的分數與名次。
     */
    private fun send(
        ticket: TableStateTicket,
        game: Game,
        outcomeId: String,
        kind: RoundResultKindDto,
        roundContinues: Boolean,
        ranking: ScoreRankingPresentation,
    ) {
        val payload = roundResultPayload(
            gameId = game.id,
            ruleModuleId = moduleRegistry.getModule(game.tableState.config).id,
            outcomeId = outcomeId,
            kind = kind,
            roundContinues = roundContinues,
            ranking = ranking,
        )
        roundResultRecipients(ranking).forEach { playerId ->
            val player = serverHolder.findPlayer(playerId) ?: return@forEach
            val connection = connections.of(player) ?: return@forEach
            tableStateDelivery.sendRecorded(ticket, connection) { MahjongChannels.roundResult.sendTo(player, json, payload) }
        }
    }
}

/**
 * 由結算排行組成送給 client 的結算結果。
 *
 * @param gameId 對局。
 * @param ruleModuleId 對局規則模組 ID。
 * @param outcomeId 和牌結果 ID 或流局原因 ID。
 * @param kind 結算是和牌還是流局。
 * @param roundContinues 本局是否在這次和牌之後仍然繼續。
 * @param ranking 結算前後的分數與名次。
 * @return 依固定座位順序排列玩家的結算結果。
 */
internal fun roundResultPayload(
    gameId: Uuid,
    ruleModuleId: String,
    outcomeId: String,
    kind: RoundResultKindDto,
    roundContinues: Boolean,
    ranking: ScoreRankingPresentation,
): RoundResultPayloadDto = RoundResultPayloadDto(
    gameId = gameId.toString(),
    ruleModuleId = ruleModuleId,
    outcomeId = outcomeId,
    kind = kind,
    roundContinues = roundContinues,
    players = ranking.players.sortedBy { it.seatIndex }.map { player ->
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

/** 結算結果的收件玩家：[ranking] 中不由 AI 操控的玩家。 */
internal fun roundResultRecipients(ranking: ScoreRankingPresentation): List<Uuid> = ranking.players.filterNot { it.isAi }.map { it.playerId }
