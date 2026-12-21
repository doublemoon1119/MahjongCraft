package com.doublemoon1119.mahjongcraft.testing.flow.common.game.service

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.AppliedActionScoring
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPhysicalLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import kotlin.uuid.Uuid

/**
 * 供測試使用的 [GamePresentationPublisher] 模擬實作。
 *
 * 紀錄每個對局收到的桌況步驟、擲骰結果、牌牆結構與開局座位安排，以便在單元測試中驗證業務邏輯是否
 * 正確觸發呈現。
 */
class FakeGamePresentationPublisher : GamePresentationPublisher {
    /** 依呼叫順序記錄每次對局呈現的方法、場地與場次。 */
    private val presentedMatches = mutableListOf<PresentedMatch>()

    /** 依呼叫順序記錄每次清除被移除場次的場地與場次。 */
    private val removedMatchClears = mutableListOf<Pair<Uuid, Uuid>>()

    /**
     * 對局呈現的一次呼叫。
     *
     * @property operation 方法名稱，例如 `publishTableSteps`。
     * @property gameId 場地。
     * @property matchId 呼叫端標明的場次。
     */
    data class PresentedMatch(val operation: String, val gameId: Uuid, val matchId: Uuid)

    /**
     * 取得場地收到的對局呈現呼叫，依呼叫順序排列。
     *
     * @param gameId 場地。
     * @return 呼叫紀錄。
     */
    fun getPresentedMatches(gameId: Uuid): List<PresentedMatch> = presentedMatches.filter { it.gameId == gameId }

    /** 每次帶場次的呈現記下之後收到方法名稱與場地，供測試在排入當下檢查狀態或插入其他流程。預備的取得不算。 */
    var onPresented: (operation: String, gameId: Uuid) -> Unit = { _, _ -> }

    /** 依呼叫順序記錄帶開局世代的呈現呼叫。 */
    private val presentedOpenings = mutableListOf<PresentedOpening>()

    /**
     * 帶開局世代的一次呈現呼叫：座位、牌牆、擲骰、發牌、桌況步驟、清牌，以及和牌與流局結算。
     *
     * @property operation 方法名稱，例如 `publishTableSteps`。
     * @property gameId 場地。
     * @property matchId 呼叫端標明的場次。
     * @property openingGeneration 呼叫端標明的開局世代。
     * @property roundSerial 呼叫端標明的局：座位、牌牆、擲骰、和牌與流局結算的參數，初次發牌的桌況的局。桌況步驟與清牌不帶局，為 null。
     */
    data class PresentedOpening(val operation: String, val gameId: Uuid, val matchId: Uuid, val openingGeneration: Long, val roundSerial: Int?)

    /**
     * 取得場地收到的帶開局世代的呈現呼叫，依呼叫順序排列。
     *
     * @param gameId 場地。
     * @return 呼叫紀錄。
     */
    fun getPresentedOpenings(gameId: Uuid): List<PresentedOpening> = presentedOpenings.filter { it.gameId == gameId }

    /**
     * 記下一次帶開局世代的呈現呼叫。
     *
     * @param operation 方法名稱。
     * @param gameId 場地。
     * @param matchId 場次。
     * @param openingGeneration 開局世代。
     * @param roundSerial 局。呼叫不帶局時為 null。
     */
    private fun recordOpening(operation: String, gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int? = null) {
        presentedMatches += PresentedMatch(operation, gameId, matchId)
        presentedOpenings += PresentedOpening(operation, gameId, matchId, openingGeneration, roundSerial)
        onPresented(operation, gameId)
    }

    override fun clearRemovedMatch(venueId: Uuid, matchId: Uuid) {
        removedMatchClears += venueId to matchId
        onRemovedMatchCleared(venueId)
    }

    /** 每次清除被移除的場次記下之後收到場地，供測試在清除當下檢查狀態。 */
    var onRemovedMatchCleared: (venueId: Uuid) -> Unit = {}

    /**
     * 取得場地收到的清除被移除場次的場次，依呼叫順序。
     *
     * @param venueId 場地。
     * @return 被清除的場次。
     */
    fun getRemovedMatchClears(venueId: Uuid): List<Uuid> = removedMatchClears.filter { it.first == venueId }.map { it.second }

