package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.ResolvedTableContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentationBatch
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableTileArranger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.MahjongTileWallPresenter
import net.minecraft.server.MinecraftServer
import java.util.concurrent.atomic.AtomicReference
import kotlin.uuid.Uuid

/**
 * 牌牆的呈現：開局的牌牆項目，以及恢復桌況時在桌上直接重建或清除牌牆。
 *
 * 開局的牌牆項目在呈現前做一次重設：換成新的一場時重設兩條呈現時間軸，並履行前一個開局留下、轉給這個開局的清理（例如它的骰子與
 * 桌中央預約），見 [resetOpening]。同一場換局不重設時間軸。
 *
 * @property serverHolder 目前運行中的 server，只供加入佇列之前判斷伺服器是否運行。
 * @property ownership 呈現工作的場次歸屬與加入呈現佇列的入口。
 * @property openingControls 各場地開局的座位、牌牆、擲骰、發牌之間的依賴與共用資料。
 * @property lifecycle 開局控制的取得與確認，以及開局結束時的桌中央預約與骰子清除。
 * @property tableContexts 解析桌子所在的世界與方塊實體。
 * @property tileWallPresenter 正式牌牆的實際呈現邏輯。
 * @property tablePropPresenter 規則桌面物件的桌中央預約。
 * @property restoreDebts 桌中央預約移除物件後欠重擺的桌子。
 * @property arranger 依桌況算出牌牆的桌邊對應與牌的尺寸。
 * @property worldTickWaiter 等待牌牆可以擺放的世界 tick。
 */
