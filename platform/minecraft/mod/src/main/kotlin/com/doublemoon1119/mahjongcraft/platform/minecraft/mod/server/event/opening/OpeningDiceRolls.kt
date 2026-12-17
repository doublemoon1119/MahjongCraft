package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening

import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDicePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresentationResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollPresenter
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceRollTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.ResolvedTableContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.TableContextResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.OpeningAdmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationEntryContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.PresentationSettlementAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import java.util.concurrent.atomic.AtomicReference
import kotlin.random.Random
import kotlin.uuid.Uuid

/**
 * 開局的擲骰項目：等牌牆結果之後依序擺出每一次投擲，並在結算時清除這個開局的骰子與桌中央預約。
 *
 * @property serverHolder 目前運行中的 server，只供加入佇列之前判斷伺服器是否運行。
 * @property ownership 呈現工作的場次歸屬與加入呈現佇列的入口。
 * @property openingControls 各場地開局的座位、牌牆、擲骰、發牌之間的依賴與共用資料。
 * @property lifecycle 開局控制的確認與開局結束時的清除。
 * @property tableContexts 解析桌子所在的世界與方塊實體。
 * @property worldTickWaiter 等待指定世界時間的工具。
 * @property activeDiceRolls 仍有效的投擲。每次投擲擺出骰子之前登記。
 * @property diceRollPresenter 正式擲骰的實際呈現邏輯。
 */