    /** 依對局 Uuid 依序紀錄開局呈現預備的取得與釋放。 */
    private val openingReservationEvents = mutableMapOf<Uuid, MutableList<String>>()

    /** 依對局 Uuid 記錄尚未釋放的開局呈現預備。 */
    private val activeOpeningReservations = mutableMapOf<Uuid, MutableList<PresentationReservation>>()

    /** 取得開局呈現預備時呼叫，供測試檢查當下的權威狀態。 */
    var onReserveOpening: (Uuid) -> Unit = {}

    /** 依對局 Uuid 紀錄收到開局發牌的次數。 */
    private val initialDealCounts = mutableMapOf<Uuid, Int>()

    /**
     * 記錄取得預備；釋放時記錄這次預備之後是否收到新的開局發牌，之前的局留下的發牌紀錄不算。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @return 釋放時記錄事件的預備。
     */
    override fun reserveOpening(gameId: Uuid, matchId: Uuid): PresentationReservation {
        presentedMatches += PresentedMatch("reserveOpening", gameId, matchId)
        onReserveOpening(gameId)
        val events = openingReservationEvents.getOrPut(gameId, ::mutableListOf)
        events += RESERVED
        val dealsBefore = initialDealCounts[gameId] ?: 0
        val active = activeOpeningReservations.getOrPut(gameId, ::mutableListOf)
        val reservation = object : PresentationReservation {
            override fun release() {
                events += if ((initialDealCounts[gameId] ?: 0) > dealsBefore) RELEASED_AFTER_DEAL else RELEASED
                active -= this
            }
        }
        active += reservation
        return reservation
    }

    /**
     * 除了 [reservation] 之外是否仍有尚未釋放的開局呈現預備。
     *
     * @param gameId 對局識別碼。
     * @param reservation 不算的預備。null 時每個都算。
     * @return 有其他尚未釋放的預備時為 true。
     */
    fun isOpeningReservedExcluding(gameId: Uuid, reservation: PresentationReservation?): Boolean = activeOpeningReservations[gameId].orEmpty().any { it !== reservation }

    /**
     * 取得開局呈現預備的事件，依發生順序排列：[RESERVED]、[RELEASED] 或 [RELEASED_AFTER_DEAL]（這次預備之後收到新的開局發牌）。
     *
     * @param gameId 對局識別碼。
     * @return 事件；沒有時為空。
     */
    fun getOpeningReservationEvents(gameId: Uuid): List<String> = openingReservationEvents[gameId].orEmpty().toList()

    /** 依對局 Uuid 依序紀錄本局結算呈現預備的取得與釋放。 */
    private val roundConclusionReservationEvents = mutableMapOf<Uuid, MutableList<String>>()

    /** 依對局 Uuid 記錄尚未釋放的本局結算呈現預備。 */
    private val activeRoundConclusionReservations = mutableMapOf<Uuid, MutableList<PresentationReservation>>()

    /** 取得本局結算呈現預備時呼叫，供測試檢查當下的權威狀態、插入其他流程或模擬取得失敗。 */
    var onReserveRoundConclusion: (Uuid) -> Unit = {}

    /**
     * 記錄取得與釋放本局結算呈現預備。重複釋放只記錄一次。
     *
     * @param gameId 對局識別碼。
     * @param matchId 這次呈現所屬的場次。
     * @return 釋放時記錄事件的預備。
     */
    override fun reserveRoundConclusion(gameId: Uuid, matchId: Uuid): PresentationReservation {
        presentedMatches += PresentedMatch("reserveRoundConclusion", gameId, matchId)
        onReserveRoundConclusion(gameId)
        val events = roundConclusionReservationEvents.getOrPut(gameId, ::mutableListOf)
        events += RESERVED
        val active = activeRoundConclusionReservations.getOrPut(gameId, ::mutableListOf)
        var released = false
        val reservation = object : PresentationReservation {
            override fun release() {
                if (!released) {
                    released = true
                    events += RELEASED
                    active -= this
                }
            }
        }
        active += reservation
        return reservation
    }

