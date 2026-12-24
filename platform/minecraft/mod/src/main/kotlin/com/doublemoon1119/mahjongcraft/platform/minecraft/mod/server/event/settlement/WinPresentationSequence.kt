package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.service.toPresentation
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.WinPresentationCleanupPlan
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinCelebrationRequestAdjusters
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.WinPresentationProbes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.ResolvedTableContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action.TileEntityLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationEffectScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinCelebrationShowcaseScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.WinSettlementPresentationScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation.showcaseWingCards
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.TileAnimationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.settlement.findTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.settlement.tileAssetKeysById
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.backAppearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.toAssetKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.HandRevealSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.MahjongWinCelebrationPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.WinCelebrationEffectSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.SettledHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.meldTileGroups
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.seatAreaObstacles
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.toTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import kotlinx.coroutines.CancellationException
import net.minecraft.core.BlockPos
import kotlin.uuid.Uuid

/**
 * 和牌演出在主執行緒上的各段：調整展示請求、排定慶祝演出與結算面板，以及演出之後依已安裝的部分收尾。
 *
 * 呼叫端負責確認場地仍是這一局、解析桌子，並在加入佇列時擷取表演識別碼；這裡只排定演出與延展時間軸。
 *
 * @property moduleRegistry 解析對局採用的規則模組，取得理牌需要的 `tileOrder`。
 * @property arranger 依桌況算出牌的擺放、牌面配置與牌牆讓位範圍。
 * @property playerAreaPresenter 排定贏家理牌與倒牌。
 * @property effectScheduler 胡牌慶祝演出降臨特效（粒子聚合光柱）的排程器。
 * @property showcaseScheduler 胡牌手牌展示排程器。
 * @property winSettlementScheduler 胡牌結算呈現排程器。
 * @property tableOverlayCoordinator 演出期間隱藏桌級持久面板。
 * @property winCelebrationAdjusters 和牌演出開始前調整展示請求。
 * @property winPresentationProbes 開發工具觀察和牌演出步驟的探針。
 * @property visibilityPolicy 以公共讀取者裁切全桌共用演出的牌面。
 * @property tileAssetRegistry 牌面資產與材質註冊表。
 */
