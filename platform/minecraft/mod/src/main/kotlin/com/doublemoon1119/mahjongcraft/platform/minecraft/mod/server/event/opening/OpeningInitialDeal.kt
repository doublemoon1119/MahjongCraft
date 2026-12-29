package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.block.table.toBlockPos
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.entity.EntitySpawnGateway
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.ResolvedTableContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TimedPresentationWork
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder.HandOrderSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.overlay.PersistentTableOverlayCoordinator
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.TileAnimationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile.spawnTableTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.settlement.findTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.MahjongPlayerAreaPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongPlayerAreaPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongSeatAreaObstacles
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TableTileArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.PlannedTileMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongInitialDealPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallOpeningPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresenter
import kotlinx.coroutines.CompletableDeferred
import net.minecraft.server.MinecraftServer
import kotlin.uuid.Uuid

/**
 * 開局的發牌項目：等牌牆結果之後排定初次發牌與翻牌、銜接牌牆開門，並在擲骰結束時更新局況與玩家資訊。
 *
 * @property serverHolder 目前運行中的 server，只供加入佇列之前判斷伺服器是否運行。
 * @property ownership 呈現工作的場次歸屬與加入呈現佇列的入口。
 * @property openingControls 各場地開局的座位、牌牆、擲骰、發牌之間的依賴與共用資料。
 * @property lifecycle 開局控制的確認。
 * @property presentedTables 各桌最後一次呈現的場次、桌況與擺放。
 * @property tableContexts 解析桌子所在的世界與方塊實體。
 * @property arranger 依桌況算出整桌牌的擺放與擺放用到的規則資料。
 * @property moduleRegistry 解析對局採用的規則模組。
 * @property playerAreaPresenter 手牌、摸牌位、副露與另置牌的呈現元件。
 * @property tileWallPresenter 發完牌之後的牌牆開門。
 * @property tableProps 擺放規則的桌上物件。
 * @property tableOverlayCoordinator 桌級持久面板協調器。
 * @property spawnGateway 主執行緒實體生成閘道。
 * @property handOrders 記錄並交付本人手牌排列，與牌張動作同時生效。
 * @property tableStateDelivery 在呈現排定時捕捉桌子來源，手牌排列以這個來源寫入。
 * @property timedWork 擲骰結束時更新局況。
 * @property roundAndPlayerInfo 交付局況與玩家資訊。
 * @property worldTickWaiter 等待發牌可以擺放的世界 tick。
 */