    /**
     * 取得本局結算呈現預備的事件，依發生順序排列：[RESERVED] 或 [RELEASED]。
     *
     * @param gameId 對局識別碼。
     * @return 事件；沒有時為空。
     */
    fun getRoundConclusionReservationEvents(gameId: Uuid): List<String> = roundConclusionReservationEvents[gameId].orEmpty().toList()

    /**
     * 是否仍有尚未釋放的本局結算呈現預備。
     *
     * @param gameId 對局識別碼。
     * @return 有尚未釋放的預備時為 true。
     */
    fun isRoundConclusionReserved(gameId: Uuid): Boolean = activeRoundConclusionReservations[gameId].orEmpty().isNotEmpty()

    /**
     * 除了 [reservation] 之外是否仍有尚未釋放的本局結算呈現預備。
     *
     * @param gameId 對局識別碼。
     * @param reservation 不算的預備。
     * @return 有其他尚未釋放的預備時為 true。
     */
    fun isRoundConclusionReservedExcluding(gameId: Uuid, reservation: PresentationReservation): Boolean = activeRoundConclusionReservations[gameId].orEmpty().any { it !== reservation }

    /** 依對局 Uuid 依序紀錄每次收到的桌況步驟。 */
    private val tableStepBatches = mutableMapOf<Uuid, MutableList<List<TableStep>>>()

    override fun publishTableSteps(gameId: Uuid, matchId: Uuid, openingGeneration: Long, steps: List<TableStep>) {
        recordOpening("publishTableSteps", gameId, matchId, openingGeneration)
        tableStepBatches.getOrPut(gameId, ::mutableListOf).add(steps.toList())
    }

    /** 依對局 Uuid 紀錄以不擋遊戲流程方式收到的步驟批次，同時也記在 [tableStepBatches]。 */
    private val concurrentTableStepBatches = mutableMapOf<Uuid, MutableList<List<TableStep>>>()

    override fun publishConcurrentTableSteps(gameId: Uuid, matchId: Uuid, openingGeneration: Long, steps: List<TableStep>) {
        publishTableSteps(gameId, matchId, openingGeneration, steps)
        concurrentTableStepBatches.getOrPut(gameId, ::mutableListOf).add(steps.toList())
    }

    /** 讀取以不擋遊戲流程方式收到的步驟批次，依收到順序排列。 */
    fun getPublishedConcurrentTableStepBatches(gameId: Uuid): List<List<TableStep>> = concurrentTableStepBatches[gameId].orEmpty().toList()

    /** 依對局 Uuid 紀錄最後一次終局結算呈現。 */
    private val matchSettlements = mutableMapOf<Uuid, MatchSettlementPresentationRequest>()

    /** 依對局 Uuid 紀錄最後一次統一流局結算呈現。 */
    private val exhaustiveDrawSettlements = mutableMapOf<Uuid, ExhaustiveDrawSettlementPresentationRequest>()

    /** 各場地排入流局結算呈現的次數。 */
    private val exhaustiveDrawSettlementCounts = mutableMapOf<Uuid, Int>()

    /** 依對局 Uuid 紀錄最後一次收到的擲骰結果。 */
    private val diceRolls = mutableMapOf<Uuid, List<OpeningDiceRoll>>()

    /** 依對局 Uuid 紀錄最後一次收到的牌牆結構座標。最後一次是沒有實體牌牆時不存在。 */
    private val wallStructures = mutableMapOf<Uuid, TileWallPhysicalLayout>()

    /** 依對局 Uuid 紀錄最後一次收到的牌牆組裝格位。最後一次是沒有實體牌牆時不存在。 */
    private val wallAssemblyStructures = mutableMapOf<Uuid, Map<Uuid, TileWallPosition>>()

    /** 依對局 Uuid 紀錄最後一次收到的牌牆結構隨附桌況資料。 */
    private val wallStructureContexts = mutableMapOf<Uuid, WallStructureContext>()

    /** 依對局 Uuid 紀錄最後一次收到的開局發牌動畫資料。 */
    private val initialDeals = mutableMapOf<Uuid, InitialDealContext>()

    /** 依對局 Uuid 紀錄是否收到過 [clearPlayerTiles]。 */
    private val clearedPlayerTiles = mutableSetOf<Uuid>()

