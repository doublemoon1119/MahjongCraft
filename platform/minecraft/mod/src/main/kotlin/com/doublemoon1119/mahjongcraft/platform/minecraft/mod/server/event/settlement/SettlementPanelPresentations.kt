package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TableEndListeners
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.ActiveTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.MatchSettlementReplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.TileEntityLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.ExhaustiveDrawSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.MatchSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.settlement.exhaustiveDrawSettlementStageInputs
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import net.minecraft.core.BlockPos
import kotlin.uuid.Uuid

/**
 * 流局結算與整場結算面板的呈現：加入呈現佇列、確認表演仍有效與桌子仍在，再擺出面板並延長整桌的呈現期限。
 *
 * @param winPresentationProbes 開發工具觀察流局演出步驟的探針。
 * @param resultPublication 在流局結算呈現開始時揭曉局結算並送給結算排行中的真人。
 * @param tableStateDelivery 在呈現排定時捕捉桌子來源，揭曉以這個來源寫入。
 * @property ownership 呈現工作的場次歸屬與加入呈現佇列的入口。
 * @property activeTablePresentations 各張桌子目前的表演識別碼，加入佇列時擷取，擺出前確認仍有效。
 * @property tableContexts 解析桌子所在的世界與方塊實體。
 * @property arranger 依桌況算出牌的擺放、牌面配置與牌牆讓位範圍。
 * @property visibilityPolicy 以公共讀取者裁切攤牌的牌面。
 * @property tileAssetRegistry 牌面資產與材質註冊表。
 * @property exhaustiveDrawSettlementScheduler 流局結算呈現排程器。
 * @property winPresentations 在流局結算之前依序擺出本局留到本局結束才列出的胡牌結算面板。
 * @property matchSettlementScheduler 整場排名結算呈現排程器。
 * @property serverHolder 目前運行中的 server，只供加入佇列之前判斷伺服器是否運行。
 * @property tableEndListeners 對局結束時通知，清掉只屬於這桌的暫存設定。
 * @property moduleRegistry 重播整場結算時解析對局採用的規則模組。
 */