class WinPresentationSequence(
    private val moduleRegistry: MahjongModuleRegistry,
    private val arranger: TableTileArranger,
    private val playerAreaPresenter: MahjongPlayerAreaPresenter,
    private val effectScheduler: WinCelebrationEffectScheduler,
    private val showcaseScheduler: WinCelebrationShowcaseScheduler,
    private val winSettlementScheduler: WinSettlementPresentationScheduler,
    private val tableOverlayCoordinator: PersistentTableOverlayCoordinator,
    private val winCelebrationAdjusters: WinCelebrationRequestAdjusters,
    private val winPresentationProbes: WinPresentationProbes,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
) {
    /** 調整、生成與收尾失敗的診斷記錄。 */
    private val logger = mahjongCraftLogger(WinPresentationSequence::class)

    /**
     * 選出的展示是否要求續打的玩家等它播完，見 [WinCelebrationShowcaseScheduler.pausesContinuingRound]。
     *
     * @param request 調整後的慶祝請求。
     * @return 要求等待時為 true。
     */
    fun pausesContinuingRound(request: WinCelebrationRequest): Boolean = showcaseScheduler.pausesContinuingRound(request)

    /**
     * 套用展示調整。調整器丟出一般例外時記錄警告並改用原始請求；取消例外照常往外丟。
     *
     * @param gameId 桌子識別碼。
     * @param request 原始請求。
     * @return 調整後的請求。
     */
    fun adjusted(gameId: Uuid, request: WinPresentationRequest): WinPresentationRequest = try {
        request.copy(celebration = winCelebrationAdjusters.adjust(gameId, request.celebration))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (cause: Exception) {
        logger.warn("Adjusting the win presentation for game {} failed; showing the original request", gameId, cause)
        request
    }

    /**
     * 依已安裝的部分延展時間軸，續打時再收尾贏家手牌。成功與丟錯都在釋放忙碌標記之前執行。
     *
     * - 本局結束：有安裝任何部分時，整桌時間軸延展到收尾開始的時間。不收尾手牌，下一局的重設會處理牌。
     * - 續打：展示要求等待且已生成時，整桌時間軸延展到展示結束；中途胡牌時間軸延展到蓋牌結束；之後收尾贏家手牌。
     *   收尾不等只列分數變化的面板，面板與續打同時進行。
     * - 續打而且和牌張接著要移到贏家面前（[movesWonTile]）：手牌維持演出時的樣子，中途胡牌時間軸只延展到收尾開始。
     *   之後移牌的那一步先移牌，再把手牌收起來。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌的桌況。
     * @param request 調整後的請求。
     * @param pausesContinuingRound 展示是否要求續打的玩家等它播完。
     * @param movesWonTile 演出結束後是否接著把和牌張移到贏家面前。
     * @param progress 已安裝的部分。
     * @param startGameTime 演出最早開始的絕對世界遊戲時間。
     * @return 演出管理的牌收尾時放到的位置與姿態。呼叫端以此更新桌面最後呈現的擺放，之後的步驟從這裡接續。沒有時為空。
     */
    internal fun finish(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinPresentationRequest,
        pausesContinuingRound: Boolean,
        movesWonTile: Boolean,
        progress: WinPresentationProgress,
        startGameTime: Long,
    ): Map<Uuid, ArrangedTile> {
        if (!request.roundContinues) {
            if (progress.latestEndGameTime != null) resolved.tableState.extendPresentationUntil(progress.cleanupStartGameTime(startGameTime))
            return emptyMap()
        }
        val cleanupStart = progress.continuingCleanupStartGameTime(startGameTime)
        if (pausesContinuingRound) progress.showcaseEndGameTime?.let { resolved.tableState.extendPresentationUntil(it) }
        val cleanupEnd = if (movesWonTile) cleanupStart else cleanupStart + MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
        resolved.tableState.extendContinuingWinPresentationUntil(cleanupEnd)
        return restoreAndSettleWinnerHands(gameId, matchId, resolved, state, request, movesWonTile, progress, cleanupStart, cleanupEnd)
    }

    /**
     * 依序排定理牌、倒牌、慶祝特效及符合條件的展示。呼叫端負責延展時間軸；各段在安裝點記入 [progress]。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 演出所屬場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌、牌面與規則的桌況。
     * @param request 贏家、和牌張及展示提示。
     * @param earliestStartGameTime 演出最早可開始的絕對世界遊戲時間。
     * @param presentationKey 加入佇列時擷取的表演識別碼，特效與展示以它生成。
     * @param progress 記錄已安裝的部分。
     * @return 整段慶祝演出預定的結束時間，結算面板從這裡接續。贏家座位無效或未取得倒牌結束時間時為 null。
     */
    internal fun celebrate(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinCelebrationRequest,
        earliestStartGameTime: Long,
        presentationKey: Uuid,
        progress: WinPresentationProgress,
    ): Long? {
        if (request.winners.any { state.players.getOrNull(it.seatIndex) == null }) {
            logger.warn("Skipped the win celebration for game {} because a winner's seat was not found", gameId)
            return null
        }
        val module = moduleRegistry.getModule(state.config)
        val obstaclesBySeat = state.seatAreaObstacles(arranger.tileLayoutFor(state), arranger.roundWallClearance(state))
        var handLaydownEndGameTime: Long? = null
        val organizedBySeat = request.winners.associate { requestedWinner ->
            val winner = state.players[requestedWinner.seatIndex]
            val organizedHand = winner.hand.organize(module.tileOrder)
            val melds = winner.meldTileGroups(state.config.revealsClosedKanTiles)
            val presentation = MahjongWinCelebrationPresentation(
                tableId = gameId,
                matchId = matchId,
                tableLocation = resolved.location,
                tableFacing = resolved.facing,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
                tileLayout = arranger.tileLayoutFor(state),
                seatIndex = requestedWinner.seatIndex,
                organizedStandingTileIds = organizedHand.tiles.map { it.id },
                handShift = MahjongPlayerAreaLayout.handShift(
                    tileLayout = arranger.tileLayoutFor(state),
                    wallClearance = arranger.roundWallClearance(state)?.forSeat(MahjongTableSeatLayout.forPlayerCount(state.players.size), requestedWinner.seatIndex),
                    otherSeatTiles = obstaclesBySeat[requestedWinner.seatIndex],
                    melds = melds,
                    setAsideTileCount = winner.setAsideTiles.size,
                    standingTileCount = organizedHand.tiles.size - if (request.isTsumo) 1 else 0,
                    playerCount = state.players.size,
                ),
                winningTileId = request.winningTileId,
                isTsumo = request.isTsumo,
                revealsHand = request.revealsWinnerHands,
                flippedClosedKanTileIds = if (request.revealsWinnerHands) HandRevealSteps.flippedClosedKanTileIds(melds) else emptyList(),
                earliestStartGameTime = earliestStartGameTime,
            )
            val result = playerAreaPresenter.presentWinCelebration(presentation, progress)
            result.handLaydownEndGameTime?.let { endTime ->
                handLaydownEndGameTime = maxOf(handLaydownEndGameTime ?: endTime, endTime)
            }
            requestedWinner.seatIndex to (organizedHand.tiles to melds)
        }
        if (handLaydownEndGameTime != null) {
            val effectStartGameTime = handLaydownEndGameTime + WinCelebrationEffectSteps.START_DELAY_TICKS
            val effectEndGameTime = effectStartGameTime + WinCelebrationEffectSteps.DURATION_TICKS
            effectScheduler.schedule(
                world = resolved.world,
                tableId = gameId,
                matchId = matchId,
                tiles = TileEntityLookup.ofMatch(resolved.world, matchId),
                presentationKey = presentationKey,
                targetTileId = request.winningTileId,
                startGameTime = effectStartGameTime,
                endGameTime = effectEndGameTime,
                onSpawned = { progress.recordEnd(effectEndGameTime) },
            )
            val publicFaces = visibilityPolicy.publicTileFaces(
                tableState = state,
                tileIds = state.players.flatMap { player -> (player.hand.allTiles + player.setAsideTiles).map { it.id } } + request.winningTileId,
            )
            val ruleAppearance = tileAssetRegistry.findAppearanceForRule(moduleRegistry.getModule(state.config).id) ?: BuiltInMinecraftTileAppearances.DEFAULT
            val eligibleWings = request.winners.filter { showcaseScheduler.hasShowcase(it.cueIds) }.map { requestedWinner ->
                val (standingTiles, melds) = organizedBySeat.getValue(requestedWinner.seatIndex)
                // 不攤牌的胡牌改展示贏家已公開移出的牌，例如湊齊的花牌；手牌維持原樣。
                val wingTileIds = if (request.revealsWinnerHands) {
                    standingTiles.map { it.id }
                } else {
                    state.players[requestedWinner.seatIndex].setAsideTiles.map { it.id }
                }
                WinCelebrationShowcaseScheduler.Wing(
                    seatIndex = requestedWinner.seatIndex,
                    cueIds = requestedWinner.cueIds,
                    cards = showcaseWingCards(
                        standingTileIds = wingTileIds.filterNot { it == request.winningTileId },
                        melds = if (request.revealsWinnerHands) melds else emptyList(),
                        assetKeyOf = { id -> publicFaces[id]?.toAssetKey(tileAssetRegistry) },
                        backAppearanceOf = { asset -> tileAssetRegistry.backAppearance(asset, ruleAppearance).id },
                    ),
                    standYaw = MahjongTileTableLayout.seatYaw(resolved.facing, MahjongTableSeatLayout.forPlayerCount(state.players.size), requestedWinner.seatIndex),
                )
            }
            val winningTile = state.findTile(request.winningTileId)
            val showcaseEnd = if (eligibleWings.isNotEmpty() && winningTile != null) {
                showcaseScheduler.schedule(
                    world = resolved.world,
                    tableId = gameId,
                    matchId = matchId,
                    tiles = TileEntityLookup.ofMatch(resolved.world, matchId),
                    presentationKey = presentationKey,
                    controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                    stagePlacement = MahjongTileTableLayout.showcaseStagePlacement(
                        controllerX = resolved.location.x,
                        controllerY = resolved.location.y,
                        controllerZ = resolved.location.z,
                    ),
                    startGameTime = effectEndGameTime,
                    winningTileId = request.winningTileId,
                    winningTileAssetKey = publicFaces[request.winningTileId]?.toAssetKey(tileAssetRegistry) ?: UNKNOWN_TILE_ASSET_KEY,
                    wings = eligibleWings,
                    onStageSpawned = progress::recordShowcaseStage,
                    onTileHidden = { tileId, hideStep ->
                        progress.recordHidden(tileId, hideStep)
                        winPresentationProbes.afterShowcaseTileHidden(gameId, tileId, hideStep)
                    },
                )
            } else {
                null
            }
            tableOverlayCoordinator.hideUntil(
                world = resolved.world,
                tableId = gameId,
                matchId = matchId,
                controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
                gameTime = showcaseEnd ?: effectEndGameTime,
            )
            return showcaseEnd ?: effectEndGameTime
        }
        return null
    }

    /**
     * 將和牌結算面板排在指定時間之後，牌面資產由傳入桌況查詢。面板生成後立即記入 [progress]。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來查詢牌面資產的桌況。
     * @param request 贏家詳情與分數排行。
     * @param earliestStartGameTime 面板最早可開始的絕對世界遊戲時間。
     * @param presentationKey 加入佇列時擷取的表演識別碼，面板以它生成。
     * @param progress 記錄已安裝的部分。
     * @return 面板結束的絕對世界遊戲時間。未能生成時為 null。
     */
    internal fun settle(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinSettlementPresentationRequest,
        earliestStartGameTime: Long,
        presentationKey: Uuid,
        progress: WinPresentationProgress,
    ): Long? {
        val tileIds = buildSet {
            request.winners.forEach { winner ->
                addAll(winner.standingTileIds)
                winner.melds.forEach { addAll(it.tileIds) }
                winner.winningTileId?.let(::add)
            }
        }
        val assets = tileAssetKeysById(visibilityPolicy.publicTileFaces(state, tileIds), tileAssetRegistry)
        return winSettlementScheduler.schedule(
            world = resolved.world,
            tableId = gameId,
            matchId = matchId,
            presentationKey = presentationKey,
            controllerPos = BlockPos(resolved.location.x, resolved.location.y, resolved.location.z),
            placement = MahjongTileTableLayout.showcaseStagePlacement(resolved.location.x, resolved.location.y, resolved.location.z),
            earliestStartGameTime = earliestStartGameTime,
            request = request,
            tileAssetsById = assets,
            onSpawned = if (request.includesWinnerDetails) progress::recordEnd else progress::recordScoreOnlyPanel,
        )
    }

    /**
     * 依序排定多個和牌結算面板，每個面板在前一個結束後開始，見 [settle]。未能生成的面板不佔時間。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來查詢牌面資產的桌況。
     * @param requests 依呈現順序排列的結算。
     * @param earliestStartGameTime 第一個面板最早可開始的絕對世界遊戲時間。
     * @param presentationKey 加入佇列時擷取的表演識別碼，面板以它生成。
     * @param progress 記錄已安裝的部分。
     * @return 最後一個生成的面板結束的絕對世界遊戲時間。都未能生成時為 [earliestStartGameTime]。
     */
    internal fun settleInOrder(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        requests: List<WinSettlementPresentationRequest>,
        earliestStartGameTime: Long,
        presentationKey: Uuid,
        progress: WinPresentationProgress,
    ): Long = requests.fold(earliestStartGameTime) { start, request ->
        settle(gameId, matchId, resolved, state, request, start, presentationKey, progress) ?: start
    }

    /**
     * 中途和牌演出結束後，還原展示隱藏的真實牌，再依規則回報的擺法轉動贏家立牌：蓋起來、立回來或維持攤開。
     * 翻開的暗槓一律蓋回，其他副露與榮和張不動。
     *
     * - 轉姿態：所有贏家的立牌，以及攤牌時翻開的暗槓牌，依桌況決定。已經是目標姿態的牌不排動畫，例如沒有倒牌、照常立著的贏家。
     * - 演出管理的牌（[heldTileIds]）放到桌況算出的位置，轉成桌況的姿態。接著蓋起來或維持攤開的手牌留在演出理好的順序，
     *   見 [SettledHandOrder]。
     * - 和牌張接著要移到贏家面前時，攤開的手牌、翻開的暗槓與自摸倒下的和牌張維持正面朝上，由移牌的那一步接手。
     * - 恢復可見：只恢復 [progress] 記錄的隱形牌。排入恢復失敗時，當場移除這次演出排入的隱形步驟並設為可見，
     *   不動牌上其他待執行的動畫。
     * - 「動畫不阻塞全桌」租約涵蓋慶祝動到的牌、隱形的牌與轉姿態的對象，到 [cleanupEndGameTime] 為止。
     * - 每張牌各自隔離一般例外，一張失敗不影響其他牌。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 用來取得贏家手牌的桌況。
     * @param request 決定哪些贏家需要收尾的呈現請求。
     * @param movesWonTile 演出結束後是否接著把和牌張移到贏家面前。
     * @param progress 已安裝的部分。
     * @param cleanupStartGameTime 開始收尾的絕對世界遊戲時間。
     * @param cleanupEndGameTime 轉姿態結束的絕對世界遊戲時間。
     * @return 演出管理的牌放到的位置與姿態。
     */
    private fun restoreAndSettleWinnerHands(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        request: WinPresentationRequest,
        movesWonTile: Boolean,
        progress: WinPresentationProgress,
        cleanupStartGameTime: Long,
        cleanupEndGameTime: Long,
    ): Map<Uuid, ArrangedTile> {
        val winners = request.winnerPlayerIds.mapNotNull { winnerId -> state.players.firstOrNull { it.id == winnerId } }
        val winnerHands = winners.map { it.hand }
        // 不攤開手牌時自摸的胡牌張已在演出中單獨倒下，收尾不把它轉回立牌的姿態，之後照桌況移動。
        val laidDownWinningTileId = request.celebration.winningTileId.takeIf { !request.celebration.revealsWinnerHands && request.celebration.isTsumo }
        val plan = WinPresentationCleanupPlan.of(
            winnerHandPoses = winners.map { winner -> winner.hand.withoutStandingTile(laidDownWinningTileId) to winnerHandPose(winner) },
            showcaseHiddenTileIds = progress.hiddenTiles.keys,
            flippedClosedKanTileIds = if (request.celebration.revealsWinnerHands) {
                winnerHands.flatMapTo(mutableSetOf()) { hand ->
                    HandRevealSteps.flippedClosedKanTileIds(hand.melds.map { it.toPresentation(state.config.revealsClosedKanTiles).toTileGroup() })
                }
            } else {
                emptySet()
            },
        )
        (progress.celebratedTileIds + plan.animatedTileIds).forEach { tileId ->
            isolateTileCleanup(tileId, "exempt") { resolved.findTile(tileId, matchId)?.exemptFromTableBusyUntil(cleanupEndGameTime) }
        }
        // 先還原可見度再蓋牌：兩者排進同一條佇列，順序不能顛倒。
        plan.restoreVisibleTileIds.forEach { tileId ->
            isolateTileCleanup(tileId, "restore") {
                val tile = resolved.findTile(tileId, matchId) ?: return@isolateTileCleanup
                try {
                    winPresentationProbes.beforeVisibilityRestore(gameId, tileId, progress.hiddenTiles[tileId])
                    tile.enqueueAll(steps = listOf(AnimationStep.WaitUntil(cleanupStartGameTime), AnimationStep.SetInvisible(false)))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (cause: Exception) {
                    logger.warn("Queueing the visibility restore of tile {} failed; showing it now", tileId, cause)
                    progress.hiddenTiles[tileId]?.let(tile::removeQueuedStep)
                    tile.isInvisible = false
                }
            }
        }
        // 演出理過、倒下的牌收尾時直接放到桌況的位置並轉成桌況的姿態，之後的步驟從這裡接續。
        val heldTileIds = heldTileIds(state, request)
        val stillFaceUpTileIds = when {
            !movesWonTile -> emptySet()
            request.celebration.revealsWinnerHands -> plan.settleTilePoses.keys
            else -> setOfNotNull(laidDownWinningTileId)
        }
        val arranged = if (heldTileIds.isEmpty() && stillFaceUpTileIds.isEmpty()) {
            emptyMap()
        } else {
            val tileOrder = moduleRegistry.getModule(state.config).tileOrder
            arranger.arrange(
                location = resolved.location,
                facing = resolved.facing,
                state = state,
                unsortedTileIds = emptyList(),
                wallReach = arranger.roundWallReach(state),
                settledOrderTileIds = if (request.celebration.revealsWinnerHands) {
                    winners.filter(SettledHandOrder::appliesTo).flatMap { winner -> winner.hand.organize(tileOrder).tiles.map { it.id } }
                } else {
                    emptyList()
                },
            )
                .filterKeys { it in heldTileIds || it in stillFaceUpTileIds }
                .mapValues { (tileId, tile) -> if (tileId in stillFaceUpTileIds) tile.copy(pose = TilePose.FACE_UP) else tile }
        }
        (plan.settleTilePoses.keys + arranged.keys).forEach { tileId ->
            isolateTileCleanup(tileId, "settle") {
                val tile = resolved.findTile(tileId, matchId) ?: return@isolateTileCleanup
                val target = arranged[tileId]
                if (target != null) {
                    TileAnimationSteps.scheduleInstantReorder(tile, target.placement, cleanupStartGameTime)
                    TileAnimationSteps.scheduleTurn(tile, target.pose, cleanupStartGameTime)
                } else {
                    plan.settleTilePoses[tileId]?.let { pose -> TileAnimationSteps.scheduleTurn(tile, pose, cleanupStartGameTime) }
                }
            }
        }
        return arranged
    }

    /**
     * 拿掉一張立牌後的手牌，只用來規劃收尾。
     *
     * @param tileId 要拿掉的牌。null 時原樣回傳。
     * @return 不含這張立牌的手牌。
     */
    private fun Hand.withoutStandingTile(tileId: Uuid?): Hand = if (tileId == null) {
        this
    } else {
        copy(tiles = tiles.filterNot { it.id == tileId }, lastDrawn = lastDrawn?.takeUnless { it.id == tileId })
    }

    /**
     * 本局繼續、這次胡牌倒下手牌時由演出管理的牌：每位贏家的立牌與副露，不論贏家是否離場。演出會理牌、倒牌，
     * 收尾時放回桌況的位置與姿態。
     *
     * @param state 演出使用的桌況，已套用本局繼續的設定。
     * @param request 胡牌呈現請求。
     * @return 演出管理的牌。沒有倒下手牌或本局結束時為空集合。
     */
    private fun heldTileIds(state: TableState, request: WinPresentationRequest): Set<Uuid> {
        if (!request.roundContinues || !request.celebration.revealsWinnerHands) return emptySet()
        return state.players
            .filter { it.id in request.winnerPlayerIds }
            .flatMapTo(mutableSetOf()) { winner -> winner.hand.allTiles.map { it.id } }
    }

    /**
     * 贏家的立牌在演出之後的姿態，照規則在本局繼續時回報的擺法（[BuiltInPlayerComponents.WINNER_HAND]）。
     *
     * @param winner 贏家。
     * @return 立牌的姿態。沒有記錄擺法時蓋成牌背。
     */
    private fun winnerHandPose(winner: MahjongPlayer): TilePose = when (winner.components[BuiltInPlayerComponents.WINNER_HAND]?.pose) {
        WinnerHandPose.STANDING -> TilePose.UPRIGHT
        WinnerHandPose.REVEALED -> TilePose.FACE_UP
        WinnerHandPose.CONCEALED, null -> TilePose.FACE_DOWN
    }

    /**
     * 執行一張牌的收尾，一般例外只記錄，不影響其他牌；取消例外照常往外丟。
     *
     * @param tileId 收尾的牌。
     * @param step 診斷記錄使用的收尾步驟名稱。
     * @param block 收尾工作。
     */
    private inline fun isolateTileCleanup(tileId: Uuid, step: String, block: () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (cause: Exception) {
            logger.warn("Cleaning up tile {} after a win presentation failed (step: {})", tileId, step, cause)
        }
    }
}