    /** 依對局 Uuid 紀錄最後一次收到的開局座位安排。 */
    private val gameStartedSeatings = mutableMapOf<Uuid, List<Uuid>>()

    /** 依對局 Uuid 依序紀錄收到的局間換位座位順序。 */
    private val seatOrderChanges = mutableMapOf<Uuid, MutableList<List<Uuid>>>()

    /** 依對局 Uuid 依序紀錄單獨慶祝呼叫及完整呈現請求所含的慶祝內容。一炮多響時同一局可能收到多筆。 */
    private val winCelebrations = mutableMapOf<Uuid, MutableList<WinCelebrationContext>>()

    /** 依對局 Uuid 依序紀錄單獨結算呼叫及完整呈現請求所含的結算內容。 */
    private val winSettlements = mutableMapOf<Uuid, MutableList<WinSettlementContext>>()

    /** 依對局 Uuid 紀錄收到的完整胡牌呈現請求，依呼叫順序排列。 */
    private val winPresentations = mutableMapOf<Uuid, MutableList<WinPresentationRequest>>()

    /** 依對局 Uuid 紀錄每次完整胡牌呈現內的段落順序。 */
    private val publishOrder = mutableMapOf<Uuid, MutableList<List<WinPresentationSegment>>>()

    /** 發布流局結算呈現時、記下之前呼叫，供測試模擬發布失敗。 */
    var onPublishExhaustiveDrawSettlement: (Uuid) -> Unit = {}

    /** 為 true 時收到的流局結算準備先保留在 [heldExhaustiveDrawPreparations]，不執行，供測試控制準備的時機。 */
    var holdsExhaustiveDrawPreparations = false

    /** [holdsExhaustiveDrawPreparations] 為 true 時保留的流局結算準備，依收到順序排列。 */
    val heldExhaustiveDrawPreparations = mutableListOf<ExhaustiveDrawSettlementPreparation>()

    /** 收到流局結算時立即執行準備並記下建立的請求；[holdsExhaustiveDrawPreparations] 為 true 時改為保留準備。 */
    override fun publishExhaustiveDrawSettlement(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        preparation: ExhaustiveDrawSettlementPreparation,
    ) {
        recordOpening("publishExhaustiveDrawSettlement", gameId, matchId, openingGeneration, roundSerial)
        onPublishExhaustiveDrawSettlement(gameId)
        exhaustiveDrawSettlementCounts[gameId] = getExhaustiveDrawSettlementCount(gameId) + 1
        if (holdsExhaustiveDrawPreparations) {
            heldExhaustiveDrawPreparations += preparation
        } else {
            exhaustiveDrawSettlements[gameId] = preparation.prepare()
        }
    }

