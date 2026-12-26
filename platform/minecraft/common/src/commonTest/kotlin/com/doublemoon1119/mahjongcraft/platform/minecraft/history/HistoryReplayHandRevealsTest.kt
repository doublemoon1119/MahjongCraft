package com.doublemoon1119.mahjongcraft.platform.minecraft.history

import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRuleEffectIds
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayFactDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayIdentityDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayMeldDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayPlayerIdentityDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayPlayerStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayTransactionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryReplayWinningHandDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundOutcomeDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundPositionDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundStateDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryWinnerDetailsDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.MeldTypeDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.WindDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.MatchRoundPhaseDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.MatchRoundPositionDto
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.celebration.HandRevealSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongMeldTileGroup
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.MahjongTileMotionTimings
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileRevealFlipSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證牌譜回放的攤牌判斷與共用的倒牌步驟。 */
class HistoryReplayHandRevealsTest {
    /** 判定倒牌的胡牌從那一步之後倒牌，不記手牌的胡牌不倒。之後有人出手時倒牌收起來，下一次胡牌只倒新的贏家。 */
    @Test
    fun `winners stay revealed until play continues`() {
        val transactions = listOf(
            transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9)),
            continuation(index = 1, roundContinues = false, revealsWinnerHands = true),
            transaction(index = 2, winner(seat = 2, standing = emptyList(), winningTile = null)),
            HistoryReplayTransactionDto(
                index = 3,
                occurredAtEpochMillis = 0L,
                isOpening = false,
                declaredTileCountAfter = 0,
                facts = listOf(
                    element = HistoryReplayFactDto.KnownAction(
                        typeKey = "test:action",
                        actorSeat = 0,
                        actionType = "test:draw",
                        directTiles = emptyList(),
                        revealedTiles = emptyList(),
                        extensionTypeId = null,
                    ),
                ),
            ),
            transaction(index = 4, winner(seat = 3, standing = listOf(5), winningTile = null)),
            continuation(index = 5, roundContinues = false, revealsWinnerHands = true),
        )
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(transactions, step = 0))
        assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.revealedWinners(transactions, step = 1))
        assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.revealedWinners(transactions, step = 2))
        assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.revealedWinners(transactions, step = 3))
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(transactions, step = 4))
        assertEquals(mapOf(3 to null), HistoryReplayHandReveals.revealedWinners(transactions, step = 5))
    }

    /** 胡牌之後對局在判定前中止時不倒牌：對局中也沒有演出。 */
    @Test
    fun `a win without a decision is not laid down`() {
        val transactions = listOf(transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9)))
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(transactions, step = 1))
    }

    /** 同一局先有倒牌的胡牌、再有不倒牌的胡牌：前一次在自己的步驟倒下、繼續時收起來，後一次的任何一步都不倒。 */
    @Test
    fun `a revealed win followed by a hidden win is laid down only at its own step`() {
        val transactions = listOf(
            transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9)),
            continuation(index = 1, roundContinues = true, revealsWinnerHands = true),
            transaction(index = 2, winner(seat = 2, standing = listOf(5, 6), winningTile = 7)),
            continuation(index = 3, roundContinues = true, revealsWinnerHands = false),
        )
        assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.revealedWinners(transactions, step = 1))
        (2..4).forEach { step -> assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(transactions, step), "step $step") }
    }

    /** 規則不攤牌的胡牌不倒，例如血流成河。前一次胡牌的倒牌也已經在它判定本局繼續時收起來。 */
    @Test
    fun `a win decided not to show the hand is not laid down`() {
        val transactions = listOf(
            transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9)),
            continuation(index = 1, roundContinues = true, revealsWinnerHands = false),
            transaction(index = 2, winner(seat = 2, standing = listOf(5, 6), winningTile = 7)),
            continuation(index = 3, roundContinues = true, revealsWinnerHands = false),
        )
        (0..4).forEach { step -> assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(transactions, step), "step $step") }
    }

    /** 規則不攤牌的胡牌只列出和牌張，到移走和牌張的那一步為止。沒有移牌的規則到判定本局繼續為止。 */
    @Test
    fun `a win decided not to show the hand keeps its winning tile until it moves away`() {
        val win = transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9))
        val decision = continuation(index = 1, roundContinues = true, revealsWinnerHands = false)
        val setAside = HistoryReplayFactDto.RuleEffect("test:effect", BuiltInRuleEffectIds.WON_TILE_SET_ASIDE, outcome = null)
        val moved = listOf(win, decision, decision.copy(index = 2, facts = listOf(setAside)))
        assertEquals(emptyMap(), HistoryReplayHandReveals.standingWinners(moved, step = 0))
        (1..2).forEach { step -> assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.standingWinners(moved, step), "step $step") }
        assertEquals(emptyMap(), HistoryReplayHandReveals.standingWinners(moved, step = 3))

        assertEquals(emptyMap(), HistoryReplayHandReveals.standingWinners(listOf(win, decision), step = 2))
        val revealed = listOf(win, continuation(index = 1, roundContinues = true, revealsWinnerHands = true))
        assertEquals(emptyMap(), HistoryReplayHandReveals.standingWinners(revealed, step = 1))
    }

    /** 倒牌的胡牌在判定本局繼續的那一步收起來，例如血戰到底。判定本局結束時一直倒著。 */
    @Test
    fun `a laid down hand is put away when the round continues`() {
        val continuing = listOf(
            transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9)),
            continuation(index = 1, roundContinues = true, revealsWinnerHands = true),
        )
        assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.revealedWinners(continuing, step = 1))
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(continuing, step = 2))

        val ending = continuing.dropLast(1) + continuation(index = 1, roundContinues = false, revealsWinnerHands = true)
        assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.revealedWinners(ending, step = 2))
    }

    /** 規則接著把和牌張移到贏家面前時，倒牌到移牌的那一步才收起來。中間的規則選擇不影響，下一次出手之後的移牌不算。 */
    @Test
    fun `a laid down hand is put away with the step that moves the won tile`() {
        val win = transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9))
        val decision = continuation(index = 1, roundContinues = true, revealsWinnerHands = true)
        val setAside = HistoryReplayFactDto.RuleEffect("test:effect", BuiltInRuleEffectIds.WON_TILE_SET_ASIDE, outcome = null)
        val moved = listOf(win, decision, decision.copy(index = 2, facts = listOf(setAside)))
        assertEquals(mapOf(1 to 9), HistoryReplayHandReveals.revealedWinners(moved, step = 2))
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(moved, step = 3))

        val draw = HistoryReplayFactDto.KnownAction("test:action", 0, "test:draw", emptyList(), emptyList(), null)
        val unrelated = listOf(win, decision, decision.copy(index = 2, facts = listOf(draw)), decision.copy(index = 3, facts = listOf(setAside)))
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(unrelated, step = 2))
    }

    /** 每次胡牌只看自己的判定：前一次沒有判定時，不拿下一次胡牌的判定來用，下一次沒有記下手牌也一樣。 */
    @Test
    fun `each win follows its own decision`() {
        val transactions = listOf(
            transaction(index = 0, winner(seat = 1, standing = listOf(3, 4), winningTile = 9)),
            transaction(index = 1, winner(seat = 2, standing = listOf(5, 6), winningTile = 7)),
            continuation(index = 2, roundContinues = false, revealsWinnerHands = true),
        )
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(transactions, step = 1))
        assertEquals(mapOf(2 to 7), HistoryReplayHandReveals.revealedWinners(transactions, step = 2))

        val withoutHand = transactions.toMutableList().also { it[1] = transaction(index = 1, winner(seat = 2, standing = emptyList(), winningTile = null)) }
        assertEquals(emptyMap(), HistoryReplayHandReveals.revealedWinners(withoutHand, step = 2))
    }

    /** 自摸時停一下，自摸那張先倒，其餘的牌等它倒完再停一下才倒。榮和時理好後停一下全部一起倒。 */
    @Test
    fun `win timings follow the live game`() {
        val tsumo = HandRevealSteps.winTimings(isTsumo = true)
        val ron = HandRevealSteps.winTimings(isTsumo = false)
        val reorder = MahjongTileMotionTimings.WIN_POST_REORDER_DELAY_TICKS.toLong()
        val winningTileDelay = MahjongTileMotionTimings.WIN_WINNING_TILE_LAYDOWN_DELAY_TICKS.toLong()
        val laydown = MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS.toLong()
        val pause = MahjongTileMotionTimings.WIN_PRE_HAND_LAYDOWN_DELAY_TICKS.toLong()
        assertEquals(winningTileDelay, tsumo.winningTileLaydown)
        assertEquals(winningTileDelay + laydown + pause, tsumo.handLaydown)
        assertNull(ron.winningTileLaydown)
        assertEquals(reorder + pause, ron.handLaydown)
        assertEquals(ron.handLaydown + laydown, ron.end)
    }

    /** 已經是目標姿態的牌沒有動作。整組翻牌聲只放在真的要轉的牌中間那張。 */
    @Test
    fun `turning steps skip tiles already in place`() {
        assertTrue(HandRevealSteps.laydown(TilePose.FACE_UP, startTick = 10L, playSound = true).isEmpty())
        assertTrue(HandRevealSteps.conceal(TilePose.FACE_DOWN, startTick = 10L, playSound = true).isEmpty())
        assertEquals(4, HandRevealSteps.laydown(TilePose.UPRIGHT, startTick = 10L, playSound = true).size)
        assertEquals(2, HandRevealSteps.reorder(MahjongTileWallPlacement(0.0, 1.0, 0.0, 0f), startTick = 0L).size)
        assertEquals(3, HandRevealSteps.groupSoundIndex(listOf(TilePose.UPRIGHT, TilePose.FACE_UP, TilePose.FACE_UP, TilePose.UPRIGHT, TilePose.UPRIGHT)))
        assertNull(HandRevealSteps.groupSoundIndex(listOf(TilePose.FACE_UP)))
    }

    /** 同時翻開暗槓時，倒牌結束的時刻延到翻牌做完。沒有要翻的暗槓時照倒牌的時長。 */
    @Test
    fun `win timings wait for the closed kan flip`() {
        val plain = HandRevealSteps.winTimings(isTsumo = false)
        val flipping = HandRevealSteps.winTimings(isTsumo = false, flipsClosedKans = true)
        assertEquals(plain.handLaydown, flipping.handLaydown)
        assertEquals(flipping.handLaydown + TileRevealFlipSteps.DURATION_TICKS, flipping.end)
        assertTrue(flipping.end > plain.end)
    }

    /** 暗槓在手牌倒下的時刻起飛、在半空翻成牌面朝上，再落回原位。 */
    @Test
    fun `a closed kan tile flips in place when the hand lays down`() {
        val placement = MahjongTileWallPlacement(x = 1.5, y = 2.0, z = -3.25, yaw = 90f)
        val steps = HandRevealSteps.closedKanFlip(placement, startTick = 20L, size = MahjongTileSize.BASE, playSound = true)

        assertEquals(AnimationStep.WaitUntil(20L), steps.first())
        assertEquals(listOf(AnimationStep.Custom(TilePose.FACE_UP)), steps.filterIsInstance<AnimationStep.Custom<TilePose>>())
        assertEquals(AnimationStep.Teleport(placement.x, placement.y, placement.z, placement.yaw), steps.filterIsInstance<AnimationStep.Teleport>().last())
        assertEquals(TileRevealFlipSteps.DURATION_TICKS, steps.filterIsInstance<AnimationStep.PlayMotion>().sumOf { it.durationTicks })
        assertEquals(listOf(20L + TileRevealFlipSteps.LIFT_DURATION_TICKS), steps.filterIsInstance<AnimationStep.PlaySound>().map { it.playAtGameTime })
        assertTrue(HandRevealSteps.closedKanFlip(placement, startTick = 20L, size = MahjongTileSize.BASE, playSound = false).none { it is AnimationStep.PlaySound })
    }

    /** 只翻整組朝下的暗槓。只有兩端朝下的暗槓（規則公開暗槓時）與其他副露都不翻。 */
    @Test
    fun `only closed kans laid fully face down flip at a win`() {
        val hidden = meldGroup(MeldType.ClosedKan, ids = 1..4, faceDown = 1..4)
        val endsDown = meldGroup(MeldType.ClosedKan, ids = 5..8, faceDown = listOf(5, 8))
        val pon = meldGroup(MeldType.Pon, ids = 9..11, faceDown = emptyList())

        assertEquals(hidden.tileIds, HandRevealSteps.flippedClosedKanTileIds(listOf(endsDown, hidden, pon)))
        assertEquals(emptyList(), HandRevealSteps.flippedClosedKanTileIds(listOf(endsDown, pon)))
    }

    /** 牌譜回放中倒牌的贏家，整組朝下的暗槓也朝上。流局公開的手牌不翻暗槓。 */
    @Test
    fun `replayed winners show their hidden closed kans face up`() {
        val player = HistoryReplayPlayerStateDto(
            initialSeatIndex = 0,
            handTiles = listOf(20, 21),
            melds = listOf(
                HistoryReplayMeldDto(MeldTypeDto.ClosedKan, listOf(1, 2, 3, 4), null, null, faceDownTileIds = setOf(1, 2, 3, 4), publiclyRevealedTileIds = emptySet()),
                HistoryReplayMeldDto(MeldTypeDto.ClosedKan, listOf(5, 6, 7, 8), null, null, faceDownTileIds = setOf(5, 8), publiclyRevealedTileIds = setOf(5, 6, 7, 8)),
            ),
            lastDrawn = null,
            discards = emptyList(),
            score = 0,
            seatWind = WindDto.EAST,
            tileAreas = emptyList(),
        )
        assertEquals(listOf(1, 2, 3, 4), HistoryReplayHandReveals.flippedClosedKanTiles(player))

        val drawnWin = HistoryReplayHandReveals.handPoses(roundState(player), mapOf(0 to HandReveal.WinningTile(winningTile = 21)))
        assertEquals(mapOf(21 to TilePose.FACE_UP), drawnWin, "Only the winning tile lies down")

        val state = roundState(player)
        val won = HistoryReplayHandReveals.handPoses(state, mapOf(0 to HandReveal.Win(winningTile = null)))
        assertEquals(listOf(1, 2, 3, 4, 20, 21).associateWith { TilePose.FACE_UP }, won)
        val drawn = HistoryReplayHandReveals.handPoses(state, mapOf(0 to HandReveal.DrawRevealed))
        assertEquals(listOf(20, 21).associateWith { TilePose.FACE_UP }, drawn)
    }

    /**
     * 建立副露的擺放資料，牌的識別碼由數字產生。
     *
     * @param type 副露種類。
     * @param ids 組成副露的牌。
     * @param faceDown 朝下擺放的牌。
     * @return 副露的擺放資料。
     */
    private fun meldGroup(type: MeldType, ids: Iterable<Int>, faceDown: Iterable<Int>): MahjongMeldTileGroup {
        val tileIds = ids.map(HistoryReplayArrangement::tileId)
        val faceDownIds = faceDown.mapTo(mutableSetOf(), HistoryReplayArrangement::tileId)
        return MahjongMeldTileGroup(
            type = type,
            tileIds = tileIds,
            calledTileId = null,
            sourceDirection = RelativeDirection.Self,
            allTilesFaceDown = faceDownIds.size == tileIds.size,
            faceDownTileIds = faceDownIds,
        )
    }

    /**
     * 建立只有一位玩家的牌面。
     *
     * @param player 玩家的牌面。
     * @return 牌面。
     */
    private fun roundState(player: HistoryReplayPlayerStateDto): HistoryRoundStateDto = HistoryRoundStateDto(
        identity = HistoryReplayIdentityDto("match", "venue", listOf(HistoryReplayPlayerIdentityDto(0, "player", null))),
        roundNumber = 1,
        position = HistoryRoundPositionDto.Initial,
        tileCatalog = emptyList(),
        players = listOf(player),
        wallTiles = emptyList(),
        reservedTiles = emptyList(),
        currentPlayerSeat = 0,
        dealerSeat = 0,
        prevalentWind = WindDto.EAST,
        roundPosition = MatchRoundPositionDto(0, WindDto.EAST, 1, MatchRoundPhaseDto.REGULAR),
        comboCount = 0,
        finishedPlayerSeats = emptySet(),
        hasPendingReaction = false,
        hasPendingRobbingReaction = false,
        outcome = null,
        wallPlacements = null,
        discardOrder = emptyList(),
        tilePoses = emptyMap(),
        presentationNotes = null,
    )

    /**
     * 建立只有一筆胡牌後判定的交易。
     *
     * @param index 交易索引。
     * @param roundContinues 本局是否繼續。
     * @param revealsWinnerHands 前面的胡牌是否倒牌。
     * @return 交易。
     */
    private fun continuation(index: Int, roundContinues: Boolean, revealsWinnerHands: Boolean): HistoryReplayTransactionDto = HistoryReplayTransactionDto(
        index = index,
        occurredAtEpochMillis = 0L,
        isOpening = false,
        declaredTileCountAfter = 0,
        facts = listOf(HistoryReplayFactDto.WinContinuation("test:continuation", roundContinues, revealsWinnerHands)),
    )

    /**
     * 建立只有一筆胡牌結算的交易。
     *
     * @param index 交易索引。
     * @param winner 贏家。
     * @return 交易。
     */
    private fun transaction(index: Int, winner: HistoryWinnerDetailsDto): HistoryReplayTransactionDto = HistoryReplayTransactionDto(
        index = index,
        occurredAtEpochMillis = 0L,
        isOpening = false,
        declaredTileCountAfter = 0,
        facts = listOf(
            element = HistoryReplayFactDto.Completion(
                typeKey = "test:win",
                outcome = HistoryRoundOutcomeDto(
                    reasonId = "test:win",
                    beneficiarySeats = listOf(winner.seatIndex),
                    scoresBySeat = emptyMap(),
                    classification = null,
                    responsibleSeats = emptyList(),
                    transitionDirective = null,
                    nextDealerSeat = null,
                    scoreChangesBySeat = emptyMap(),
                    winnerDetails = listOf(winner),
                    earlierWinnerSeats = emptyList(),
                    winningTile = null,
                    settlementStatusIdsBySeat = emptyMap(),
                    paymentReasonsBySeat = emptyMap(),
                    roundTotal = emptyList(),
                ),
            ),
        ),
    )

    /**
     * 建立一位贏家。
     *
     * @param seat 初始座位。
     * @param standing 記下的立牌。空的代表不攤牌。
     * @param winningTile 和牌張。
     * @return 贏家詳情。
     */
    private fun winner(seat: Int, standing: List<Int>, winningTile: Int?): HistoryWinnerDetailsDto = HistoryWinnerDetailsDto(
        seatIndex = seat,
        detailFields = emptyList(),
        hand = HistoryReplayWinningHandDto(standingTiles = standing, winningTile = winningTile),
    )
}