class OpeningDiceRolls(
    private val serverHolder: ServerHolder,
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
    private val openingControls: OpeningControls,
    private val lifecycle: OpeningLifecycle,
    private val tableContexts: TableContextResolver,
    private val worldTickWaiter: WorldTickWaiter,
    private val activeDiceRolls: ActiveDiceRolls,
    private val diceRollPresenter: MahjongDiceRollPresenter,
) {
    /** 略過與等待狀態的診斷記錄。 */
    private val logger = mahjongCraftLogger(OpeningDiceRolls::class)

    /**
     * 加入開局的擲骰項目，並把牌牆落地的等待時間加入骰子動畫。沒有擲骰時不加入。
     *
     * - 加入時同一個開局必須已有牌牆項目，且還沒有擲骰項目；否則不加入。
     * - 等 holds 與牌牆結果，再確認仍是這個開局：
     *   - 實體牌牆：以牌牆開始時間為錨點，先等落地。
     *   - 沒有實體牌牆：以清牆完成的時間為錨點，不等落地。
     *   - 牌牆失敗：不擲骰。
     * - 每次等待之後確認仍是這個開局，不符就停止。
     * - 每次投擲擺出之前產生投擲識別碼與實體識別碼，記到控制上並登記為有效，見 [runRolls]。
     * - 結算時擲骰結果尚未設定就記為失敗；關閉桌中央預約槽並履行其中的預約（先清除這個開局的骰子再釋放）；再履行清除骰子的資源。
     *   兩者都只作用於這個開局記下的投擲，已轉移或已履行時不重複。
     *
     * @param gameId 桌子識別碼。
     * @param matchId 開局所屬場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 開局的局。
     * @param rolls 依順序的擲骰。
     */
    fun publish(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        rolls: List<OpeningDiceRoll>,
    ) {
        if (serverHolder.current() == null) {
            logger.debug("Skipped a table presentation for game {} because the server is not running (step: publishOpeningRolls)", gameId)
            return
        }
        if (rolls.isEmpty()) return
        val diceResource = AtomicReference<RetirementObligation?>()
        ownership.submitOpening(gameId, matchId, "publishOpeningRolls", blocksTable = true) {
            val control = openingControls.find(gameId, matchId, openingGeneration, roundSerial)?.takeIf { it.wallAdmitted && !it.diceAdmitted }
            if (control == null) {
                logger.warn("Skipped opening dice without a wall of the same opening: gameId={} generation={}", gameId, openingGeneration)
                return@submitOpening null
            }
            OpeningAdmission(
                body = { context, awaitHolds ->
                    try {
                        runRolls(context, control, rolls, diceResource, awaitHolds)
                    } finally {
                        control.dice.compareAndSet(null, DiceOutcome.Failed)
                    }
                },
                settlement = listOf(
                    PresentationSettlementAction("fail the dice outcome", worldAffine = false) { control.dice.compareAndSet(null, DiceOutcome.Failed) },
                    PresentationSettlementAction("close the center reservation", worldAffine = true) {
                        openingControls.closeReservation(control)?.let { reservation -> openingControls.fulfil(control, reservation) }
                    },
                    PresentationSettlementAction("clear the opening dice", worldAffine = true) {
                        diceResource.get()?.let { resource -> openingControls.fulfil(control, resource) }
                    },
                ),
                publish = { openingControls.admit(control) { diceAdmitted = true } },
            )
        }
    }

    /**
     * 擲骰項目的本體。
     *
     * - 每次投擲擺出之前產生投擲識別碼與骰子、結果舞台的實體識別碼，記到控制上（第一次一併發布清除骰子的資源），再登記為有效。
     *   控制已不是目前的開局時不記也不擺，結束項目。
     * - 下一次投擲擺出之前，前一次投擲改為無效；骰子呈現器也會替換前一次的骰子與結果舞台。
     * - 每次投擲的記錄與擺出、最後記為成功各在一個效果區段內，條件是仍是這個開局；等待之間只讀確認。
     *
     * @param context 項目的佇列環境。
     * @param control 開局控制。
     * @param rolls 依順序的擲骰。
     * @param diceResource 第一次記錄投擲時建立的清除骰子資源，結算時履行。
     * @param awaitHolds 等待 holds。
     */
    private suspend fun runRolls(
        context: PresentationEntryContext<MinecraftPresentationServerThread>,
        control: OpeningControl,
        rolls: List<OpeningDiceRoll>,
        diceResource: AtomicReference<RetirementObligation?>,
        awaitHolds: suspend () -> Unit,
    ) {
        val gameId = control.venueId
        awaitHolds()
        val wall = control.wall.await()
        val game = lifecycle.ownedOpening(control) ?: return
        val (timelineAnchor, landingTicks) = when (wall) {
            is WallOutcome.Started -> wall.time to control.wallDropTicks
            is WallOutcome.NoWall -> wall.time to 0
            is WallOutcome.Failed -> return
        }
        val resolved = tableContexts.resolve(context.world.server, gameId, "publishOpeningRolls") ?: return
        val timeline = MahjongDiceRollTimeline.segments(rolls.map { it.dice.values.size }, landingTicks)
        val state = game.tableState
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size)
        var previousRollKey: Uuid? = null
        rolls.zip(timeline).forEach { (roll, segment) ->
            worldTickWaiter.await(resolved.world, timelineAnchor + segment.startOffsetTicks)
            var recorded = false
            lifecycle.ownedEffect(context, control) {
                recorded = presentRoll(control, resolved, state, seatLayout, roll, diceResource, previousRollKey)?.also { previousRollKey = it } != null
            }
            if (!recorded) return
            worldTickWaiter.await(resolved.world, timelineAnchor + segment.endOffsetTicks)
            if (!lifecycle.mayContinue(control)) return
        }
        lifecycle.ownedEffect(context, control) { control.dice.compareAndSet(null, DiceOutcome.Succeeded) }
    }

    /**
     * 記錄並擺出一次投擲，見 [runRolls]。在效果區段內呼叫。
     *
     * @param control 開局控制。
     * @param resolved 已解析的桌子與世界。
     * @param state 開局的桌況。
     * @param seatLayout 座位配置。
     * @param roll 這一次投擲。
     * @param diceResource 第一次記錄投擲時建立的清除骰子資源。
     * @param previousRollKey 前一次投擲的識別碼。第一次投擲時為 null。
     * @return 這一次投擲的識別碼。控制已不是目前的開局而沒有記錄時為 null。
     */
    private fun presentRoll(
        control: OpeningControl,
        resolved: ResolvedTableContext,
        state: TableState,
        seatLayout: MahjongTableSeatLayout,
        roll: OpeningDiceRoll,
        diceResource: AtomicReference<RetirementObligation?>,
        previousRollKey: Uuid?,
    ): Uuid? {
        val gameId = control.venueId
        val actorSeatIndex = state.players.indexOfFirst { it.id == roll.playerId }
        check(actorSeatIndex >= 0) { "Opening dice roll actor is not seated: ${roll.playerId}" }
        val rollKey = Uuid.random()
        val stageEntityId = Uuid.random()
        val dice = roll.dice.values.map { point ->
            MahjongDicePresentation(
                point = point,
                animationSeed = Random.nextLong(),
                entityId = Uuid.random(),
            )
        }
        val rolled = RolledDice(rollKey = rollKey, location = resolved.location, entityIds = dice.map(MahjongDicePresentation::entityId) + stageEntityId)
        val recorded = openingControls.recordRoll(control, rolled) {
            lifecycle.diceResource(control).also(diceResource::set)
        }
        if (!recorded) return null
        previousRollKey?.let(activeDiceRolls::invalidate)
        activeDiceRolls.registerFormal(rollKey = rollKey, tableId = gameId, matchId = control.matchId)
        val presentation = MahjongDiceRollPresentation(
            tableId = gameId,
            matchId = control.matchId,
            tableLocation = resolved.location,
            tableFacing = resolved.facing,
            throwSide = seatLayout.sideOf(actorSeatIndex),
            rollSequence = openingControls.rollSequence(control, roll.rollIndex),
            dice = dice,
            rollKey = rollKey,
            stageEntityId = stageEntityId,
            extraLeadDelayTicks = 0,
        )
        val result = diceRollPresenter.present(presentation)
        if (result == MahjongDiceRollPresentationResult.SPAWN_FAILED) {
            error("Dice roll presentation failed to spawn")
        }
        return rollKey
    }
}