    override fun publishMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest) {
        presentedMatches += PresentedMatch("publishMatchSettlement", gameId, matchId)
        matchSettlements[gameId] = request
        onPresented("publishMatchSettlement", gameId)
    }

    override fun publishOpeningRolls(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, rolls: List<OpeningDiceRoll>) {
        recordOpening("publishOpeningRolls", gameId, matchId, openingGeneration, roundSerial)
        diceRolls[gameId] = rolls.toList()
    }

    override fun publishWallStructure(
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
        recordOpening("publishWallStructure", gameId, matchId, openingGeneration, roundSerial)
        if (wall == null) {
            wallStructures.remove(gameId)
            wallAssemblyStructures.remove(gameId)
        } else {
            wallStructures[gameId] = wall.layout
            wallAssemblyStructures[gameId] = wall.assemblyStructure
        }
        wallStructureContexts[gameId] = WallStructureContext(
            roundSerial = roundSerial,
            dealerSeatIndex = dealerSeatIndex,
            reservedWallTileIds = reservedWallTileIds,
            openingDiceCounts = openingDiceCounts,
            isNewOpening = isNewOpening,
            revealedTileIds = revealedTileIds,
        )
    }

    override fun publishInitialDeal(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        tableState: TableState,
        handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        dealBatchSizes: List<Int>,
        openingDiceCounts: List<Int>,
    ) {
        recordOpening("publishInitialDeal", gameId, matchId, openingGeneration, tableState.roundSerial)
        initialDealCounts[gameId] = (initialDealCounts[gameId] ?: 0) + 1
        initialDeals[gameId] = InitialDealContext(
            handTileIdsBySeatIndex = handTileIdsBySeatIndex,
            postFlipHandTileIdsBySeatIndex = tableState.players.withIndex().associate { (seatIndex, player) -> seatIndex to player.hand.tiles.map { it.id } },
            dealerSeatIndex = tableState.dealerIndex,
            dealBatchSizes = dealBatchSizes,
            openingDiceCounts = openingDiceCounts,
        )
    }

    override fun clearPlayerTiles(gameId: Uuid, matchId: Uuid, openingGeneration: Long) {
        recordOpening("clearPlayerTiles", gameId, matchId, openingGeneration)
        clearedPlayerTiles += gameId
    }

    override fun publishGameStarted(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>) {
        recordOpening("publishGameStarted", gameId, matchId, openingGeneration, roundSerial)
        gameStartedSeatings[gameId] = seatedPlayerIds
    }

    override fun publishSeatOrderChanged(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>) {
        recordOpening("publishSeatOrderChanged", gameId, matchId, openingGeneration, roundSerial)
        seatOrderChanges.getOrPut(gameId) { mutableListOf() } += seatedPlayerIds
    }

    override fun publishWinCelebration(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinCelebrationRequest) {
        recordOpening("publishWinCelebration", gameId, matchId, openingGeneration, roundSerial)
        winCelebrations.getOrPut(gameId) { mutableListOf() } += WinCelebrationContext(request)
    }

    override fun publishWinSettlement(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        request: WinSettlementPresentationRequest,
        earlierWinSettlements: List<WinSettlementPresentationRequest>,
    ) {
        recordOpening("publishWinSettlement", gameId, matchId, openingGeneration, roundSerial)
        winSettlements.getOrPut(gameId) { mutableListOf() } += WinSettlementContext(request, earlierWinSettlements)
    }

    override fun publishWinPresentation(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinPresentationRequest) {
        recordOpening("publishWinPresentation", gameId, matchId, openingGeneration, roundSerial)
        winPresentations.getOrPut(gameId) { mutableListOf() } += request
        // 依序記錄成兩段，讓既有斷言與「celebration 一定先於 settlement」的驗證都能直接沿用。
        winCelebrations.getOrPut(gameId) { mutableListOf() } += WinCelebrationContext(request.celebration)
        winSettlements.getOrPut(gameId) { mutableListOf() } += WinSettlementContext(request.settlement, request.earlierWinSettlements)
        val segments = listOf(WinPresentationSegment.CELEBRATION, WinPresentationSegment.SETTLEMENT)
        publishOrder.getOrPut(gameId) { mutableListOf() }.add(segments)
    }

    /** 讀取每次收到的桌況步驟，依收到順序排列。 */
    fun getPublishedTableStepBatches(gameId: Uuid): List<List<TableStep>> = tableStepBatches[gameId].orEmpty().toList()

    /** 讀取所有收到的桌況步驟，依收到順序攤平。 */
    fun getPublishedTableSteps(gameId: Uuid): List<TableStep> = tableStepBatches[gameId].orEmpty().flatten()

    /** 讀取最後一次收到的步驟中最後一步的桌況，沒有收到時為 null。 */
    fun getLastPresentedTableState(gameId: Uuid): TableState? = getPublishedTableSteps(gameId).lastOrNull()?.tableState

    /** 讀取所有步驟中宣告成立的動作，依發生順序排列。 */
    fun getDeclaredGameActions(gameId: Uuid): List<DeclaredGameActionContext> = getPublishedTableSteps(gameId)
        .flatMap { it.events }
        .filterIsInstance<TableStepEvent.ActionDeclared>()
        .map { DeclaredGameActionContext(it.actorId, it.action) }

    /** 讀取所有步驟中的即時收付，依發生順序排列。 */
    fun getPublishedActionScorings(gameId: Uuid): List<AppliedActionScoring> = getPublishedTableSteps(gameId)
        .flatMap { it.events }
        .filterIsInstance<TableStepEvent.ActionScored>()
        .map { it.scoring }

    /** 讀取本局全部擲骰呈現記錄。 */
    fun getPublishedOpeningRolls(gameId: Uuid): List<OpeningDiceRoll> = diceRolls[gameId].orEmpty()

    /** 取得指定對局最後一次收到的牌牆結構座標，沒有紀錄時為 null。 */
    fun getPublishedWallStructure(gameId: Uuid): TileWallPhysicalLayout? = wallStructures[gameId]

    /** 取得指定對局最後一次收到的牌牆組裝格位，沒有紀錄時為 null。 */
    fun getPublishedWallAssemblyStructure(gameId: Uuid): Map<Uuid, TileWallPosition>? = wallAssemblyStructures[gameId]

    /** 取得指定對局最後一次收到的牌牆結構隨附桌況資料，沒有紀錄時為 null。 */
    fun getPublishedWallStructureContext(gameId: Uuid): WallStructureContext? = wallStructureContexts[gameId]

    /** 取得指定對局最後一次收到的開局發牌動畫資料，沒有紀錄時為 null。 */
    fun getPublishedInitialDeal(gameId: Uuid): InitialDealContext? = initialDeals[gameId]

    /** 指定對局是否曾經收到過 [clearPlayerTiles]。 */
    fun werePlayerTilesCleared(gameId: Uuid): Boolean = gameId in clearedPlayerTiles

    /** 取得指定對局最後一次收到的開局座位安排，沒有紀錄時為 null。 */
    fun getPublishedGameStartedSeating(gameId: Uuid): List<Uuid>? = gameStartedSeatings[gameId]

    /** 取得指定對局依序收到的局間換位座位順序，沒有換位時為空清單。 */
    fun getPublishedSeatOrderChanges(gameId: Uuid): List<List<Uuid>> = seatOrderChanges[gameId].orEmpty().toList()

    /** 取得指定對局收到的全部胡牌慶祝演出呼叫，依呼叫順序排列，沒有紀錄時為空清單。 */
    fun getPublishedWinCelebrations(gameId: Uuid): List<WinCelebrationContext> = winCelebrations[gameId].orEmpty()

    /** 取得指定對局收到的全部胡牌結算，含完整胡牌呈現中的結算段落，依呼叫順序排列，沒有紀錄時為空清單。 */
    fun getPublishedWinSettlements(gameId: Uuid): List<WinSettlementContext> = winSettlements[gameId].orEmpty()

    /** 取得指定對局收到的全部完整胡牌呈現請求，依呼叫順序排列，沒有紀錄時為空清單。 */
    fun getPublishedWinPresentations(gameId: Uuid): List<WinPresentationRequest> = winPresentations[gameId].orEmpty()

    /** 取得每次 [publishWinPresentation] 內部實際包含的段落順序，供驗證 celebration 永遠先於 settlement。 */
    fun getWinPresentationSegmentOrder(gameId: Uuid): List<List<WinPresentationSegment>> = publishOrder[gameId].orEmpty()

    /** 取得指定對局最後一次統一流局結算呈現。 */
    fun getPublishedExhaustiveDrawSettlement(gameId: Uuid): ExhaustiveDrawSettlementPresentationRequest? = exhaustiveDrawSettlements[gameId]

    /**
     * [gameId] 排入流局結算呈現的次數。
     *
     * @param gameId 場地。
     * @return 排入的次數。
     */
    fun getExhaustiveDrawSettlementCount(gameId: Uuid): Int = exhaustiveDrawSettlementCounts[gameId] ?: 0

    /** 取得指定對局最後一次終局結算呈現。 */
    fun getPublishedMatchSettlement(gameId: Uuid): MatchSettlementPresentationRequest? = matchSettlements[gameId]

    /** 開局呈現預備的事件名稱。 */
    companion object {
        /** 取得預備。 */
        const val RESERVED: String = "reserved"

        /** 尚未收到開局發牌就釋放預備。 */
        const val RELEASED: String = "released"

        /** 收到開局發牌之後才釋放預備。 */
        const val RELEASED_AFTER_DEAL: String = "released after deal"
    }
}