class OpeningWallPresentation(
    private val serverHolder: ServerHolder,
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
    private val openingControls: OpeningControls,
    private val lifecycle: OpeningLifecycle,
    private val tableContexts: TableContextResolver,
    private val tileWallPresenter: MahjongTileWallPresenter,
    private val tablePropPresenter: TablePropPresenter,
    private val restoreDebts: TablePropRestoreDebts,
    private val arranger: TableTileArranger,
    private val worldTickWaiter: WorldTickWaiter,
) {
    /** 略過與呈現失敗的診斷記錄。 */
    private val logger = mahjongCraftLogger(OpeningWallPresentation::class)

    /**
     * 呈現牌牆。
     *
     * - 新開局（[isNewOpening]）是開局的牌牆項目，見 [publishOpeningWall]；[wall] 為 null 或沒有牌時是沒有實體牌牆的開局。
     * - 其他是靜態呼叫：非空內容在桌上直接重建牌牆，空內容清除桌上的牌牆。之後加入的工作開始時牌牆已經擺好。
     * - 清除牌牆時在加入準備內擷取這個開局的控制，執行時先退休它（清除這個開局的骰子、釋放桌中央預約並重擺），再清牌牆。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @param openingGeneration 這次呈現所屬的開局世代。
     * @param roundSerial 這次呈現所屬的局，與開局世代一起識別開局。
     * @param wall 本局實體牌牆的組裝格位與最終布局。沒有實體牌牆時為 null。
     * @param dealerSeatIndex 目前莊家的座位。
     * @param reservedWallTileIds [wall] 之中屬於規則保留區的牌。
     * @param openingDiceCounts 各輪的骰子數量。沒有擲骰時為空清單。
     * @param isNewOpening 這次是新開局還是恢復既有桌況。
     * @param revealedTileIds [reservedWallTileIds] 之中，牌牆建立當下就公開的牌。
     */
    fun publish(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        wall: OpeningWallStructure?,
        dealerSeatIndex: Int,
        reservedWallTileIds: Set<Uuid>,
        openingDiceCounts: List<Int>,
        isNewOpening: Boolean,
        revealedTileIds: Set<Uuid>,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishWallStructure)", gameId)
            return
        }
        val physicalWall = wall?.takeIf { it.assemblyStructure.isNotEmpty() }
        val content = physicalWall?.let { structure ->
            WallContent(
                structure = structure,
                dealerSeatIndex = dealerSeatIndex,
                reservedWallTileIds = reservedWallTileIds,
                openingDiceCounts = openingDiceCounts,
                revealedTileIds = revealedTileIds,
            )
        }
        // 各維度共用同一個遊戲時間，所以送出時讀主世界即可。
        val publishedTick = serverHolder.current()?.overworld()?.gameTime
        when {
            isNewOpening -> publishOpeningWall(gameId, matchId, openingGeneration, roundSerial, content, publishedTick)
            content == null -> ownership.launch(
                venueId = gameId,
                matchId = matchId,
                openingGeneration = openingGeneration,
                operation = "clearWallStructure",
                blocksTable = true,
                capture = { openingControls.find(gameId, matchId, openingGeneration, roundSerial) },
            ) { world, captured, _ ->
                captured?.let(openingControls::retire)
                tableContexts.resolve(world.server, gameId, "clearWallStructure")?.let { resolved -> tileWallPresenter.clear(gameId, matchId, resolved.location) }
            }
            else -> ownership.launch(gameId, matchId, openingGeneration, "publishWallStructure", blocksTable = true) { world, game ->
                val resolved = tableContexts.resolve(world.server, gameId, "publishWallStructure") ?: return@launch
                if (resolved.tableState.presentedMatchId != matchId) resolved.tableState.beginMatch(matchId)
                val result = tileWallPresenter.present(wallPresentation(gameId, matchId, resolved, game.tableState, content, animateOpening = false))
                if (result != MahjongTileWallPresentationResult.PRESENTED) {
                    logger.warn("Static tile wall presentation gameId={} failed: result={}", gameId, result)
                }
            }
        }
    }

    /**
     * 加入開局的牌牆項目，它在這個開局沒有座位項目時建立開局控制。
     *
     * - 加入時同一個開局已有牌牆項目就不加入。
     * - 開始時（第一個掛起點前）：這個開局沒有座位項目時把座位記為沒有；記錄落地時長；實體牌牆有擲骰時登記這個開局待生效的桌中央預約，
     *   待生效的預約不影響桌上物件。
     * - 等座位結果、holds，前後各確認一次仍是這個開局；不論座位結果，仍是這個開局就繼續。
     * - 一次性重設：換場時推進桌子的場次，再履行繼承的清理，見 [resetOpening]。
     * - 實體牌牆：呈現前讓預約生效（移除桌中央的物件）；呈現成功時記錄開門資料並把預約交給擲骰。
     * - 沒有實體牌牆：清除桌上的牌牆。
     * - 結算時牌牆結果尚未設定就記為失敗，釋放沒有交出的預約。
     * - 結算時還沒有做重設（例如在重設之前被取消，或解析不到桌子）就當場履行繼承的清理：只有牌牆項目會做重設，
     *   不等之後的開局。
     * - 在一批呈現（[PresentationBatch]）中被接受時，這一批結束還沒有擲骰或發牌項目被接受（例如之後的一步被拒或丟出例外），
     *   就排入一份工作關閉預約槽並釋放槽中的預約，不讓桌中央一直空著等下一次開局。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 開局的局。
     * @param content 實體牌牆的內容。沒有實體牌牆時為 null。
     * @param publishedTick 送出開局時的世界 tick。伺服器沒有執行時為 null，不等待。
     */
    private fun publishOpeningWall(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        content: WallContent?,
        publishedTick: Long?,
    ) {
        val reservation = AtomicReference<RetirementObligation?>()
        var admitted: OpeningControl? = null
        val accepted = ownership.submitOpening(gameId, matchId, "publishWallStructure", blocksTable = true) {
            val control = lifecycle.install(gameId, matchId, openingGeneration, roundSerial) ?: return@submitOpening null
            if (control.wallAdmitted) {
                logger.warn("Skipped a second opening wall of the same opening: gameId={} generation={}", gameId, openingGeneration)
                return@submitOpening null
            }
            admitted = control
            OpeningAdmission(
                body = { context, awaitHolds -> runOpeningWall(context, control, content, reservation, publishedTick, awaitHolds) },
                settlement = listOf(
                    PresentationSettlementAction("fail the wall outcome", worldAffine = false) {
                        control.wall.complete(WallOutcome.Failed(time = null))
                    },
                    PresentationSettlementAction("release the center reservation kept by the wall", worldAffine = true) {
                        reservation.getAndSet(null)?.let { kept -> openingControls.fulfil(control, kept) }
                    },
                    PresentationSettlementAction("settle the inherited cleanup the wall did not reset", worldAffine = true) {
                        openingControls.settleWithoutReset(control)
                    },
                ),
                publish = { openingControls.admit(control) { wallAdmitted = true } },
            )
        }
        val control = admitted
        if (accepted && control != null && content?.openingDiceCounts?.isNotEmpty() == true) {
            PresentationBatch.current()?.onSealed { releaseUnclaimedReservation(control) }
        }
    }

    /**
     * 一批開局項目結束時，牌牆之後沒有擲骰或發牌項目被接受，就排入一份工作關閉預約槽並釋放槽中的預約，見 [publishOpeningWall]。
     *
     * - 工作排在牌牆項目之後；牌牆還沒放入預約時關閉的槽讓牌牆在結算時自己釋放。
     * - 佇列不接受時由退休清理預約。
     *
     * @param control 牌牆項目的開局控制。
     */
    private fun releaseUnclaimedReservation(control: OpeningControl) {
        if (control.diceAdmitted || control.dealAdmitted) return
        ownership.launchForVenue(control.venueId, "releaseUnclaimedCenterReservation") { _ ->
            openingControls.closeUnclaimedReservation(control)?.let { kept -> openingControls.fulfil(control, kept) }
        }
    }

    /**
     * 開局牌牆項目的本體。等座位之前與 holds 之後各一個效果區段，條件是仍是這個開局；兩次等待之間只讀確認。
     * holds 之後再等到 [OpeningPresentationTicks.earliestWallTick] 才擺放牌牆。
     *
     * @param context 項目的佇列環境。
     * @param control 開局控制。
     * @param content 實體牌牆的內容。沒有實體牌牆時為 null。
     * @param reservation 牌牆持有、尚未交給擲骰的桌中央預約。
     * @param publishedTick 送出開局時的世界 tick。為 null 時不等待。
     * @param awaitHolds 等待 holds。
     */
    private suspend fun runOpeningWall(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        content: WallContent?,
        reservation: AtomicReference<RetirementObligation?>,
        publishedTick: Long?,
        awaitHolds: suspend () -> Unit,
    ) {
        val server = context.world.server
        val started = lifecycle.ownedEffect(context, control) {
            if (!control.seatAdmitted) control.seat.complete(SeatOutcome.None)
            if (content != null) {
                control.wallDropTicks = MahjongTileMotionTimings.wallDropAnimationTicks(content.longestSideStacks)
                if (content.openingDiceCounts.isNotEmpty()) {
                    val release = lifecycle.centerReservation(control, server)
                    if (openingControls.publishResource(control, release)) {
                        reservation.set(release)
                        tablePropPresenter.reserveCenterPending(lifecycle.centerReservationOf(control))
                    }
                }
            }
        }
        if (!started) return
        control.seat.await()
        if (lifecycle.ownedOpening(control) == null) return
        awaitHolds()
        publishedTick?.let { tick ->
            tableContexts.resolve(server, control.venueId, "publishWallStructure")?.let { resolved ->
                worldTickWaiter.await(resolved.world, OpeningPresentationTicks.earliestWallTick(tick))
            }
        }
        lifecycle.ownedEffect(context, control) { game -> presentOpeningWall(server, control, game, content, reservation) }
    }

    /**
     * 開局牌牆在 holds 之後的寫入，見 [runOpeningWall]。在效果區段內呼叫。
     *
     * @param server 項目擷取的伺服器。
     * @param control 開局控制。
     * @param game 確認過的對局。
     * @param content 實體牌牆的內容。沒有實體牌牆時為 null。
     * @param reservation 牌牆持有、尚未交給擲骰的桌中央預約。
     */
    private fun presentOpeningWall(
        server: MinecraftServer,
        control: OpeningControl,
        game: Game,
        content: WallContent?,
        reservation: AtomicReference<RetirementObligation?>,
    ) {
        val gameId = control.venueId
        val resolved = tableContexts.resolve(server, gameId, "publishWallStructure") ?: return
        if (!resetOpening(control, resolved)) return
        if (content == null) {
            tileWallPresenter.clear(gameId, control.matchId, resolved.location)
            control.wall.complete(WallOutcome.NoWall(resolved.world.gameTime))
            return
        }
        if (reservation.get() != null) {
            // 生效會移除桌中央的物件，先記下這張桌子欠一次重擺。
            restoreDebts.owe(gameId, control.matchId)
            tablePropPresenter.activateCenter(lifecycle.centerReservationOf(control))
        }
        val wallStartGameTime = resolved.world.gameTime
        val presentation = wallPresentation(gameId, control.matchId, resolved, game.tableState, content, animateOpening = true)
        val result = tileWallPresenter.present(presentation)
        if (result != MahjongTileWallPresentationResult.PRESENTED) {
            control.wall.complete(WallOutcome.Failed(resolved.world.gameTime))
            error("Tile wall presentation failed: $result")
        }
        control.wallOpening = presentation
        control.wall.complete(WallOutcome.Started(wallStartGameTime))
        reservation.get()?.let { kept -> if (openingControls.fillReservation(control, kept)) reservation.set(null) }
    }

    /**
     * 開局的一次性重設，在牌牆呈現之前執行。
     *
     * - 桌子呈現的場次與開局不同時推進桌子的場次並重設時間軸；控制已不是目前的開局就不推進，牌牆放棄。
     * - 履行 [control] 全部的義務：從前一個控制繼承的骰子清除與預約釋放，各自只作用於所屬的場次。每項完成才移除，
     *   失敗的留給之後的控制重試。
     *
     * @param control 開局控制。
     * @param resolved 已解析的桌子與世界。
     * @return 可以繼續呈現時為 true。
     */
    private fun resetOpening(control: OpeningControl, resolved: ResolvedTableContext): Boolean {
        if (control.resetDone) return true
        if (resolved.tableState.presentedMatchId != control.matchId) {
            if (!openingControls.isCurrent(control)) return false
            resolved.tableState.beginMatch(control.matchId)
            logger.debug("Table presentation reset for a new match: gameId={} matchId={}", control.venueId, control.matchId)
        }
        openingControls.obligations(control).forEach { obligation -> openingControls.fulfil(control, obligation) }
        openingControls.markResetDone(control)
        return true
    }

    /**
     * 建立牌牆呈現。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 請求所屬的場次。
     * @param resolved 已解析的桌子與世界。
     * @param state 提供桌邊對應與牌位配置的桌況。
     * @param content 實體牌牆的內容。
     * @param animateOpening 是否播放開局的牌牆動畫。
     * @return 牌牆呈現。
     */
    private fun wallPresentation(
        gameId: Uuid,
        matchId: Uuid,
        resolved: ResolvedTableContext,
        state: TableState,
        content: WallContent,
        animateOpening: Boolean,
    ): MahjongTileWallPresentation = MahjongTileWallPresentation(
        tableId = gameId,
        matchId = matchId,
        tableLocation = resolved.location,
        tableFacing = resolved.facing,
        sideLayout = arranger.wallSideLayout(state, content.dealerSeatIndex),
        tileLayout = arranger.tileLayoutFor(state),
        assemblyStructure = content.structure.assemblyStructure,
        finalLayout = content.structure.layout,
        reservedWallTileIds = content.reservedWallTileIds,
        openingDiceCounts = content.openingDiceCounts,
        animateOpening = animateOpening,
        revealedTileIds = content.revealedTileIds,
    )

    /**
     * 實體牌牆的發布內容。
     *
     * @property structure 組裝與最終布局。
     * @property dealerSeatIndex 莊家座位。
     * @property reservedWallTileIds 規則保留區的牌。
     * @property openingDiceCounts 開局各次擲骰的骰子數。
     * @property revealedTileIds 保留區中公開的牌。
     */
    private class WallContent(
        val structure: OpeningWallStructure,
        val dealerSeatIndex: Int,
        val reservedWallTileIds: Set<Uuid>,
        val openingDiceCounts: List<Int>,
        val revealedTileIds: Set<Uuid>,
    ) {
        /** 最長一面的墩數。 */
        val longestSideStacks: Int = structure.assemblyStructure.values.maxOfOrNull { position -> position.stack + 1 } ?: 0
    }
}
