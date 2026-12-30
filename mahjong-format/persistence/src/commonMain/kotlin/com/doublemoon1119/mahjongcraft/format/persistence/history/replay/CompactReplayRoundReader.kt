package com.doublemoon1119.mahjongcraft.format.persistence.history.replay

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryLimits
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryActionTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryReplayTransaction
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundTileCatalog
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.ReplayStatisticsTransaction
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.uuid.Uuid

/**
 * 在獨立工作預算內重建指定局的位置或有限交易序列，不保存全場桌況快照。
 *
 * 輸入須已由外部解析。原始位元組及 JSON parser 的限制由呼叫端負責。
 * 取消例外直接傳播，破損文件不產生部分成功結果。
 *
 * @property componentViews 牌面特徵的保存轉換。
 * @property limits 每次讀取獨立套用的資源上限。
 */
class CompactReplayRoundReader(
    private val componentViews: ComponentViewPersistenceRegistry,
    private val limits: ReplayReadLimits = ReplayReadLimits(),
) {
    /**
     * 依查詢的方式重建整份牌譜：每一局的每個位置、每筆交易的事實與中間段落，確認所有牌與座位參照都讀得回來。
     *
     * 用於封存前的檢查：
     * - 查詢一次只讀一局，因此每一局各用一份建立時 limits 的預算，局數多的對局不會因為累計而超過上限。
     * - 工作量與展開字串的上限以單次查詢計算：一次最多取 [HistoryQueryLimits.MAX_ROUND_STATES] 個連續位置與它們的中間段落，
     *   每一種取法都要在上限內。只讀事件的查詢走過同樣的交易、整理的內容更少，不必另外計算。
     * - 內容錯誤優先於超過這兩項上限回報。
     * - 每個位置重建後就捨棄，不會同時持有整局的桌況。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @return 整份都讀得回來時為成功，統計只計入開啟文件；否則為第一個錯誤。
     */
    suspend fun readAll(document: JsonObject, expectedMatchId: Uuid): ReplayReadResult<Unit> {
        val opened = read { budget -> CompactReplayReadDocument.open(document, expectedMatchId, budget).rounds.map { it.number to it.transactions.size } }
        val rounds = when (opened) {
            is ReplayReadResult.Failure -> return opened
            is ReplayReadResult.Success -> opened.value
        }
        var exceeded = false
        rounds.forEach { (roundNumber, transactionCount) ->
            val cost = RoundReadCost()
            val visited = read(limits.copy(maxWorkUnits = Long.MAX_VALUE, maxExpandedStringBytes = Long.MAX_VALUE)) { budget ->
                visitStates(
                    document = document,
                    expectedMatchId = expectedMatchId,
                    roundNumber = roundNumber,
                    start = HistoryRoundPosition.Initial,
                    count = transactionCount + 1,
                    includeStepFrames = true,
                    budget = budget,
                    cost = cost,
                    visit = {},
                )
            }
            if (visited is ReplayReadResult.Failure) return visited
            if (cost.workUnits.largestQuery() > limits.maxWorkUnits || cost.stringBytes.largestQuery() > limits.maxExpandedStringBytes) exceeded = true
        }
        return if (exceeded) ReplayReadResult.Failure(ReplayReadError.LIMIT_EXCEEDED) else ReplayReadResult.Success(Unit, opened.diagnostics)
    }

    /**
     * 讀取指定局的一段交易。僅保留要求的交易，不還原其他局的桌況。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @param roundNumber 保存的局序號。
     * @param startIndex 起始交易索引，等於交易總數時回傳空序列。
     * @param limit 本次最多回傳的交易數，範圍為 1 至 20。
     * @return 有界讀取結果。
     */
    suspend fun readEvents(document: JsonObject, expectedMatchId: Uuid, roundNumber: Int, startIndex: Int, limit: Int): ReplayReadResult<HistoryRoundEvents> = read { budget ->
        require(limit in 1..20) { "Replay event page size must be between 1 and 20" }
        val source = CompactReplayReadDocument.open(document, expectedMatchId, budget)
        val round = selectRound(source, roundNumber)
        if (startIndex !in 0..round.transactions.size) missing()
        val end = minOf(round.transactions.size.toLong(), startIndex.toLong() + limit).toInt()
        val cursor = cursor(source, round, budget)
        val events = mutableListOf<HistoryReplayTransaction>()
        for (index in 0 until end) {
            yield()
            val (transaction, facts) = advanceWithFacts(source, round, cursor, index, budget)
            if (index >= startIndex) events += HistoryReplayTransaction(index, cursor.time, transaction.opening, facts, cursor.tiles.size)
        }
        HistoryRoundEvents(
            identity = source.identity,
            roundNumber = round.number,
            transactions = events.toList(),
            nextTransactionIndex = end.takeIf { it < round.transactions.size },
            transactionCount = round.transactions.size,
            tileCatalog = catalog(cursor, budget),
        )
    }

    /**
     * 依序交出整場每一筆交易的事實與計算玩家統計需要的交易前桌況。
     *
     * 每一局各用一份建立時 limits 的預算，局數多的對局不會因為累計而超過上限。工作量與展開字串的上限針對一次查詢，這裡一次讀完
     * 整局，因此不套用。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @param visit 依先後收到每一筆交易。讀取失敗時，之前的交易已經交出。
     * @return 整場都讀得到時為文件保存的對局與玩家身分，統計只計入開啟文件；否則為第一個錯誤。
     */
    suspend fun readMatchFacts(
        document: JsonObject,
        expectedMatchId: Uuid,
        visit: (ReplayStatisticsTransaction) -> Unit,
    ): ReplayReadResult<HistoryReplayIdentity> {
        val opened = read { budget -> CompactReplayReadDocument.open(document, expectedMatchId, budget).let { source -> source.identity to source.rounds.map { it.number } } }
        val (identity, roundNumbers) = when (opened) {
            is ReplayReadResult.Failure -> return opened
            is ReplayReadResult.Success -> opened.value
        }
        roundNumbers.forEach { roundNumber ->
            val visited = read(limits.copy(maxWorkUnits = Long.MAX_VALUE, maxExpandedStringBytes = Long.MAX_VALUE)) { budget ->
                val source = CompactReplayReadDocument.open(document, expectedMatchId, budget)
                val round = selectRound(source, roundNumber)
                val cursor = cursor(source, round, budget)
                round.transactions.indices.forEach { index ->
                    yield()
                    val discardCountsBySeat = HistoryReplayProjectionMapper.discardCountsBySeat(cursor.projection, budget)
                    val awaitsReaction = HistoryReplayProjectionMapper.awaitsReaction(cursor.projection)
                    val awaitsRobbing = HistoryReplayProjectionMapper.awaitsRobbingReaction(cursor.projection)
                    val facts = advanceWithFacts(source, round, cursor, index, budget).second
                    val isWin = facts.any { it.typeKey == HistoryFactTypeKeys.WIN_SETTLED }
                    visit(
                        ReplayStatisticsTransaction(
                            roundNumber = roundNumber,
                            facts = facts,
                            discardCountsBySeat = discardCountsBySeat,
                            awaitsReaction = awaitsReaction,
                            awaitsRobbing = awaitsRobbing,
                            stateAfterWin = if (isWin) snapshot(cursor, source, roundNumber, HistoryRoundPosition.AfterTransaction(index), budget) else null,
                        ),
                    )
                }
            }
            if (visited is ReplayReadResult.Failure) return visited
        }
        return ReplayReadResult.Success(identity, opened.diagnostics)
    }

    /**
     * 由本局初始投影重建指定交易後的唯一桌況。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @param roundNumber 保存的局序號。
     * @param position 初始位置或指定交易之後。
     * @return 歷史專用桌況，不建立可操作的權威遊戲狀態。
     */
    suspend fun readState(document: JsonObject, expectedMatchId: Uuid, roundNumber: Int, position: HistoryRoundPosition): ReplayReadResult<HistoryRoundState> = read { budget ->
        collectStates(document, expectedMatchId, roundNumber, position, 1, includeStepFrames = false, budget = budget).single()
    }

    /**
     * 由本局初始投影一次走過，重建從指定位置起連續幾個位置的桌況。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @param roundNumber 保存的局序號。
     * @param start 第一個位置：初始位置或指定交易之後。
     * @param count 最多幾個位置。本局交易不足時只回傳到最後一筆交易之後。
     * @param includeStepFrames 是否一併重建每個交易後位置那筆交易的中間段落，見 [HistoryRoundState.stepFrames]。
     * @return 依位置先後排列的歷史專用桌況，至少一個。
     */
    suspend fun readStates(
        document: JsonObject,
        expectedMatchId: Uuid,
        roundNumber: Int,
        start: HistoryRoundPosition,
        count: Int,
        includeStepFrames: Boolean = false,
    ): ReplayReadResult<List<HistoryRoundState>> = read { budget -> collectStates(document, expectedMatchId, roundNumber, start, count, includeStepFrames, budget) }

    /**
     * 重建一筆交易中依序呈現的中間段落。
     *
     * - 每一段的牌目錄是這筆交易宣告完新牌之後的目錄，只在中間段落出現的牌也能解析。
     * - 結算結果沿用交易前的結果。
     * - 與交易本身的重建共用同一份工作預算。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @param roundNumber 保存的局序號。
     * @param transactionIndex 交易索引。
     * @return 依序的段落。這筆交易沒有保存中間段落時為空清單。
     */
    suspend fun readFrames(
        document: JsonObject,
        expectedMatchId: Uuid,
        roundNumber: Int,
        transactionIndex: Int,
    ): ReplayReadResult<List<HistoryRoundStepFrame>> = read { budget ->
        val source = CompactReplayReadDocument.open(document, expectedMatchId, budget)
        val round = selectRound(source, roundNumber)
        if (transactionIndex !in round.transactions.indices) missing()
        val cursor = cursor(source, round, budget)
        for (index in 0 until transactionIndex) {
            yield()
            val (_, facts) = advanceWithFacts(source, round, cursor, index, budget)
            updateOutcome(cursor, facts)
        }
        stepFrames(source, round, cursor, transactionIndex, budget)
    }

    /**
     * 重建一筆交易的中間段落，不改變 [before]。
     *
     * @param source 文件檢視。
     * @param round 目標局。
     * @param before 走到這筆交易之前的游標。
     * @param transactionIndex 交易索引。
     * @param budget 工作預算。
     * @return 依序的段落。這筆交易沒有保存中間段落時為空清單。
     */
    private suspend fun stepFrames(
        source: CompactReplayReadDocument,
        round: EncodedReplayRound,
        before: Cursor,
        transactionIndex: Int,
        budget: ReplayReadBudget,
    ): List<HistoryRoundStepFrame> {
        val transaction = source.dictionary.fields(round.transactions[transactionIndex])
        val encodedFrames = transaction[ReplayFormatKeys.STEP_FRAMES]?.let(source.dictionary::expand) ?: return emptyList()
        val tiles = before.tiles.toMutableList()
        transaction[ReplayFormatKeys.NEW_TILES]?.let(source.dictionary::expand)?.let { appendTiles(it, source, tiles, budget) }
        budget.charge(before.presentations.size.toLong())
        val cursor = before.copy(tiles = tiles, presentations = before.presentations.toMutableMap(), declared = null)
        val projections = CompactReplayCodec.decodeStepFrames(
            value = encodedFrames,
            before = cursor.projection,
            tileCount = cursor.tiles.size,
            seatCount = source.identity.players.size,
            presentationTypeCount = source.presentationTypes.size,
            paths = source.paths,
            budget = budget,
        )
        val position = HistoryRoundPosition.AfterTransaction(transactionIndex)
        return (encodedFrames as JsonArray).zip(projections).map { (encoded, projection) ->
            yield()
            val frame = encoded as JsonObject
            (frame[ReplayFormatKeys.FRAME_PRESENTATIONS] as? JsonObject)?.forEach { (tile, code) ->
                val typeCode = (code as JsonPrimitive).intOrNull ?: error("Replay step frame presentation code must be an integer")
                cursor.presentations[tile.toInt()] = cursor.decodedPresentationTypes.getOrPut(typeCode) {
                    HistoryReplayProjectionMapper.tilePresentation(source.presentationTypes[typeCode], budget, componentViews)
                }
            }
            cursor.projection = projection
            val seats = (frame[ReplayFormatKeys.FRAME_SORTED_SEATS] as? JsonArray).orEmpty().mapTo(mutableSetOf()) { CompactReplayReadDocument.integer(it) }
            HistoryRoundStepFrame(snapshot(cursor, source, round.number, position, budget), seats)
        }
    }

    /**
     * 從本局開頭逐筆套用交易，收集指定範圍內每個位置的桌況。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @param roundNumber 保存的局序號。
     * @param start 第一個位置。
     * @param count 最多幾個位置，至少一個。
     * @param includeStepFrames 是否一併重建中間段落。
     * @param budget 本次讀取的工作預算。
     * @return 依位置先後排列的桌況。
     */
    private suspend fun collectStates(
        document: JsonObject,
        expectedMatchId: Uuid,
        roundNumber: Int,
        start: HistoryRoundPosition,
        count: Int,
        includeStepFrames: Boolean,
        budget: ReplayReadBudget,
    ): List<HistoryRoundState> = buildList {
        visitStates(document, expectedMatchId, roundNumber, start, count, includeStepFrames, budget) { add(it) }
    }

    /**
     * 從本局開頭逐筆套用交易，依序交出指定範圍內每個位置的桌況，不保留已經交出的內容。
     *
     * @param document 已解析的 Replay 文件。
     * @param expectedMatchId 欲讀取的對局識別碼。
     * @param roundNumber 保存的局序號。
     * @param start 第一個位置。
     * @param count 最多幾個位置，至少一個。
     * @param includeStepFrames 是否一併重建中間段落。
     * @param budget 本次讀取的工作預算。
     * @param cost 從初始位置讀完整局時，記錄每個位置的用量；null 時不記錄。
     * @param visit 依位置先後收到每個桌況。
     */
    private suspend fun visitStates(
        document: JsonObject,
        expectedMatchId: Uuid,
        roundNumber: Int,
        start: HistoryRoundPosition,
        count: Int,
        includeStepFrames: Boolean,
        budget: ReplayReadBudget,
        cost: RoundReadCost? = null,
        visit: (HistoryRoundState) -> Unit,
    ) {
        require(count >= 1) { "Replay state count must be positive" }
        val source = CompactReplayReadDocument.open(document, expectedMatchId, budget)
        val round = selectRound(source, roundNumber)
        val first = when (start) {
            HistoryRoundPosition.Initial -> -1
            is HistoryRoundPosition.AfterTransaction -> start.index.also { if (it !in round.transactions.indices) missing() }
        }
        val last = minOf(first.toLong() + count - 1, round.transactions.lastIndex.toLong()).toInt()
        val cursor = cursor(source, round, budget)
        val opened = budget.usage()
        if (first < 0) visit(snapshot(cursor, source, round.number, HistoryRoundPosition.Initial, budget))
        cost?.add(walked = opened, shown = budget.usage() - opened)
        for (index in 0..last) {
            yield()
            val before = budget.usage()
            // 記錄用量時，中間段落解開的牌張呈現不留給之後的交易使用：只查詢後面位置時沒有讀過這些段落，要自己解開。
            val framesFrom = if (cost == null) cursor else cursor.copy(decodedPresentationTypes = cursor.decodedPresentationTypes.toMutableMap())
            val frames = if (includeStepFrames && index >= first) stepFrames(source, round, framesFrom, index, budget) else emptyList()
            val framed = budget.usage()
            val shown = if (hasStepFrames(source, round, index)) cursor.copy(tiles = cursor.tiles.toMutableList(), presentations = cursor.presentations.toMutableMap()) else null
            val (_, facts) = advanceWithFacts(source, round, cursor, index, budget)
            updateDeclared(source, round, shown, cursor, index, facts, budget)
            val walked = budget.usage()
            updateOutcome(cursor, facts)
            if (index >= first) visit(snapshot(cursor, source, round.number, HistoryRoundPosition.AfterTransaction(index), budget).copy(stepFrames = frames))
            cost?.add(walked = walked - framed, shown = framed - before + (budget.usage() - walked))
        }
    }

    /**
     * 套用一筆交易後，更新本局的結算結果。這筆交易沒有帶結算結果時保留原本的結果。
     *
     * @param cursor 已套用這筆交易的游標。
     * @param facts 這筆交易的事實。
     */
    private fun updateOutcome(cursor: Cursor, facts: List<HistoryReplayFact>) {
        facts.mapNotNull { fact ->
            when (fact) {
                is HistoryReplayFact.Completion -> fact.outcome.takeUnless { fact.typeKey in NON_ROUND_OUTCOME_TYPES }
                is HistoryReplayFact.RuleEffect -> fact.outcome
                else -> null
            }
        }.lastOrNull()?.let { cursor.outcome = it }
    }

    /**
     * 一筆交易是否保存了中間段落。
     *
     * @param source 文件檢視。
     * @param round 目標局。
     * @param index 交易索引。
     * @return 是時為 true。
     */
    private fun hasStepFrames(source: CompactReplayReadDocument, round: EncodedReplayRound, index: Int): Boolean = ReplayFormatKeys.STEP_FRAMES in source.dictionary.fields(round.transactions[index])

    /**
     * 套用一筆交易後，更新等待搶和與被搶和的宣告擺出的樣子，見 [HistoryDeclaredTiles]。
     *
     * - 開始等待搶和時，記下這筆交易最後呈現的樣子。
     * - 仍在等待，或有人搶和而和牌時保留，直到玩家做出下一個動作。
     *
     * @param source 文件檢視。
     * @param round 目標局。
     * @param before 走到這筆交易之前的游標。這筆交易沒有保存中間段落時為 null。
     * @param cursor 已套用這筆交易的游標。
     * @param index 交易索引。
     * @param facts 這筆交易的事實。
     * @param budget 工作預算。
     */
    private suspend fun updateDeclared(
        source: CompactReplayReadDocument,
        round: EncodedReplayRound,
        before: Cursor?,
        cursor: Cursor,
        index: Int,
        facts: List<HistoryReplayFact>,
        budget: ReplayReadBudget,
    ) {
        if (HistoryReplayProjectionMapper.awaitsRobbingReaction(cursor.projection)) {
            if (cursor.declared != null || before == null) return
            val shown = stepFrames(source, round, before, index, budget).lastOrNull()?.state ?: return
            cursor.declared = HistoryDeclaredTiles.between(shown, snapshot(cursor, source, round.number, HistoryRoundPosition.AfterTransaction(index), budget))
        } else if (facts.any { it is HistoryReplayFact.KnownAction } && facts.none { it.typeKey == HistoryFactTypeKeys.WIN_SETTLED }) {
            cursor.declared = null
        }
    }

    /**
     * 取出目前走到的位置的桌況。
     *
     * @param cursor 走到該位置的讀取狀態。
     * @param source 已開啟的 Replay 文件。
     * @param roundNumber 局序號。
     * @param position 目前位置。
     * @param budget 本次讀取的工作預算。
     * @return 歷史專用桌況。
     */
    private fun snapshot(
        cursor: Cursor,
        source: CompactReplayReadDocument,
        roundNumber: Int,
        position: HistoryRoundPosition,
        budget: ReplayReadBudget,
    ): HistoryRoundState = HistoryReplayProjectionMapper.mapState(
        projection = cursor.projection,
        identity = source.identity,
        roundNumber = roundNumber,
        position = position,
        tileCatalog = catalog(cursor, budget),
        budget = budget,
        componentViews = componentViews,
        poses = cursor.presentations.mapValues { it.value.pose },
        drawnDiscards = cursor.drawnDiscards,
    ).copy(outcome = cursor.outcome).let { cursor.declared?.applyTo(it) ?: it }

    /**
     * 在複製局內牌目錄前記帳，不讓交易數繞過集合複製預算。
     *
     * @param cursor 目前局游標。
     * @param budget 本次工作預算。
     * @return 不受後續新牌宣告修改的牌目錄。
     */
    private fun catalog(cursor: Cursor, budget: ReplayReadBudget): HistoryRoundTileCatalog {
        budget.charge(cursor.tiles.size.toLong())
        return HistoryRoundTileCatalog(
            tiles = cursor.tiles.mapIndexed { index, tile ->
                cursor.presentations[index]?.let { TileFaceView(tile, it.views, it.appearanceId) } ?: TileFaceView(tile)
            },
        )
    }

    /**
     * 建立隔離預算並轉換格式錯誤，保留協程取消語意。
     *
     * @param T 讀取結果型別。
     * @param limits 本次讀取的資源上限。
     * @param operation 本次有界讀取作業。
     * @return 完整成功值或分類錯誤。
     */
    private suspend fun <T> read(limits: ReplayReadLimits = this.limits, operation: suspend (ReplayReadBudget) -> T): ReplayReadResult<T> {
        val context = currentCoroutineContext()
        val budget = ReplayReadBudget(limits) { context.ensureActive() }
        return try {
            val value = operation(budget)
            context.ensureActive()
            ReplayReadResult.Success(value, budget.diagnostics())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ReplayReadException) {
            ReplayReadResult.Failure(failure.error)
        } catch (_: IllegalArgumentException) {
            ReplayReadResult.Failure(ReplayReadError.INVALID_DOCUMENT)
        } catch (_: IllegalStateException) {
            ReplayReadResult.Failure(ReplayReadError.INVALID_DOCUMENT)
        } catch (_: NoSuchElementException) {
            ReplayReadResult.Failure(ReplayReadError.INVALID_DOCUMENT)
        } catch (_: ArithmeticException) {
            ReplayReadResult.Failure(ReplayReadError.INVALID_DOCUMENT)
        }
    }

    /**
     * 以交易前後的完整投影計算本次結算分數變化。
     *
     * @param beforeScores 交易套用前的座位分數。
     * @param afterScores 交易套用後的座位分數。
     * @param priorWinnerSeats 同局較早胡牌結算的贏家座位，依胡牌順序排列。
     * @param exhaustiveDrawSettlement 已保存的流局動作交易前後分數快照。
     * @return 帶有本次結算分數變化的事實。
     */
    private fun HistoryReplayFact.withScoreChanges(
        beforeScores: Map<Int, Int>,
        afterScores: Map<Int, Int>,
        priorWinnerSeats: List<Int>,
        exhaustiveDrawSettlement: ScoreSnapshot?,
    ): HistoryReplayFact {
        if (typeKey in NON_ROUND_OUTCOME_TYPES) return this
        val outcome = when (this) {
            is HistoryReplayFact.Completion -> outcome
            is HistoryReplayFact.RuleEffect -> outcome
            else -> null
        } ?: return this
        // 和牌分數在較早的結算交易改變；單憑局完成摘要不能把流程推進的零變化視為和牌分差。
        val earlierWinnerSeats = if (typeKey == HistoryFactTypeKeys.ROUND_COMPLETED) priorWinnerSeats else outcome.earlierWinnerSeats
        if (typeKey == HistoryFactTypeKeys.ROUND_COMPLETED && outcome.classification == RoundCompletionClassification.WIN) {
            return when (this) {
                is HistoryReplayFact.Completion -> copy(outcome = outcome.copy(earlierWinnerSeats = earlierWinnerSeats))
                is HistoryReplayFact.RuleEffect -> this
                else -> this
            }
        }
        val scoreBaseline = when {
            typeKey != HistoryFactTypeKeys.ROUND_COMPLETED -> null
            outcome.classification == RoundCompletionClassification.EXHAUSTIVE_DRAW ||
                outcome.classification == RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS -> exhaustiveDrawSettlement
            // 局完成摘要記在換局交易。換局交易的分數變化（例如終局時分配桌上的供託）不屬於這一局，以摘要的結算分數為準。
            else -> ScoreSnapshot(before = beforeScores, after = outcome.scoresBySeat)
        }
        val effectiveBeforeScores = scoreBaseline?.before ?: beforeScores
        val effectiveAfterScores = scoreBaseline?.after ?: afterScores
        require(effectiveBeforeScores.keys == effectiveAfterScores.keys)
        val changes = effectiveAfterScores.mapValues { (seat, score) ->
            val difference = score.toLong() - effectiveBeforeScores.getValue(seat).toLong()
            require(difference in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) { "Replay score change is out of range" }
            difference.toInt()
        }
        val settledScores = if (typeKey == HistoryFactTypeKeys.WIN_SETTLED && outcome.scoresBySeat.isEmpty()) effectiveAfterScores else outcome.scoresBySeat
        val updated = outcome.copy(scoresBySeat = settledScores, scoreChangesBySeat = changes, earlierWinnerSeats = earlierWinnerSeats)
        return when (this) {
            is HistoryReplayFact.Completion -> copy(outcome = updated)
            is HistoryReplayFact.RuleEffect -> copy(outcome = updated)
            else -> this
        }
    }

    /**
     * 讀取投影中每個座位的分數，避免為每筆交易複製完整桌況。
     *
     * @param projection 已套用至目前交易的投影。
     * @param seatCount 對局玩家數量。
     * @param budget 本次讀取工作預算。
     * @return 依座位索引排列的分數。
     */
    private fun scoreSnapshot(projection: JsonElement, seatCount: Int, budget: ReplayReadBudget): Map<Int, Int> {
        val players = (projection as? JsonObject)?.get(ReplayFormatKeys.PLAYERS) as? JsonArray ?: error("Replay players projection is invalid")
        require(players.size == seatCount)
        budget.charge(players.size.toLong())
        val scores = players.associate { value ->
            val player = value as? JsonObject ?: error("Replay player projection is invalid")
            val seat = player[ReplaySourceKeys.INITIAL_SEAT_INDEX].asInt()
            require(seat in 0 until seatCount)
            seat to player[ReplaySourceKeys.SCORE].asInt()
        }
        require(scores.size == seatCount)
        return scores
    }

    /**
     * 將 JSON 整數讀為分數使用的 Int。
     *
     * @return 驗證後的整數。
     */
    private fun JsonElement?.asInt(): Int {
        val value = (this as? JsonPrimitive)?.longOrNull ?: error("Replay score must be an integer")
        require(value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong())
        return value.toInt()
    }

    /**
     * 尋找唯一局資料。
     *
     * @param source 已驗證文件。
     * @param number 要求局序號。
     * @return 選取的編碼局資料。
     */
    private fun selectRound(source: CompactReplayReadDocument, number: Int): EncodedReplayRound = source.rounds.singleOrNull { it.number == number } ?: missing()

    /**
     * 初始化局游標。前面各局只掃描時間差，不重建投影或 patch。
     *
     * @param source 文件檢視。
     * @param round 目標局。
     * @param budget 工作預算。
     * @return 只持有一份投影的局游標。
     */
    private suspend fun cursor(source: CompactReplayReadDocument, round: EncodedReplayRound, budget: ReplayReadBudget): Cursor {
        var time = source.startedAtEpochMillis
        for (previous in source.rounds.takeWhile { it !== round }) {
            for (encoded in previous.transactions) {
                yield()
                val transaction = source.dictionary.fields(encoded)
                time = addTime(time, transaction[ReplayFormatKeys.TIME_DELTA]?.let(source.dictionary::expand))
            }
        }
        val tiles = mutableListOf<Tile>()
        appendTiles(source.dictionary.expand(round.tileTypes), source, tiles, budget)
        val projection = source.dictionary.expand(round.initial)
        budget.inspectProjection(projection)
        val cursor = Cursor(projection, tiles, time)
        round.transactions.firstOrNull()?.let { encoded ->
            val opening = source.dictionary.fields(encoded)
            if (opening[ReplayFormatKeys.ROUND_OPENING]?.let(source.dictionary::expand) == JsonPrimitive(true)) {
                applyPresentations(CompactReplayCodec.decodeFacts(opening[ReplayFormatKeys.FACTS]?.let(source.dictionary::expand), source.factTypes, source.actionTypes, budget), source, cursor, budget)
            }
        }
        return cursor
    }

    /**
     * 套用交易中的牌張呈現變化。開局交易的呈現描述開局狀態本身。
     *
     * @param facts 已解碼的交易事實。
     * @param source 文件檢視。
     * @param cursor 目前局游標。
     * @param budget 工作預算。
     */
    private fun applyPresentations(
        facts: List<JsonObject>,
        source: CompactReplayReadDocument,
        cursor: Cursor,
        budget: ReplayReadBudget,
    ) {
        facts.filter { (it[ReplaySourceKeys.TYPE] as? JsonPrimitive)?.content == HistoryFactTypeKeys.TILE_PRESENTATION_CHANGED }.forEach { fact ->
            cursor.presentations += HistoryReplayProjectionMapper.tilePresentations(fact, cursor.tiles.size, budget) { code ->
                val value = source.presentationTypes.getOrNull(code) ?: throw ReplayReadException(ReplayReadError.INVALID_DOCUMENT)
                cursor.decodedPresentationTypes.getOrPut(code) { HistoryReplayProjectionMapper.tilePresentation(value, budget, componentViews) }
            }
        }
    }

    /**
     * 套用一筆交易，並把它的事實轉成回放事實：每筆事實附上這筆交易前後的分數變化，並更新本局已有和牌結算與流局收付的紀錄。
     *
     * @param source 文件檢視。
     * @param round 目標局。
     * @param cursor 唯一目前桌況。
     * @param index 交易索引。
     * @param budget 工作預算。
     * @return 已還原的交易與它的回放事實。
     */
    private fun advanceWithFacts(
        source: CompactReplayReadDocument,
        round: EncodedReplayRound,
        cursor: Cursor,
        index: Int,
        budget: ReplayReadBudget,
    ): Pair<Transaction, List<HistoryReplayFact>> {
        val beforeScores = scoreSnapshot(cursor.projection, source.identity.players.size, budget)
        val transaction = advance(source, round, cursor, index, budget)
        val afterScores = scoreSnapshot(cursor.projection, source.identity.players.size, budget)
        val exhaustiveDrawAction = transaction.facts.any(::isExhaustiveDrawAction)
        val facts = HistoryReplayProjectionMapper.mapFacts(transaction.facts, transaction.actors, source.identity, round.number, catalog(cursor, budget), budget, componentViews)
            .map { fact ->
                val enriched = fact.withScoreChanges(
                    beforeScores = beforeScores,
                    afterScores = afterScores,
                    priorWinnerSeats = cursor.winnerSeats,
                    exhaustiveDrawSettlement = cursor.exhaustiveDrawSettlement,
                )
                if (fact.typeKey == HistoryFactTypeKeys.WIN_SETTLED ||
                    (fact is HistoryReplayFact.RuleEffect && fact.outcome?.classification == RoundCompletionClassification.WIN)
                ) {
                    val winners = when (fact) {
                        is HistoryReplayFact.Completion -> fact.outcome?.beneficiarySeats
                        is HistoryReplayFact.RuleEffect -> fact.outcome?.beneficiarySeats
                        else -> null
                    }
                    cursor.winnerSeats = (cursor.winnerSeats + winners.orEmpty()).distinct()
                }
                enriched
            }
        if (exhaustiveDrawAction && cursor.exhaustiveDrawSettlement == null) {
            cursor.exhaustiveDrawSettlement = ScoreSnapshot(beforeScores, afterScores)
        }
        return transaction to facts
    }

    /**
     * 套用一筆交易的新牌與差異，沿用完整解碼器的事實演算法。
     *
     * @param source 文件檢視。
     * @param round 目標局。
     * @param cursor 唯一目前桌況。
     * @param index 交易索引。
     * @param budget 工作預算。
     * @return 已還原的交易事實與行為者。
     */
    private fun advance(source: CompactReplayReadDocument, round: EncodedReplayRound, cursor: Cursor, index: Int, budget: ReplayReadBudget): Transaction {
        val transaction = source.dictionary.fields(round.transactions[index])
        require(transaction.keys.all { it in CompactReplayCodec.TRANSACTION_KEYS }) { "Replay transaction contains unexpected fields" }
        fun expanded(key: String): JsonElement? = transaction[key]?.let(source.dictionary::expand)
        cursor.time = addTime(cursor.time, expanded(ReplayFormatKeys.TIME_DELTA))
        expanded(ReplayFormatKeys.NEW_TILES)?.let { appendTiles(it, source, cursor.tiles, budget) }
        val facts = CompactReplayCodec.decodeFacts(expanded(ReplayFormatKeys.FACTS), source.factTypes, source.actionTypes, budget)
        val actors = actors(expanded(ReplayFormatKeys.ACTORS), facts.size, source.identity.players.size, budget)
        val opening = expanded(ReplayFormatKeys.ROUND_OPENING)?.let {
            (it as? JsonPrimitive)?.takeUnless { flag -> flag.isString }?.booleanOrNull ?: error("Replay opening flag must be a boolean")
        } ?: false
        // 開局交易的呈現已在建立游標時套用。
        if (!(index == 0 && opening)) applyPresentations(facts, source, cursor, budget)
        expanded(ReplayFormatKeys.PATCH)?.takeUnless { it == JsonNull }?.let {
            val before = cursor.projection
            cursor.projection = FlatPatchCodec.applyBounded(before, it as? JsonArray ?: error("Replay patch must be an array"), source.paths, budget)
            // 搶槓等宣告被和走後本局繼續時，那張牌也會移進牌河，但不是打出的牌。
            val moved = facts.any { fact -> (fact[ReplaySourceKeys.TYPE] as? JsonPrimitive)?.content == HistoryFactTypeKeys.WIN_CONTINUATION_RESOLVED }
            if (!moved) cursor.drawnDiscards += HistoryReplayProjectionMapper.drawnDiscards(before, cursor.projection, budget)
        }
        budget.transactionRebuilt()
        return Transaction(facts, actors, opening)
    }

    /**
     * 追加本交易之前已宣告的牌，不引入未來交易的牌目錄。
     *
     * @param value 牌種索引陣列。
     * @param source 文件牌種字典。
     * @param tiles 可識別的實體牌目錄。
     * @param budget 工作預算。
     */
    private fun appendTiles(value: JsonElement, source: CompactReplayReadDocument, tiles: MutableList<Tile>, budget: ReplayReadBudget) {
        val declared = value as? JsonArray ?: error("Replay tile declarations must be an array")
        if (tiles.size.toLong() + declared.size > limits.maxTiles) throw ReplayReadException(ReplayReadError.LIMIT_EXCEEDED)
        declared.forEach { tiles += source.tileTypes[budget.tile(CompactReplayReadDocument.integer(it), source.tileTypes.size)] }
    }

    /**
     * 驗證壓縮行為者欄位與事實數量一致。
     *
     * @param value 單一座位、逐筆座位或缺省。
     * @param count 事實數量。
     * @param seats 玩家數。
     * @param budget 工作預算。
     * @return 與事實一對一的座位。
     */
    private fun actors(value: JsonElement?, count: Int, seats: Int, budget: ReplayReadBudget): List<Int?> = when (value) {
        null -> List(count) { null }
        is JsonArray -> {
            require(value.size == count) { "Replay actor count does not match fact count" }
            value.map { if (it == JsonNull) null else budget.seat(CompactReplayReadDocument.integer(it), seats) }
        }
        else -> {
            val seat = budget.seat(CompactReplayReadDocument.integer(value), seats)
            List(count) { seat }
        }
    }

    /**
     * 判斷交易是否接受了會完成流局結算的動作。
     *
     * @param fact 已解碼的單一交易事實。
     * @return 若事實是接受流局動作則為 true。
     */
    private fun isExhaustiveDrawAction(fact: JsonObject): Boolean {
        if ((fact[ReplaySourceKeys.TYPE] as? JsonPrimitive)?.content != HistoryFactTypeKeys.ACTION_ACCEPTED) return false
        val action = fact[ReplaySourceKeys.ACTION] as? JsonObject ?: return false
        return (action[ReplaySourceKeys.TYPE] as? JsonPrimitive)?.content == HistoryActionTypeKeys.EXHAUSTIVE_DRAW
    }

    /**
     * 套用可為負值的時間差並拒絕溢位。
     *
     * @param time 前一筆時間。
     * @param delta 本筆時間差，缺省代表零。
     * @return 更新時間。
     */
    private fun addTime(time: Long, delta: JsonElement?): Long {
        val change = if (delta == null) 0L else (delta as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull ?: error("Replay time delta must be an integer")
        require((change <= 0 || time <= Long.MAX_VALUE - change) && (change >= 0 || time >= Long.MIN_VALUE - change)) { "Replay timestamp overflow" }
        return time + change
    }

    /** 回報不存在的局或交易位置。 */
    private fun missing(): Nothing = throw ReplayReadException(ReplayReadError.SELECTION_NOT_FOUND)

    /** 取得這份預算目前的用量。 */
    private fun ReplayReadBudget.usage(): ReadUsage = ReadUsage(workUnits, expandedStringBytes)

    /**
     * 讀取作業用掉的額度。
     *
     * @property workUnits 工作量。
     * @property stringBytes 展開字串的位元組數。
     */
    private data class ReadUsage(val workUnits: Long, val stringBytes: Long) {
        /** 合計兩段用量。 */
        operator fun plus(other: ReadUsage): ReadUsage = ReadUsage(workUnits + other.workUnits, stringBytes + other.stringBytes)

        /** 取得從 [other] 到這時的用量。 */
        operator fun minus(other: ReadUsage): ReadUsage = ReadUsage(workUnits - other.workUnits, stringBytes - other.stringBytes)
    }

    /** 從頭讀完一局時各位置的用量。 */
    private class RoundReadCost {
        /** 各位置的工作量。 */
        val workUnits = PositionCosts()

        /** 各位置展開字串的位元組數。 */
        val stringBytes = PositionCosts()

        /**
         * 加入下一個位置。
         *
         * @param walked 從前一個位置走到這裡的用量。
         * @param shown 整理這個位置的用量。
         */
        fun add(walked: ReadUsage, shown: ReadUsage) {
            workUnits.add(walked.workUnits, shown.workUnits)
            stringBytes.add(walked.stringBytes, shown.stringBytes)
        }
    }

    /** 從頭讀完一局時，各位置用掉的一種額度，用來算出單次查詢最多需要多少。 */
    private class PositionCosts {
        /** 走到各位置的用量：第一項包含開啟文件，之後每一項是套用一筆交易。 */
        private val walked = mutableListOf<Long>()

        /** 整理出各位置的桌況與中間段落的用量。 */
        private val shown = mutableListOf<Long>()

        /**
         * 加入下一個位置。
         *
         * @param walked 從前一個位置走到這裡的用量。
         * @param shown 整理這個位置的用量。
         */
        fun add(walked: Long, shown: Long) {
            this.walked += walked
            this.shown += shown
        }

        /**
         * 單次查詢最多需要的用量：走到最後一個取得的位置，加上整理取得的每個位置。
         *
         * @return 所有取法中最大的用量。
         */
        fun largestQuery(): Long {
            var reached = 0L
            var window = 0L
            var largest = 0L
            walked.indices.forEach { position ->
                reached += walked[position]
                window += shown[position]
                if (position >= HistoryQueryLimits.MAX_ROUND_STATES) window -= shown[position - HistoryQueryLimits.MAX_ROUND_STATES]
                largest = maxOf(largest, reached + window)
            }
            return largest
        }
    }

    /**
     * 單局重建時的唯一可變游標。
     *
     * @property projection 目前桌況投影。
     * @property tiles 截至目前位置可識別的牌。
     * @property time 從文件起始時間累加交易時間差後的時間戳。
     * @property presentations 截至目前交易保存的牌張呈現，依牌索引排列。
     * @property decodedPresentationTypes 已解碼的牌張呈現字典項目，依字典代碼排列。每個項目只解碼一次。
     * @property outcome 截至目前交易已保存的結算結果。
     * @property winnerSeats 已遇到的胡牌結算交易的贏家座位，依胡牌順序排列。
     * @property exhaustiveDrawSettlement 流局動作交易前後的分數快照。
     * @property declared 等待搶和或被搶和的宣告擺出的樣子。沒有時為 null。
     * @property drawnDiscards 截至目前交易，摸進後直接打出的牌索引。
     */
    private data class Cursor(
        var projection: JsonElement,
        val tiles: MutableList<Tile>,
        var time: Long,
        val presentations: MutableMap<Int, ReplayTilePresentation> = mutableMapOf(),
        val decodedPresentationTypes: MutableMap<Int, ReplayTilePresentation> = mutableMapOf(),
        var outcome: HistoryRoundOutcome? = null,
        var winnerSeats: List<Int> = emptyList(),
        var exhaustiveDrawSettlement: ScoreSnapshot? = null,
        var declared: HistoryDeclaredTiles? = null,
        var drawnDiscards: Set<Int> = emptySet(),
    )

    /**
     * 計算結算分數變化用的前後分數快照。
     *
     * @property before 結算前的各座位分數。
     * @property after 結算後的各座位分數。
     */
    private data class ScoreSnapshot(
        val before: Map<Int, Int>,
        val after: Map<Int, Int>,
    )

    /**
     * 已還原的一筆交易資料。
     *
     * @property facts 語意事實。
     * @property actors 對應行為者座位。
     * @property opening 開局標記。
     */
    private data class Transaction(
        val facts: List<JsonObject>,
        val actors: List<Int?>,
        val opening: Boolean,
    )

    private companion object {
        /** 不是本局結算結果的完成事實：整場結束、中途終止，以及只給結算卡片的整局合計。 */
        val NON_ROUND_OUTCOME_TYPES = setOf(
            HistoryFactTypeKeys.MATCH_COMPLETED,
            HistoryFactTypeKeys.MATCH_ABORTED,
            HistoryFactTypeKeys.ROUND_TOTAL_SETTLED,
        )
    }
}