class SettlementPanelPresentations(
    winPresentationProbes: WinPresentationProbes,
    resultPublication: ObserverResultPublication,
    tableStateDelivery: TableStateDelivery,
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
    private val activeTablePresentations: ActiveTablePresentations,
    private val tableContexts: TableContextResolver,
    private val arranger: TableTileArranger,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val exhaustiveDrawSettlementScheduler: ExhaustiveDrawSettlementPresentationScheduler,
    private val winPresentations: WinPresentationSequence,
    private val matchSettlementScheduler: MatchSettlementPresentationScheduler,
    private val serverHolder: ServerHolder,
    private val tableEndListeners: TableEndListeners,
    private val moduleRegistry: MahjongModuleRegistry,
) : MatchSettlementReplay {
    /** 略過與擺放失敗的診斷記錄。 */
    private val logger = mahjongCraftLogger(SettlementPanelPresentations::class)

    /** 流局結算的演出，見 [ExhaustiveDrawPresentation]。 */
    private val exhaustiveDraws = ExhaustiveDrawPresentation(
        probes = winPresentationProbes,
        captureIdentity = resultPublication::capture,
        captureTicket = tableStateDelivery::capture,
        reveal = resultPublication::revealDraw,
        launch = ExhaustiveDrawLaunch.of(ownership, activeTablePresentations::admit),
    )

    /**
     * 發布流局結算的演出，見 [ExhaustiveDrawPresentation]。舞台照表演識別碼與桌子解析確認，見 [showExhaustiveDrawSettlement]。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 流局所屬的場次。
     * @param openingGeneration 產生結果的提交的開局世代。
     * @param roundSerial 產生結果的提交的局。
     * @param preparation 結算資料的準備。
     */
    fun publishExhaustiveDraw(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        preparation: ExhaustiveDrawSettlementPreparation,
    ): Unit = exhaustiveDraws.publish(
        venueId = gameId,
        matchId = matchId,
        openingGeneration = openingGeneration,
        roundSerial = roundSerial,
        preparation = preparation,
        display = ::showExhaustiveDrawSettlement,
    )

    /**
     * 擺出流局結算的舞台。表演已失效或桌子無法解析時不擺；擺不下時記錄警告。擺好之後先呼叫 [staged]，再延長演出時間。
     * 本局留到本局結束才列出的胡牌結算（[ExhaustiveDrawSettlementPresentationRequest.earlierWinSettlements]）依胡牌先後
     * 排在流局結算之前，一個結束才接下一個；還在播的中途胡牌演出結束後才開始。
     *
     * @param world 伺服器。
     * @param presentationKey 表演識別碼。場地已不是這一場時為 null。
     * @param game 確認過的對局。
     * @param request 準備好的請求。
     * @param staged 舞台擺好時呼叫。
     */
    private fun showExhaustiveDrawSettlement(
        world: MinecraftPresentationServerThread,
        presentationKey: Uuid?,
        game: Game,
        request: ExhaustiveDrawSettlementPresentationRequest,
        staged: () -> Unit,
    ) {
        val gameId = game.id
        val matchId = game.matchId
        val operation = ExhaustiveDrawPresentation.OPERATION
        logExhaustiveDrawSettlement(gameId, request)
        if (!activeTablePresentations.confirm(gameId, presentationKey, operation) || presentationKey == null) return
        val resolved = tableContexts.resolve(world.server, gameId, operation) ?: return
        val tableState = game.tableState
        val winProgress = WinPresentationProgress()
        val drawStart = winPresentations.settleInOrder(
            gameId = gameId,
            matchId = matchId,
            resolved = resolved,
            state = tableState,
            requests = request.earlierWinSettlements,
            // 中途胡牌的分數面板可能還在播，本局結束的面板接在它後面。
            earliestStartGameTime = maxOf(resolved.world.gameTime, resolved.tableState.continuingWinPresentationBusyUntilGameTime),
            presentationKey = presentationKey,
            progress = winProgress,
        )
        winProgress.latestEndGameTime?.let(resolved.tableState::extendPresentationUntil)
        val stageInputs = exhaustiveDrawSettlementStageInputs(
            request = request,
            tableState = tableState,
            tileLayout = arranger.tileLayoutFor(tableState),
            wallClearance = arranger.roundWallClearance(tableState),
            revealedTileFaces = visibilityPolicy.publicTileFaces(tableState, request.players.flatMap { it.revealedHandTileIds }),
            tileAssetRegistry = tileAssetRegistry,
        )
        val endGameTime = exhaustiveDrawSettlementScheduler.schedule(
            world = resolved.world,
            tableId = gameId,
            matchId = matchId,
            tiles = TileEntityLookup.ofMatch(resolved.world, matchId),
            presentationKey = presentationKey,
            controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
            tableFacing = resolved.facing,
            tileLayout = arranger.tileLayoutFor(tableState),
            placement = MahjongTileTableLayout.showcaseStagePlacement(
                controllerX = resolved.location.x,
                controllerY = resolved.location.y,
                controllerZ = resolved.location.z,
            ),
            request = request,
            waitingTileAssetsBySeat = stageInputs.waitingTileAssetsBySeat,
            revealedTileAssetsById = stageInputs.revealedTileAssetsById,
            handShiftsBySeat = stageInputs.handShiftsBySeat,
            earliestStartGameTime = drawStart,
        )
        if (endGameTime == null) {
            logger.warn("Skipped the exhaustive draw settlement display for game {} because the display could not be placed", gameId)
        } else {
            staged()
            resolved.tableState.extendPresentationUntil(endGameTime)
            logger.debug("Exhaustive draw settlement presentation created gameId={} endGameTime={}", gameId, endGameTime)
        }
    }

    /**
     * 記錄一次流局結算的內容，供除錯。
     *
     * @param gameId 對局識別碼。
     * @param request 準備好的流局結算呈現資料。
     */
    private fun logExhaustiveDrawSettlement(gameId: Uuid, request: ExhaustiveDrawSettlementPresentationRequest) {
        logger.debug(
            "Exhaustive draw settlement gameId={} reason={} players={}",
            gameId,
            request.reasonId,
            request.players.map { player ->
                val ranking = player.ranking
                mapOf(
                    "playerId" to ranking.playerId,
                    "seatIndex" to ranking.seatIndex,
                    "previousScore" to ranking.previousScore,
                    "currentScore" to ranking.currentScore,
                    "previousRank" to ranking.previousRank,
                    "currentRank" to ranking.currentRank,
                    "handDisclosure" to player.handDisclosure,
                    "waitingTiles" to player.waitingTiles.map(Any::toString),
                )
            },
        )
    }

    /**
     * 發布整場結算面板，並通知只屬於這桌的暫存設定清掉。伺服器沒有運行時不處理。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 已結束的場次。
     * @param request 面板顯示的資料。
     */
    fun publishMatch(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest) {
        logger.debug(
            "Match settlement gameId={} rule={} players={}",
            gameId,
            request.ruleModuleId,
            request.players.map { player ->
                mapOf(
                    "playerId" to player.playerId,
                    "seatIndex" to player.seatIndex,
                    "initialSeatIndex" to player.initialSeatIndex,
                    "finalScore" to player.finalScore,
                    "finalRank" to player.finalRank,
                )
            },
        )
        if (serverHolder.current() == null) return
        // 對局結束：通知只屬於這桌的暫存設定清掉，不跨到下一場；gameId 就是該桌的 tableId（整個呈現層都以它查桌）。
        // 在發布時通知，不放在呈現工作內：呈現因換場、桌子不見或重建而略過時，通知仍要送出。
        tableEndListeners.notifyTableEnded(gameId)
        launchMatchSettlement(gameId, matchId, request, operation = "publishMatchSettlement")
    }

    override fun replay(game: Game) {
        if (serverHolder.current() == null) return
        val request = MatchSettlementPresentationRequest.of(game, moduleRegistry.getModule(game.tableState.config).id)
        launchMatchSettlement(game.id, game.matchId, request, operation = "replayMatchSettlement")
    }

    /**
     * 加入排出整場結算面板的呈現工作，加入當下讓整桌忙碌，面板生成後把整桌呈現期限延長到面板結束。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 已結束的場次。
     * @param request 面板顯示的資料。
     * @param operation 診斷記錄與忙碌標記使用的名稱。
     */
    private fun launchMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest, operation: String) {
        ownership.launch(
            venueId = gameId,
            matchId = matchId,
            operation = operation,
            blocksTable = true,
            capture = { activeTablePresentations.admit(gameId, matchId) },
        ) { world, presentationKey, _ ->
            if (!activeTablePresentations.confirm(gameId, presentationKey, operation) || presentationKey == null) return@launch
            try {
                val resolved = tableContexts.resolve(world.server, gameId, operation) ?: return@launch
                val end = matchSettlementScheduler.schedule(
                    world = resolved.world,
                    tableId = gameId,
                    matchId = matchId,
                    presentationKey = presentationKey,
                    controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                    placement = MahjongTileTableLayout.showcaseStagePlacement(resolved.location.x, resolved.location.y, resolved.location.z),
                    earliestStartGameTime = resolved.tableState.presentationBusyUntilGameTime,
                    request = request,
                )
                if (end != null) resolved.tableState.extendPresentationUntil(end)
            } catch (cause: Exception) {
                logger.warn("Failed to present the match settlement for gameId={} ({})", gameId, operation, cause)
            }
        }
    }
}