class OpeningInitialDeal(
    private val serverHolder: ServerHolder,
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
    private val openingControls: OpeningControls,
    private val lifecycle: OpeningLifecycle,
    private val presentedTables: PresentedTables,
    private val tableContexts: TableContextResolver,
    private val arranger: TableTileArranger,
    private val moduleRegistry: MahjongModuleRegistry,
    private val playerAreaPresenter: MahjongPlayerAreaPresenter,
    private val tileWallPresenter: MahjongTileWallPresenter,
    private val tableProps: TablePropRestoration,
    private val tableOverlayCoordinator: PersistentTableOverlayCoordinator,
    private val spawnGateway: EntitySpawnGateway,
    private val handOrders: HandOrderDelivery,
    private val tableStateDelivery: TableStateDelivery,
    private val timedWork: TimedPresentationWork,
    private val roundAndPlayerInfo: RoundAndPlayerInfoPresentation,
    private val worldTickWaiter: WorldTickWaiter,
) {
    /** 略過與呈現失敗的診斷記錄。 */
    private val logger = mahjongCraftLogger(OpeningInitialDeal::class)

    /**
     * 加入開局的發牌項目：排定初次發牌，將牌牆落地與擲骰的等待時間寫入每張牌的動畫佇列，並把桌子的呈現時間軸延到翻牌結束。
     * 依發牌完成時間銜接牌牆開門。桌上物件依 [tableState] 擺放，局況與玩家資訊在擲骰結束時更新。
     * 之後同一場的步驟從 [tableState] 接續比較。
     *
     * - 加入時同一個開局必須已有牌牆項目；否則不加入。
     * - 項目被認領時成為這個開局的發牌屏障：之後開始的桌況步驟等它結算。
     * - 手牌排列使用的桌子來源在加入時捕捉。
     * - 等 holds 與牌牆結果，再確認仍是這個開局。發牌方式依實際的牌牆結果，見 [runDeal]。
     * - 結算時完成發牌屏障；這個開局沒有擲骰項目時關閉桌中央預約槽並釋放其中的預約。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param tableState 發完牌、翻完牌之後的桌況。
     * @param handTileIdsBySeatIndex 各座位依發牌順序拿到的手牌。
     * @param dealBatchSizes 每一輪每人拿到的張數。
     * @param openingDiceCounts 開局各次擲骰的骰子數。沒有擲骰時為空清單。
     */
    fun publish(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        tableState: TableState,
        handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        dealBatchSizes: List<Int>,
        openingDiceCounts: List<Int>,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishInitialDeal)", gameId)
            return
        }
        val handOrderSource = handOrders.capture(tableStateDelivery.capture(gameId), matchId, openingGeneration)
        val deal = InitialDeal(
            tableState = tableState,
            handTileIdsBySeatIndex = handTileIdsBySeatIndex,
            dealBatchSizes = dealBatchSizes,
            openingDiceCounts = openingDiceCounts,
            handOrderSource = handOrderSource,
        )
        val completion = CompletableDeferred<Unit>()
        ownership.submitOpening(gameId, matchId, "publishInitialDeal", blocksTable = true) {
            val control = openingControls.find(gameId, matchId, openingGeneration, tableState.roundSerial)?.takeIf { it.wallAdmitted }
            if (control == null) {
                logger.warn("Skipped an initial deal without a wall of the same opening: gameId={} generation={}", gameId, openingGeneration)
                return@submitOpening null
            }
            OpeningAdmission(
                body = { context, awaitHolds ->
                    try {
                        runDeal(context, control, deal, awaitHolds)
                    } finally {
                        completion.complete(Unit)
                    }
                },
                settlement = listOf(
                    PresentationSettlementAction("complete the deal barrier", worldAffine = false) { completion.complete(Unit) },
                    PresentationSettlementAction("release the center reservation without dice", worldAffine = true) {
                        if (!control.diceAdmitted) openingControls.closeReservation(control)?.let { reservation -> openingControls.fulfil(control, reservation) }
                    },
                ),
                publish = { openingControls.admit(control) { dealAdmitted = true } },
                onClaim = { openingControls.publishDealBarrier(control, completion) },
            )
        }
    }

    /**
     * 發牌項目的本體。這次發牌的（開局世代、局序）早於桌子上次呈現的紀錄時不發牌，例如上一局的發牌在下一局的步驟之後才執行。
     *
     * - 實體牌牆：從牌牆發牌，翻牌後銜接開門。
     * - 沒有實體牌牆或牌牆失敗：牌直接進手牌，牌牆的認領、讓位、排位都以沒有實體牌牆計算。桌上不屬於這次發牌的舊牌由發牌呈現移除，
     *   這次發牌的牌已存在就沿用，缺的在手牌位置生成。
     * - 發牌開始時間是錨點 + 落地時長 + 擲骰時長：
     *   - 錨點：牌牆開始、清牆完成或失敗的時間；失敗沒有時間時取現在。
     *   - 落地時長只在實體牌牆時計入。
     *   - 擲骰時長在沒有擲骰、沒有擲骰項目、擲骰此刻已失敗或牌牆失敗時為 0，其他計入完整時長；之後擲骰才失敗時不改變時間軸。
     * - 等 holds 與牌牆結果之後，再等到 [OpeningPresentationTicks.earliestDealTick] 才擺放。發牌動畫的開始時間以錨點計算，
     *   不受晚擺放影響；沒有實體牌牆又沒有擲骰時，發牌動畫跟著晚一個 tick 開始。
     * - 擺放的寫入在一個效果區段內，條件是仍是這個開局。
     *
     * @param context 項目的佇列環境。
     * @param control 開局控制。
     * @param deal 發牌內容。
     * @param awaitHolds 等待 holds。
     */
    private suspend fun runDeal(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        deal: InitialDeal,
        awaitHolds: suspend () -> Unit,
    ) {
        awaitHolds()
        val wall = control.wall.await()
        val server = context.world.server
        OpeningPresentationTicks.earliestDealTick(wall)?.let { tick ->
            tableContexts.resolve(server, control.venueId, "publishInitialDeal")?.let { resolved -> worldTickWaiter.await(resolved.world, tick) }
        }
        lifecycle.ownedEffect(context, control) { presentDeal(server, control, deal, wall) }
    }

    /**
     * 初次發牌在 holds 與牌牆結果之後的寫入，見 [runDeal]。在效果區段內呼叫。
     *
     * @param server 項目擷取的伺服器。
     * @param control 開局控制。
     * @param deal 發牌內容。
     * @param wall 牌牆結果。
     */
    private fun presentDeal(server: MinecraftServer, control: OpeningControl, deal: InitialDeal, wall: WallOutcome) {
        val gameId = control.venueId
        val matchId = control.matchId
        val openingGeneration = control.openingGeneration
        val tableState = deal.tableState
        if (presentedTables.ofMatch(gameId, matchId)?.isLaterThan(openingGeneration, tableState.roundSerial) == true) {
            logger.debug("Skipped an initial deal older than the presented table: gameId={} roundSerial={}", gameId, tableState.roundSerial)
            return
        }
        presentedTables[gameId] = PresentedTable(matchId, openingGeneration, tableState, arrangement = null)
        val resolved = tableContexts.resolve(server, gameId, "publishInitialDeal") ?: return
        val physical = wall is WallOutcome.Started
        val anchor = when (wall) {
            is WallOutcome.Started -> wall.time
            is WallOutcome.NoWall -> wall.time
            is WallOutcome.Failed -> wall.time ?: resolved.world.gameTime
        }
        val landingTicks = if (physical) control.wallDropTicks else 0
        val diceCounted = deal.openingDiceCounts.isNotEmpty() && control.diceAdmitted && control.dice.get() != DiceOutcome.Failed && wall !is WallOutcome.Failed
        val openingEndGameTime = anchor + MahjongDiceRollTimeline.totalTicks(if (diceCounted) deal.openingDiceCounts else emptyList(), landingTicks)
        val opening = if (physical) control.wallOpening else null
        // 沒有實體牌牆時，牌位都以沒有牌牆計算，不用權威布局。
        val geometryState = if (physical) tableState else tableState.copy(physicalWallLayout = null)
        // 發牌途中牌牆還是發牌前的樣子，手牌讓開發牌前的完整牌牆；發完牌後空出的位置等之後的排位再讓回來。
        val dealWallReach = if (!physical) {
            emptySet()
        } else {
            buildSet {
                addAll(arranger.roundWallReach(tableState))
                opening?.assemblyStructure?.values?.mapTo(this) { position -> TileWallPlacement(position) }
                addAll(opening?.finalLayout?.placements?.values.orEmpty())
            }
        }
        val dealWallClearance = arranger.wallClearance(geometryState, dealWallReach)
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(tableState.players.size)
        val presentation = MahjongInitialDealPresentation(
            tableId = gameId,
            matchId = control.matchId,
            tableLocation = resolved.location,
            tableFacing = resolved.facing,
            seatLayout = seatLayout,
            tileLayout = arranger.tileLayoutFor(tableState),
            handTileIdsBySeatIndex = deal.handTileIdsBySeatIndex,
            postFlipHandTileIdsBySeatIndex = tableState.players.withIndex().associate { (seatIndex, player) ->
                seatIndex to player.hand.tiles.map { it.id }
            },
            dealerSeatIndex = tableState.dealerIndex,
            // 配牌時各座位還沒有副露與移出的牌，不需要避開其他座位的牌。
            handShiftBySeatIndex = deal.handTileIdsBySeatIndex.mapValues { (seatIndex, tileIds) ->
                MahjongPlayerAreaLayout.handShift(
                    tileLayout = arranger.tileLayoutFor(tableState),
                    wallClearance = dealWallClearance?.forSeat(seatLayout, seatIndex),
                    otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
                    melds = emptyList(),
                    setAsideTileCount = 0,
                    standingTileCount = tileIds.size,
                    playerCount = tableState.players.size,
                )
            },
            tilePoseStates = arranger.tilePoseStates(tableState, moduleRegistry.getModule(tableState.config)),
            dealBatchSizes = deal.dealBatchSizes,
            hasPhysicalWall = physical,
            extraLeadDelayTicks = (openingEndGameTime - resolved.world.gameTime).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        )
        val result = playerAreaPresenter.presentInitialDeal(presentation)
        // 之後的步驟從手牌實際擺放的位置接續比較，整排手牌才會一起滑到依這一局牌牆範圍排出的位置。
        val dealArrangement = arranger.arrange(resolved.location, resolved.facing, geometryState, emptyList(), dealWallReach)
        presentedTables.update(gameId) { presented ->
            if (presented.matchId == matchId && presented.openingGeneration == openingGeneration && presented.tableState === tableState && presented.arrangement == null) {
                presented.copy(arrangement = dealArrangement)
            } else {
                presented
            }
        }
        val totalTurnCount = deal.dealBatchSizes.size * tableState.players.size
        deal.handOrderSource?.let { source ->
            val flipAt = resolved.world.gameTime + presentation.extraLeadDelayTicks + MahjongTileMotionTimings.dealFlipStartDelayTicks(totalTurnCount)
            // 發牌開始時沒有本人排列，由共享呈現發牌；翻牌開始時換成發完的排列。
            handOrders.write(
                source = source,
                roundSerial = tableState.roundSerial,
                entriesByPlayer = tableState.players.associate { player ->
                    player.id to listOf(
                        PrivateHandOrderEntry(effectiveAt = resolved.world.gameTime, order = PrivateHandOrder(standing = emptyList(), drawnId = null, unsortedIds = emptyList())),
                        PrivateHandOrderEntry(effectiveAt = flipAt, order = PrivateHandOrderSteps.orderOf(player.id, player.hand, arrangement = null)),
                    )
                },
            )
        }
        val handFlipEndGameTime = resolved.world.gameTime + presentation.extraLeadDelayTicks +
            MahjongTileMotionTimings.dealAnimationTicks(totalTurnCount)
        if (opening != null && result != MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND) {
            val openingResult = tileWallPresenter.presentOpening(
                presentation = MahjongTileWallOpeningPresentation(opening, handFlipEndGameTime),
            )
            if (openingResult != MahjongTileWallPresentationResult.PRESENTED) {
                logger.warn("Initial wall opening gameId={} failed: result={}", gameId, openingResult)
            }
        }
        if (result != MahjongPlayerAreaPresentationResult.TABLE_NOT_FOUND) {
            presentCenterRowArrival(gameId, control.matchId, resolved, dealArrangement, arranger.tileLayoutFor(tableState).tileScale, handFlipEndGameTime)
        }
        resolved.tableState.extendPresentationUntil(handFlipEndGameTime)
        tableProps.present(server, gameId, control.matchId, tableState)
        tableOverlayCoordinator.showNow(
            world = resolved.world,
            tableId = gameId,
            matchId = control.matchId,
            controllerPos = resolved.location.toBlockPos(),
        )
        // 發牌清掉重擺整桌：從這裡到局況擺完都沒有新的中斷時，先前中斷的呈現已不影響桌面。
        val incompleteMark = ownership.outstanding.incompleteMark(gameId)
        timedWork.at(resolved.world, openingEndGameTime, gameId, matchId, openingGeneration, "publishInitialDeal") { childServer, game ->
            if (!openingControls.isCurrent(control)) return@at
            val current = tableContexts.resolve(childServer, gameId, "publishInitialDeal") ?: return@at
            roundAndPlayerInfo.present(gameId, game, current, tableState)
            ownership.outstanding.repairedSince(gameId, incompleteMark)
        }
    }

    /**
     * 一次初次發牌的發布內容。
     *
     * @property tableState 發牌完成後的桌況。
     * @property handTileIdsBySeatIndex 各座位依發牌順序的手牌。
     * @property dealBatchSizes 每輪發牌的張數。
     * @property openingDiceCounts 開局各次擲骰的骰子數。
     * @property handOrderSource 加入時捕捉的身分，手牌排列以它寫入。加入時沒有有效桌子來源為 null。
     */
    private class InitialDeal(
        val tableState: TableState,
        val handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        val dealBatchSizes: List<Int>,
        val openingDiceCounts: List<Int>,
        val handOrderSource: HandOrderSource?,
    )

    /**
     * 沒有實體牌牆時，開局就公開的牌（例如寶牌指示牌）在翻完手牌後落到桌子中央。砌牌牆時這些牌由牌牆翻開，不經過這裡。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param arrangement 開局的整桌擺放。
     * @param tileScale 這一桌規則的牌縮放倍率。
     * @param startGameTime 落下開始的遊戲時間。
     */
    private fun presentCenterRowArrival(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        arrangement: Map<Uuid, ArrangedTile>,
        tileScale: Double,
        startGameTime: Long,
    ) {
        arrangement.values.filter { it.row.group == TableTileArrangement.CENTER_ROW_GROUP }.forEachIndexed { index, arranged ->
            val existing = resolved.findTile(arranged.tileId, matchId)
            val tile = existing ?: spawnTableTile(spawnGateway, resolved.world, gameId, matchId, arranged.tileId, arranged.placement, tileScale) ?: return@forEachIndexed
            tile.assignToTable(gameId, matchId, arranged.tileId, tileScale)
            val motion = PlannedTileMotion(
                tileId = arranged.tileId,
                kind = if (existing == null) TileMotionKind.DROP else TileMotionKind.PLACE,
                fromRow = null,
                toRow = arranged.row,
                from = null,
                to = arranged.placement,
                fromPose = null,
                toPose = arranged.pose,
            )
            TileAnimationSteps.schedulePlannedMotion(tile, motion, startGameTime, playLandingSound = index == 0)
        }
    }
}
