package com.doublemoon1119.mahjongcraft.format.persistence.history.replay

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryStepFrame
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryFactTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryDetailValueTypeKeys
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.config.GameFlowConfigPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.config.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.game.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.uuid.Uuid

/**
 * 將一整場已完成的權威歷史封裝成可查閱的精簡 Replay 文件。
 *
 * 此編碼器只在整場事件已完整保存後使用。對局進行中的 outbox 仍使用原本的
 * [HistoryOutboxEventPersistenceDto] 格式。文件不包含逐張牌的原 UUID，只保留事件
 * 所需的 UUID 與相對序號，並以陣列欄位避免重複儲存事件封套。
 */
object CompactReplayCodec {
    /** 此 Replay 文件格式的版本號。 */
    const val FORMAT_VERSION: Int = 1

    /**
     * 只解碼已完成 Replay 的 header 規則設定，不重建交易或完整牌局投影。
     *
     * @param document 已封存的精簡 Replay 文件。
     * @param registries 開局規則 persistence DTO 的註冊表。
     * @param expectedMatchId 呼叫端已授權的對局 ID。不一致時拒絕文件。
     * @return Replay 開局時保存的完整遊戲設定。
     */
    fun decodeRuleSettings(
        document: JsonObject,
        registries: PersistenceRegistries,
        expectedMatchId: Uuid,
    ): GameConfig {
        val header = readHeader(document, expectedMatchId)
        val ruleJson = header[ReplayFormatKeys.RULE] ?: error("Replay header lacks rule configuration")
        val ruleDto = persistenceJson.decodeFromJsonElement(TypedPersistenceDto.serializer(), ruleJson)
        val flowJson = header[ReplayFormatKeys.FLOW] ?: error("Replay header lacks flow configuration")
        val flowDto = persistenceJson.decodeFromJsonElement(GameFlowConfigPersistenceDto.serializer(), flowJson)
        return GameConfig(
            ruleConfig = registries.ruleConfigs.decode(ruleDto),
            flowConfig = flowDto.toDomain(),
        )
    }

    /**
     * 只解碼已完成 Replay 的 header 中描述場次內容的欄位，不重建交易。
     *
     * @param document 已封存的精簡 Replay 文件。
     * @param expectedMatchId 呼叫端預期的對局 ID。不一致時拒絕文件。
     * @param limits 讀取 header 的資源上限，在展開字典時檢查，超過時拋出 [IllegalArgumentException]。null 時不檢查。
     * @return 玩家、規則與流程設定的保存資料，以及全場牌種字典。
     */
    fun decodeHeader(document: JsonObject, expectedMatchId: Uuid, limits: ReplayReadLimits? = null): DecodedReplayHeader {
        val header = readHeader(document, expectedMatchId, limits?.let { ReplayReadBudget(it) {} })
        val players = header[ReplayFormatKeys.PLAYERS] as? JsonArray ?: error("Replay header lacks players")
        return DecodedReplayHeader(
            players = players.map { element ->
                val player = element as? JsonObject ?: error("Replay player must be an object")
                val id = player[ReplaySourceKeys.ID]?.jsonPrimitive?.contentOrNull
                    ?.let { runCatching { parseCanonicalUuid(it) }.getOrNull() }
                    ?: error("Replay player lacks a valid ID")
                val ai = when (val strategy = player[ReplayFormatKeys.PLAYER_AI]) {
                    null, JsonNull -> null
                    is JsonPrimitive -> strategy.contentOrNull ?: error("Replay AI strategy must be a string")
                    else -> error("Replay AI strategy must be a string")
                }
                DecodedReplayPlayer(id = id, aiStrategyKey = ai)
            },
            rule = header[ReplayFormatKeys.RULE] ?: error("Replay header lacks rule configuration"),
            flow = header[ReplayFormatKeys.FLOW] ?: error("Replay header lacks flow configuration"),
            tileTypes = (header[ReplayFormatKeys.TYPES] as? JsonArray ?: error("Replay header lacks tile types")).toList(),
        )
    }

    /**
     * 只還原 Replay 的 header，並確認格式版本與對局 ID。
     *
     * @param document 已封存的精簡 Replay 文件。
     * @param expectedMatchId 呼叫端預期的對局 ID。不一致時拒絕文件。
     * @param budget 讀取的資源上限。null 時不檢查。
     * @return 還原後的 header。
     */
    private fun readHeader(document: JsonObject, expectedMatchId: Uuid, budget: ReplayReadBudget? = null): JsonObject {
        require(document.keys == setOf(ReplayFormatKeys.FORMAT_VERSION, ReplayFormatKeys.PAYLOAD)) {
            "Replay document contains unexpected fields"
        }
        require(document[ReplayFormatKeys.FORMAT_VERSION]?.jsonPrimitive?.intOrNull == FORMAT_VERSION) {
            "Unsupported replay format version"
        }
        val payload = document[ReplayFormatKeys.PAYLOAD] as? JsonObject ?: error("Replay payload must be an object")
        val headerFields = setOf(ReplayFormatKeys.VERSION, ReplayFormatKeys.HEADER)
        val content = if (budget == null) {
            CompactReplayDictionary.decodeFields(encoded = payload, fields = headerFields)
        } else {
            budget.inspectInput(document)
            val view = CompactReplayDictionary.open(payload, budget)
            JsonObject(view.fields(view.data).filterKeys { it in headerFields }.mapValues { (_, value) -> view.expand(value) })
        }
        require(content.keys == headerFields) {
            "Replay content lacks its header"
        }
        require(content[ReplayFormatKeys.VERSION]?.jsonPrimitive?.intOrNull == FORMAT_VERSION) {
            "Unsupported replay content version"
        }
        val header = content[ReplayFormatKeys.HEADER] as? JsonObject ?: error("Replay header must be an object")
        val matchId = header[ReplayFormatKeys.MATCH]?.jsonPrimitive?.contentOrNull
            ?.let { runCatching { parseCanonicalUuid(it) }.getOrNull() }
            ?: error("Replay header lacks a valid match ID")
        require(expectedMatchId == matchId) { "Replay match ID does not match the request" }
        if (budget != null) checkHeaderLimits(header, budget.limits)
        return header
    }

    /**
     * 確認 header 中的玩家、牌種與呈現字典數量都在上限內。
     *
     * @param header 已還原的 header。
     * @param limits 讀取的資源上限。
     */
    private fun checkHeaderLimits(header: JsonObject, limits: ReplayReadLimits) {
        withinLimit((header[ReplayFormatKeys.PLAYERS] as? JsonArray)?.size ?: 0, limits.maxPlayers)
        withinLimit((header[ReplayFormatKeys.TYPES] as? JsonArray)?.size ?: 0, limits.maxTiles)
        withinLimit((header[ReplayFormatKeys.PRESENTATION_TYPES] as? JsonArray)?.size ?: 0, limits.maxPresentationTypes)
    }

    /**
     * 數量超過上限時拒絕讀取。
     *
     * @param count 數量。
     * @param limit 上限。
     */
    private fun withinLimit(count: Int, limit: Int) {
        if (count > limit) throw ReplayReadException(ReplayReadError.LIMIT_EXCEEDED)
    }

    /**
     * 將完整對局編碼為局內牌索引、玩家座位索引與逐交易投影差異。
     *
     * 牌河與移出手牌的牌以不分規則的格式保存，讀取時不需要規則專屬的轉換。
     *
     * @param events 同一場對局的完整權威事件。
     * @param mapper 將權威事件轉為持久化 DTO 的映射器。
     * @param registries 將桌況與牌種轉為持久化資料所需的註冊表。
     * @param presentationNotes 為每份桌況附上呈現附註的外層來源。
     * @param includeStepFrames 是否保存交易中依序呈現的中間段落（[HistoryFact.TableStepsPresented]）。中間段落可以捨棄：
     *   文件超過讀取上限時，呼叫端可以不保存它們重新編碼。
     * @return 不包含逐張牌 UUID 的精簡 Replay 文件。
     */
    fun encodeCompact(
        events: List<HistoryOutboxEvent>,
        mapper: HistoryRecordingPersistenceMapper,
        registries: PersistenceRegistries,
        presentationNotes: ReplayPresentationNotes,
        includeStepFrames: Boolean = true,
    ): JsonObject {
        require(events.isNotEmpty()) { "Replay requires at least one history event" }
        validateDomainEvents(events)
        val encodedEvents = events.map(mapper::encodePendingEvent)
        val serialized = encodedEvents.map { persistenceJson.encodeToJsonElement(HistoryOutboxEventPersistenceDto.serializer(), it).jsonObject }
        val first = events.first()
        val typeDictionary = linkedMapOf<String, JsonElement>()
        val factTypes = linkedMapOf<String, Int>()
        val presentationTypes = linkedMapOf<JsonElement, Int>()
        val actionTypes = linkedMapOf<String, Int>()
        val patchPaths = linkedMapOf<List<JsonElement>, Int>()
        val rounds = mutableListOf<MutableRound>()
        val players = mutableListOf<JsonElement>()
        var ruleConfig: JsonElement? = null
        var flowConfig: JsonElement? = null
        var current: TableState? = null
        var roundIndex: RoundIndex? = null
        var previousTime = first.occurredAtEpochMillis
        val transactions = events.indices.groupBy { events[it].transactionFirstSequence }.values
        for (indices in transactions) {
            val txEvents = indices.map { events[it] }
            val txJson = indices.map { serialized[it] }
            var parts = linkedMapOf<String, JsonElement>()
            val time = txEvents.first().occurredAtEpochMillis
            if (time != previousTime) parts[ReplayFormatKeys.TIME_DELTA] = JsonPrimitive(time - previousTime)
            previousTime = time
            var openedRound = false
            var tableChanged = false
            val transactionBefore = current
            var stepFrames: Pair<HistoryFact.TableStepsPresented, JsonObject>? = null
            val facts = mutableListOf<Pair<JsonObject, String?>>()
            for ((event, encoded) in txEvents.zip(txJson)) {
                when (val fact = event.fact) {
                    is HistoryFact.MatchStarted, is HistoryFact.RoundStarted -> {
                        check(!openedRound && !tableChanged) { "A transaction cannot open multiple rounds" }
                        // 同一筆權威交易中先於開局的事實（例如上一局結束）屬於上一局，作為上一局的最後一筆交易保存。
                        if (facts.isNotEmpty()) {
                            putFacts(parts, facts, checkNotNull(roundIndex) { "Replay event precedes a round opening" }, factTypes, actionTypes, presentationTypes)
                            rounds.last().transactions += JsonObject(parts)
                            parts = linkedMapOf()
                            facts.clear()
                        }
                        val openingState = when (fact) {
                            is HistoryFact.MatchStarted -> fact.tableState
                            is HistoryFact.RoundStarted -> fact.tableState
                        }
                        current = openingState
                        val factJson = encoded[ReplaySourceKeys.FACT] as? JsonObject ?: error("Replay opening event lacks its fact")
                        val stateJson = factJson[ReplaySourceKeys.STATE]?.jsonObject ?: error("Replay opening fact lacks state")
                        if (ruleConfig == null) {
                            ruleConfig = stateJson[ReplaySourceKeys.CONFIG]
                            flowConfig = factJson[ReplaySourceKeys.FLOW_CONFIG]
                            val aiStrategyKeys = checkNotNull((fact as? HistoryFact.MatchStarted)?.aiPlayerStrategyKeys) {
                                "Replay must open with match start"
                            }
                            players += openingState.players.sortedBy { it.initialSeatIndex }.map { player ->
                                JsonObject(mapOf(ReplaySourceKeys.ID to JsonPrimitive(player.id.toString()), ReplayFormatKeys.PLAYER_AI to (aiStrategyKeys[player.id]?.let(::JsonPrimitive) ?: JsonNull)))
                            }
                        }
                        val openingIndex = createRoundIndex(openingState, typeDictionary, registries.replayCompactTypeKeys)
                        roundIndex = openingIndex
                        rounds += MutableRound(
                            number = rounds.size + 1,
                            tileTypes = openingIndex.tileTypes.toList(),
                            initial = project(openingState, openingIndex, registries, presentationNotes),
                            transactions = mutableListOf(),
                        )
                        parts[ReplayFormatKeys.ROUND_OPENING] = JsonPrimitive(true)
                        openedRound = true
                    }
                    is HistoryFact.TableChanged -> {
                        check(!tableChanged) { "A transaction must contain one table result" }
                        current = when (val result = fact.result) {
                            is HistoryTableResult.Change -> result.change.applyTo(checkNotNull(current))
                            is HistoryTableResult.Checkpoint -> result.tableState
                        }
                        tableChanged = true
                    }
                    is HistoryFact.TableStepsPresented -> {
                        check(stepFrames == null) { "A transaction must contain at most one step presentation" }
                        stepFrames = fact to (encoded[ReplaySourceKeys.FACT]?.jsonObject ?: error("Replay step presentation must be an object"))
                    }
                    is HistoryFact.ActionAccepted -> {
                        val actionFact = encoded[ReplaySourceKeys.FACT]?.jsonObject ?: error("Replay action fact must be an object")
                        val result = actionFact[ReplaySourceKeys.RESULT] as? JsonObject ?: error("Replay action result must be an object")
                        val directTiles = result[ReplaySourceKeys.AFFECTED_TILE_IDS] as? JsonArray ?: error("Replay affected tiles must be an array")
                        val revealedTiles = result[ReplaySourceKeys.NEWLY_REVEALED_TILE_IDS] as? JsonArray ?: error("Replay revealed tiles must be an array")
                        val reduced = actionFact.filterKeys { it != ReplaySourceKeys.RESULT }.toMutableMap()
                        if (directTiles.isNotEmpty()) reduced[ReplaySourceKeys.DIRECT_TILES] = directTiles
                        if (revealedTiles.isNotEmpty()) reduced[ReplaySourceKeys.REVEALED_TILES] = revealedTiles
                        facts += JsonObject(reduced) to event.actorPlayerId?.toString()
                    }
                    else -> facts += (encoded[ReplaySourceKeys.FACT]?.jsonObject ?: error("Replay fact must be an object")) to event.actorPlayerId?.toString()
                }
            }
            val index = checkNotNull(roundIndex) { "Replay event precedes a round opening" }
            val state = checkNotNull(current) { "Replay transaction has no table state" }
            // 繞一圈回到原桌況的交易沒有結果補丁，中間段落照樣保存。
            val presentedSteps = stepFrames?.takeIf { includeStepFrames && !openedRound }
            val frameStates = presentedSteps?.let { (fact, _) ->
                var frameState = checkNotNull(transactionBefore) { "Replay step presentation precedes a round opening" }
                fact.frames.map { frame ->
                    frameState = when (val result = frame.result) {
                        is HistoryTableResult.Change -> result.change.applyTo(frameState)
                        is HistoryTableResult.Checkpoint -> result.tableState
                    }
                    frameState
                }
            }
            // 只在中間段落出現的牌也要在交易開頭宣告。
            val declarations = frameStates.orEmpty().flatMap { declareNewTiles(it, index, typeDictionary) } + declareNewTiles(state, index, typeDictionary)
            if (declarations.isNotEmpty()) parts[ReplayFormatKeys.NEW_TILES] = JsonArray(declarations.map(::JsonPrimitive))
            if (facts.isNotEmpty()) putFacts(parts, facts, index, factTypes, actionTypes, presentationTypes)
            val round = rounds.last()
            if (presentedSteps != null && frameStates != null) {
                val frameJson = presentedSteps.second[ReplaySourceKeys.FRAMES] as? JsonArray ?: error("Replay step frames must be an array")
                var previous = round.replayed
                parts[ReplayFormatKeys.STEP_FRAMES] = JsonArray(
                    content = frameStates.zip(frameJson) { frameState, encodedFrame ->
                        val projected = project(frameState, index, registries, presentationNotes)
                        val patch = JsonDelta.diff(previous, projected)?.let { FlatPatchCodec.encode(it, patchPaths) }
                        previous = patch?.let { FlatPatchCodec.apply(previous, it, patchPaths.keys.toList()) } ?: previous
                        stepFrame(encodedFrame.jsonObject, patch, index, presentationTypes)
                    },
                )
            }
            if (tableChanged) {
                val after = project(state, index, registries, presentationNotes)
                val before = if (openedRound) round.initial else round.replayed
                val delta = JsonDelta.diff(before, after)
                val patch = delta?.let { FlatPatchCodec.encode(it, patchPaths) }
                parts[ReplayFormatKeys.PATCH] = patch ?: JsonNull
                round.replayed = patch?.let { FlatPatchCodec.apply(before, it, patchPaths.keys.toList()) } ?: before
            } else if (openedRound) {
                round.replayed = round.initial
            }
            round.transactions += JsonObject(parts)
        }
        require(presentationTypes.size <= ReplayReadLimits().maxPresentationTypes) { "Replay tile presentation dictionary exceeds the readable limit" }
        val header = linkedMapOf<String, JsonElement>(
            ReplayFormatKeys.MATCH to JsonPrimitive(first.matchId.toString()), ReplayFormatKeys.VENUE to JsonPrimitive(first.venueId.toString()),
            ReplayFormatKeys.PLAYERS to JsonArray(players), ReplayFormatKeys.RULE to checkNotNull(ruleConfig), ReplayFormatKeys.FLOW to checkNotNull(flowConfig),
            ReplayFormatKeys.TYPES to JsonArray(typeDictionary.values.toList()), ReplayFormatKeys.TIME to JsonPrimitive(first.occurredAtEpochMillis),
            ReplayFormatKeys.PATCH_PATHS to JsonArray(patchPaths.keys.map(::JsonArray)), ReplayFormatKeys.FACT_TYPES to JsonArray(factTypes.keys.map(::JsonPrimitive)),
            ReplayFormatKeys.ACTION_TYPES to JsonArray(actionTypes.keys.map(::JsonPrimitive)), ReplayFormatKeys.PRESENTATION_TYPES to JsonArray(presentationTypes.keys.toList()),
        )
        val content = JsonObject(mapOf(ReplayFormatKeys.VERSION to JsonPrimitive(FORMAT_VERSION), ReplayFormatKeys.HEADER to JsonObject(header), ReplayFormatKeys.ROUNDS to JsonArray(rounds.map { it.toJson() })))
        return JsonObject(mapOf(ReplayFormatKeys.FORMAT_VERSION to JsonPrimitive(FORMAT_VERSION), ReplayFormatKeys.PAYLOAD to CompactReplayDictionary.encode(content)))
    }

    /**
     * 解碼精簡 Replay 的逐交易遊戲內容投影。
     *
     * 此方法只重建查閱所需的投影，不重新執行規則、不重建實體牌 UUID，亦不還原
     * 實體牌牆布局或逐幀呈現。
     *
     * @param document [encodeCompact] 產生的 Replay 文件。
     * @return 每局依交易順序排列的投影、語意事實與新牌宣告。
     */
    fun decodeCompact(document: JsonObject): List<List<DecodedReplayTransaction>> = decodeRounds(document).map { it.transactions }

    /**
     * 解碼精簡 Replay 的每一局：開局牌種、開局投影與逐交易內容。
     *
     * 與 [decodeCompact] 相同，只重建查閱所需的投影，不重新執行規則。
     *
     * @param document [encodeCompact] 產生的 Replay 文件。
     * @return 依局序排列的各局內容。
     */
    fun decodeRounds(document: JsonObject): List<DecodedReplayRound> {
        val rounds = mutableListOf<DecodedReplayRound>()
        var transactions = mutableListOf<DecodedReplayTransaction>()
        visitRounds(
            document = document,
            visitor = object : ReplayRoundVisitor {
                override fun round(number: Int, openingTileTypes: List<Int>, initial: JsonElement) {
                    transactions = mutableListOf()
                    rounds += DecodedReplayRound(number, openingTileTypes, initial, transactions)
                }

                override fun transaction(transaction: DecodedReplayTransaction) {
                    transactions += transaction
                }
            },
        )
        return rounds
    }

    /**
     * 依序走過精簡 Replay 的每一局與每筆交易，不保留已交給 [visitor] 的內容。
     *
     * 與 [decodeRounds] 內容相同；呼叫端可以邊走邊處理，不必同時持有整場的每份投影。
     *
     * @param document [encodeCompact] 產生的 Replay 文件。
     * @param visitor 依序收到每一局的開局內容與其後的每筆交易。
     * @param limits 整場讀取共用的資源上限，在展開字典與重建每份投影時檢查，超過時拋出 [IllegalArgumentException]。
     * null 時不檢查，與 [decodeRounds] 相同。
     */
    fun visitRounds(document: JsonObject, visitor: ReplayRoundVisitor, limits: ReplayReadLimits? = null) {
        require(document.keys == setOf(ReplayFormatKeys.FORMAT_VERSION, ReplayFormatKeys.PAYLOAD)) { "Replay document contains unexpected fields" }
        require(document[ReplayFormatKeys.FORMAT_VERSION]?.jsonPrimitive?.intOrNull == FORMAT_VERSION) { "Unsupported replay format version" }
        val budget = limits?.let { ReplayReadBudget(it) {} }
        budget?.inspectInput(document)
        val payload = document[ReplayFormatKeys.PAYLOAD] as? JsonObject ?: error("Replay payload must be an object")
        val expanded = if (budget == null) {
            CompactReplayDictionary.decode(payload)
        } else {
            CompactReplayDictionary.open(payload, budget).let { view -> view.expand(view.data) }
        }
        val content = expanded as? JsonObject ?: error("Replay content must be an object")
        require(content.keys == setOf(ReplayFormatKeys.VERSION, ReplayFormatKeys.HEADER, ReplayFormatKeys.ROUNDS)) { "Replay content contains unexpected fields" }
        require(content[ReplayFormatKeys.VERSION]?.jsonPrimitive?.intOrNull == FORMAT_VERSION) { "Unsupported replay content version" }
        val header = content[ReplayFormatKeys.HEADER] as? JsonObject ?: error("Replay header must be an object")
        budget?.let { checkHeaderLimits(header, it.limits) }
        val players = header[ReplayFormatKeys.PLAYERS] as? JsonArray ?: error("Replay header lacks players")
        require(players.isNotEmpty()) { "Replay requires at least one player" }
        val tileTypes = header[ReplayFormatKeys.TYPES] as? JsonArray ?: error("Replay header lacks tile types")
        val factTypes = readDictionary(header[ReplayFormatKeys.FACT_TYPES], "fact types")
        val actionTypes = readDictionary(header[ReplayFormatKeys.ACTION_TYPES], "action types")
        val presentationTypes = header[ReplayFormatKeys.PRESENTATION_TYPES] as? JsonArray ?: error("Replay header lacks presentation types")
        val encodedPaths = header[ReplayFormatKeys.PATCH_PATHS] as? JsonArray ?: error("Replay header lacks patch paths")
        val paths = encodedPaths.map { path ->
            val segments = path as? JsonArray ?: error("Replay patch path must be an array")
            segments.toList()
        }
        val rounds = content[ReplayFormatKeys.ROUNDS] as? JsonArray ?: error("Replay rounds must be an array")
        budget?.let { withinLimit(rounds.size, it.limits.maxRounds) }
        rounds.forEach { roundElement ->
            val round = roundElement as? JsonObject ?: error("Replay round must be an object")
            val number = (round[ReplayFormatKeys.ROUND_NUMBER] as? JsonPrimitive)?.intOrNull ?: error("Replay round lacks its number")
            val initial = round[ReplayFormatKeys.INITIAL] ?: error("Replay round lacks initial projection")
            var projection = initial
            val openingTiles = round[ReplayFormatKeys.TILES] as? JsonArray ?: error("Replay round lacks tile types")
            budget?.let { withinLimit(openingTiles.size, it.limits.maxTiles) }
            val openingTileTypes = openingTiles.map { requireTypeIndex(it, tileTypes.size) }
            val transactions = round[ReplayFormatKeys.TRANSACTIONS] as? JsonArray ?: error("Replay transactions must be an array")
            budget?.let { withinLimit(transactions.size, it.limits.maxTransactionsPerRound) }
            budget?.inspectProjection(initial)
            // 這一局已宣告的實體牌數，開局的牌加上之後每筆交易新宣告的牌。
            var roundTiles = openingTiles.size
            visitor.round(number, openingTileTypes, initial)
            transactions.forEach { transactionElement ->
                val transaction = transactionElement as? JsonObject ?: error("Replay transaction must be an object")
                require(transaction.keys.all { it in TRANSACTION_KEYS }) { "Replay transaction contains unexpected fields" }
                val newTileTypes = when (val declared = transaction[ReplayFormatKeys.NEW_TILES]) {
                    null -> emptyList()
                    is JsonArray -> {
                        roundTiles += declared.size
                        budget?.let { withinLimit(roundTiles, it.limits.maxTiles) }
                        declared.map { requireTypeIndex(it, tileTypes.size) }
                    }
                    else -> error("Replay new tile types must be an array")
                }
                val facts = decodeFacts(transaction[ReplayFormatKeys.FACTS], factTypes, actionTypes, budget).map { expandPresentations(it, presentationTypes) }
                val actorSeats = when (val encodedActors = transaction[ReplayFormatKeys.ACTORS]) {
                    null -> List(facts.size) { null }
                    is JsonArray -> {
                        require(encodedActors.size == facts.size) { "Replay actor count does not match fact count" }
                        encodedActors.map { actor ->
                            if (actor == JsonNull) {
                                null
                            } else {
                                val seat = (actor as? JsonPrimitive)?.intOrNull ?: error("Replay actor seat must be an integer")
                                require(seat in players.indices) { "Replay actor seat is out of range" }
                                seat
                            }
                        }
                    }
                    is JsonPrimitive -> {
                        val seat = encodedActors.intOrNull ?: error("Replay actor seat must be an integer")
                        require(seat in players.indices) { "Replay actor seat is out of range" }
                        List(facts.size) { seat }
                    }
                    else -> error("Replay actors must be an array or integer")
                }
                val frames = transaction[ReplayFormatKeys.STEP_FRAMES]?.let { encodedFrames ->
                    decodeStepFrames(encodedFrames, projection, roundTiles, players.size, presentationTypes.size, paths, budget)
                }.orEmpty()
                val patch = transaction[ReplayFormatKeys.PATCH]
                if (patch != null && patch !is JsonNull) {
                    val operations = patch as? JsonArray ?: error("Replay patch must be an array")
                    projection = if (budget == null) FlatPatchCodec.apply(projection, operations, paths) else FlatPatchCodec.applyBounded(projection, operations, paths, budget)
                }
                budget?.transactionRebuilt()
                val opening = when (val flag = transaction[ReplayFormatKeys.ROUND_OPENING]) {
                    null -> false
                    is JsonPrimitive -> flag.takeUnless { it.isString }?.booleanOrNull ?: error("Replay round opening flag must be a boolean")
                    else -> error("Replay round opening flag must be a boolean")
                }
                visitor.transaction(DecodedReplayTransaction(projection, facts, actorSeats, newTileTypes, opening, frames))
            }
        }
    }

    /**
     * 驗證並還原一筆交易的中間段落。
     *
     * @param value 段落清單。
     * @param before 交易前的投影，第一段的差異以它為基準。
     * @param tileCount 這筆交易宣告後本局的牌數。
     * @param seatCount 玩家數。
     * @param presentationTypeCount 牌張呈現字典的項目數。
     * @param paths 差異路徑字典。
     * @param budget 有界讀取的工作預算。沒有時不限制。
     * @return 依序每一段的投影。
     */
    internal fun decodeStepFrames(
        value: JsonElement,
        before: JsonElement,
        tileCount: Int,
        seatCount: Int,
        presentationTypeCount: Int,
        paths: List<List<JsonElement>>,
        budget: ReplayReadBudget?,
    ): List<JsonElement> {
        val frames = value as? JsonArray ?: error("Replay step frames must be an array")
        require(frames.size in 1..HistoryStepFrame.MAX_PER_TRANSACTION) { "Replay step frame count is out of range" }
        var projection = before
        return frames.map { element ->
            val frame = element as? JsonObject ?: error("Replay step frame must be an object")
            require(frame.keys.all { it in STEP_FRAME_KEYS }) { "Replay step frame contains unexpected fields" }
            val patch = frame[ReplayFormatKeys.PATCH] ?: error("Replay step frame lacks its patch")
            if (patch !is JsonNull) {
                val operations = patch as? JsonArray ?: error("Replay step frame patch must be an array")
                projection = if (budget == null) FlatPatchCodec.apply(projection, operations, paths) else FlatPatchCodec.applyBounded(projection, operations, paths, budget)
            }
            frame[ReplayFormatKeys.FRAME_PRESENTATIONS]?.let { presentations ->
                (presentations as? JsonObject ?: error("Replay step frame presentations must be an object")).forEach { (tile, code) ->
                    require(tile.toIntOrNull() in 0 until tileCount) { "Replay step frame presentation refers to an undeclared tile" }
                    require((code as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull in 0 until presentationTypeCount) {
                        "Replay step frame presentation code is out of range"
                    }
                }
            }
            frame[ReplayFormatKeys.FRAME_SORTED_SEATS]?.let { seats ->
                (seats as? JsonArray ?: error("Replay step frame sorted seats must be an array")).forEach { seat ->
                    require((seat as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull in 0 until seatCount) { "Replay step frame seat is out of range" }
                }
            }
            budget?.transactionRebuilt()
            projection
        }
    }

    /**
     * 驗證種類字典的內容與型別。
     *
     * @param value 待讀取的字典 JSON 值。
     * @param name 用於錯誤訊息的字典名稱。
     * @return 依索引排列的種類識別碼。
     */
    private fun readDictionary(value: JsonElement?, name: String): List<String> {
        val entries = value as? JsonArray ?: error("Replay header lacks $name")
        return entries.map { entry ->
            val primitive = entry as? JsonPrimitive ?: error("Replay $name entry must be a string")
            require(primitive.isString) { "Replay $name entry must be a string" }
            primitive.content
        }
    }

    /**
     * 驗證牌種索引並回傳其整數值。
     *
     * @param value 待驗證的 JSON 值。
     * @param typeCount 可引用的牌種數量。
     * @return 有效的牌種索引。
     */
    private fun requireTypeIndex(value: JsonElement, typeCount: Int): Int {
        val index = (value as? JsonPrimitive)?.intOrNull ?: error("Replay tile type index must be an integer")
        require(index in 0 until typeCount) { "Replay tile type index is out of range" }
        return index
    }

    /**
     * 解碼交易中的單筆或多筆語意事實。
     *
     * @param value 交易中的事實資料。缺少時代表沒有語意事實。
     * @param factTypes 依索引排列的語意事實種類。
     * @param actionTypes 依索引排列的動作種類。
     * @param budget 有界讀取預算。完整解碼時為 null。
     * @return 依原順序排列的語意事實。
     */
    internal fun decodeFacts(value: JsonElement?, factTypes: List<String>, actionTypes: List<String>, budget: ReplayReadBudget? = null): List<JsonObject> {
        if (value == null) return emptyList()
        val encoded = value as? JsonArray ?: error("Replay facts must be an array")
        if (budget != null && encoded.firstOrNull() is JsonArray && encoded.size > budget.limits.maxFactsPerTransaction) throw ReplayReadException(ReplayReadError.LIMIT_EXCEEDED)
        val facts = if (encoded.firstOrNull() is JsonArray) {
            encoded.map { it as? JsonArray ?: error("Replay fact must be an array") }
        } else {
            listOf(encoded)
        }
        if (budget != null && facts.size > budget.limits.maxFactsPerTransaction) throw ReplayReadException(ReplayReadError.LIMIT_EXCEEDED)
        return facts.map {
            budget?.charge(it.size.toLong() + 1)
            CompactFactCodec.decode(it, factTypes, actionTypes)
        }
    }

    /**
     * 驗證權威事件的場次、序號、交易邊界與終局標記。
     *
     * @param events 同一場對局的完整有序事件。
     */
    private fun validateDomainEvents(events: List<HistoryOutboxEvent>) {
        require(events.none { it.fact is HistoryFact.MatchAborted }) { "Aborted matches cannot be archived as complete replays" }
        require(events.first().sequence == 1L && events.first().fact is HistoryFact.MatchStarted) {
            "Replay must begin with match start at sequence one"
        }
        require(events.zipWithNext().all { (before, after) -> before.sequence + 1L == after.sequence }) {
            "Replay event sequence is not contiguous"
        }
        require(events.all { it.matchId == events.first().matchId && it.venueId == events.first().venueId }) {
            "Replay events must belong to one match and venue"
        }
        var transactionStart = 0L
        var transactionTime = Long.MIN_VALUE
        events.forEach { event ->
            if (event.transactionFirstSequence == event.sequence) {
                require(event.occurredAtEpochMillis >= transactionTime) { "Replay event time is not monotonic" }
                transactionStart = event.sequence
                transactionTime = event.occurredAtEpochMillis
            } else {
                require(event.transactionFirstSequence == transactionStart) { "Replay transaction boundary is invalid" }
                require(event.occurredAtEpochMillis == transactionTime) { "Replay transaction contains different event times" }
            }
        }
        require(events.count { it.fact is HistoryFact.MatchStarted } == 1) { "Replay must contain exactly one match start" }
        require(events.count { it.fact is HistoryFact.MatchCompleted } == 1) { "Replay must contain exactly one match completion" }
        val completionIndex = events.indexOfFirst { it.fact is HistoryFact.MatchCompleted }
        val completion = events[completionIndex]
        var tailIndex = completionIndex + 1
        // 權威交易在語意事實之後附加分段呈現、牌張呈現與唯一桌況結果；終局收取供託的分數變更也屬於同一交易。
        if (events.getOrNull(tailIndex)?.fact is HistoryFact.TableStepsPresented) {
            require(events[tailIndex].transactionFirstSequence == completion.transactionFirstSequence) {
                "Replay step presentation after match completion must belong to the completion transaction"
            }
            tailIndex++
        }
        if (events.getOrNull(tailIndex)?.fact is HistoryFact.TilePresentationChanged) {
            require(events[tailIndex].transactionFirstSequence == completion.transactionFirstSequence) {
                "Replay tile presentation after match completion must belong to the completion transaction"
            }
            tailIndex++
        }
        if (events.getOrNull(tailIndex)?.fact is HistoryFact.TableChanged) {
            require(events[tailIndex].transactionFirstSequence == completion.transactionFirstSequence) {
                "Replay table result after match completion must belong to the completion transaction"
            }
            tailIndex++
            require(events.getOrNull(tailIndex)?.transactionFirstSequence != completion.transactionFirstSequence) {
                "Replay completion table result must be the last event of its transaction"
            }
        }
        require(events.drop(tailIndex).all { it.fact is HistoryFact.ReturnedToRoom }) {
            "Replay permits only return-to-room events after the completion transaction"
        }
    }

    /**
     * 將桌況建成局內牌與玩家索引。
     *
     * @param state 開局時的權威桌況。
     * @param types 跨局牌種內容到字典值的可變對照。
     * @param compactPayloadTypeKeys 登記為可壓縮的資料 type key。
     * @return 本局牌與玩家的索引。
     */
    private fun createRoundIndex(
        state: TableState,
        types: MutableMap<String, JsonElement>,
        compactPayloadTypeKeys: Set<String>,
    ): RoundIndex {
        val tiles = buildList {
            addAll(state.tileWall.getAllTiles())
            addAll(state.reservedWallTiles)
            state.players.forEach { player ->
                addAll(player.hand.allTiles)
                player.discardPile.entries.mapTo(this) { entry -> entry.tile }
            }
        }
        val tileIds = tiles.map { it.id.toString() }
        require(tileIds.size == tileIds.distinct().size) { "Replay opening contains duplicate tile identifiers" }
        val encoded = tiles.associate { it.id.toString() to persistenceJson.encodeToJsonElement(it.tile.toPersistenceDto()) }
        val codes = tiles.map { tile -> types.getOrPut(encoded.getValue(tile.id.toString()).toString()) { encoded.getValue(tile.id.toString()) }.let { types.keys.indexOf(encoded.getValue(tile.id.toString()).toString()) } }
        return RoundIndex(
            tileIds = tileIds.withIndex().associateTo(linkedMapOf()) { it.value to it.index },
            tileTypes = codes.toMutableList(),
            encodedTiles = encoded.toMutableMap(),
            playerIds = state.players.associate { it.id.toString() to it.initialSeatIndex },
            typeDictionary = types,
            compactPayloadTypeKeys = compactPayloadTypeKeys,
        )
    }

    /**
     * 將交易期間新出現的牌加入局內牌索引。
     *
     * @param state 交易後的權威桌況。
     * @param index 本局牌與玩家的索引。
     * @param types 跨局牌種內容到字典值的可變對照。
     * @return 本次交易新宣告牌的牌種索引。
     */
    private fun declareNewTiles(state: TableState, index: RoundIndex, types: MutableMap<String, JsonElement>): List<Int> {
        val visible = buildList {
            addAll(state.tileWall.getAllTiles())
            addAll(state.reservedWallTiles)
            state.players.forEach { player ->
                addAll(player.hand.allTiles)
                player.discardPile.entries.mapTo(this) { entry -> entry.tile }
            }
        }
        val result = mutableListOf<Int>()
        visible.forEach { identified ->
            val id = identified.id.toString()
            val tileJson = persistenceJson.encodeToJsonElement(identified.tile.toPersistenceDto())
            if (id in index.tileIds) {
                require(index.encodedTiles[id] == tileJson) { "Replay tile type changed for an existing tile" }
            } else {
                val typeCode = types.getOrPut(tileJson.toString()) { tileJson }.let { types.keys.indexOf(tileJson.toString()) }
                index.tileIds[id] = index.tileTypes.size
                index.tileTypes += typeCode
                index.encodedTiles[id] = tileJson
                result += typeCode
            }
        }
        return result
    }

    /**
     * 將桌況只保留可查閱的遊戲內容，排除實體布局、動作歷史與規則狀態。
     *
     * 規則自己格式的牌河轉成不分規則的牌河清單，移出手牌的牌另列一份清單，讀取端不需要規則專屬的轉換。
     *
     * @param state 待投影的權威桌況。
     * @param index 本局牌與玩家的索引。
     * @param registries 桌況 DTO 編碼所需的擴充 registry。
     * @param presentationNotes 外層附上的呈現附註來源。
     * @return 已將牌與玩家參照轉為索引的內容投影。
     */
    private fun project(
        state: TableState,
        index: RoundIndex,
        registries: PersistenceRegistries,
        presentationNotes: ReplayPresentationNotes,
    ): JsonElement {
        val encoded = persistenceJson.encodeToJsonElement(state.toPersistenceDto(registries.ruleConfigs, registries.discardPiles, registries.exhaustiveDrawReasons, registries.extensionGameActions, registries.components)).jsonObject
        val gameplay = encoded.filterKeys { it !in PROJECTION_EXCLUDED_TABLE_KEYS }.toMutableMap()
        gameplay[ReplaySourceKeys.PHYSICAL_WALL_LAYOUT] = index.wallLayout.project(
            layout = state.physicalWallLayout,
            wallTileIds = state.tileWall.getAllTiles().map { it.id } + state.reservedWallTiles.map { it.id },
        ) { tileId -> index.tileIds.getValue(tileId.toString()) }
        val notes = presentationNotes.notesFor(state)
        // 視窗身分只用於驗證即時提交，不屬於可回放的牌局內容。
        (gameplay[ReplaySourceKeys.TURN_PHASE] as? JsonObject)?.let { phase ->
            (phase[ReplaySourceKeys.TURN_PHASE_REACTION] as? JsonObject)?.let { reaction ->
                gameplay[ReplaySourceKeys.TURN_PHASE] = JsonObject(
                    content = phase + (ReplaySourceKeys.TURN_PHASE_REACTION to JsonObject(reaction.filterKeys { it != ReplaySourceKeys.ID })),
                )
            }
        }
        val encodedPlayers = encoded[ReplayFormatKeys.PLAYERS] as? JsonArray ?: error("Replay player projection is missing")
        require(encodedPlayers.size == state.players.size) { "Replay player projection does not match the table" }
        gameplay[ReplayFormatKeys.PLAYERS] = JsonArray(
            content = encodedPlayers.zip(state.players) { encodedPlayer, player ->
                val projected = (encodedPlayer as JsonObject).filterKeys { it !in PROJECTION_EXCLUDED_PLAYER_KEYS }.toMutableMap()
                projected[ReplayFormatKeys.DISCARDS] = JsonArray(player.discardPile.entries.map { projectDiscard(it, registries) })
                JsonObject(projected)
            },
        )
        // 附註由外層定義且不含 UUID，放在轉換之後，不改動其中的值。
        return JsonObject(translate(JsonObject(gameplay), index).jsonObject + (ReplayFormatKeys.PRESENTATION_NOTES to (notes ?: JsonNull)))
    }

    /**
     * 將一張捨牌轉成不分規則的牌河項目。未鳴走與沒有標記時省略對應欄位。
     *
     * @param entry 規則的捨牌紀錄。
     * @param registries 保存此紀錄牌張版本所需的轉換。
     * @return 以牌 UUID 參照牌的牌河項目，之後由 [translate] 轉成局內索引。
     */
    private fun projectDiscard(entry: DiscardPile.DiscardEntry, registries: PersistenceRegistries): JsonObject = JsonObject(
        content = buildMap {
            put(ReplayFormatKeys.DISCARD_TILE, persistenceJson.encodeToJsonElement(entry.tile.toPersistenceDto(registries.components)))
            if (entry.isTaken) put(ReplayFormatKeys.DISCARD_TAKEN, JsonPrimitive(true))
            val markers = entry.publicMarkerIds
            if (markers.isNotEmpty()) put(ReplayFormatKeys.DISCARD_MARKERS, JsonArray(markers.sorted().map(::JsonPrimitive)))
        },
    )

    /**
     * 將事實中的牌與玩家 UUID 翻譯成局內整數索引。
     *
     * @param fact 待轉換的序列化語意事實。
     * @param index 本局牌與玩家的索引。
     * @return 使用局內索引的語意事實。
     */
    private fun translateFact(fact: JsonObject, index: RoundIndex): JsonObject = translate(fact, index) as JsonObject

    /**
     * 將一筆交易的語意事實與行為者寫入 [parts]。
     *
     * @param parts 正在建立的交易欄位。
     * @param facts 依序排列的事實與行為者玩家 ID。
     * @param index 事實所屬局的牌與玩家索引。
     * @param factTypes 事實種類字典。
     * @param actionTypes 動作種類字典。
     * @param presentationTypes 牌張呈現字典。
     */
    private fun putFacts(
        parts: MutableMap<String, JsonElement>,
        facts: List<Pair<JsonObject, String?>>,
        index: RoundIndex,
        factTypes: MutableMap<String, Int>,
        actionTypes: MutableMap<String, Int>,
        presentationTypes: MutableMap<JsonElement, Int>,
    ) {
        val compactFacts = facts.map { (fact, _) -> compactPresentations(translateFact(fact, index), presentationTypes) }
        parts[ReplayFormatKeys.FACTS] = if (compactFacts.size == 1) CompactFactCodec.encode(compactFacts.single(), factTypes, actionTypes) else JsonArray(compactFacts.map { CompactFactCodec.encode(it, factTypes, actionTypes) })
        val actors = facts.map { (_, actorId) ->
            actorId?.let { JsonPrimitive(index.playerIds[it] ?: error("Replay actor is not a match player: $it")) } ?: JsonNull
        }
        if (actors.any { it != JsonNull }) {
            parts[ReplayFormatKeys.ACTORS] = if (actors.distinct().size == 1) actors.first() else JsonArray(actors)
        }
    }

    /**
     * 編碼一個中間段落。
     *
     * @param frame 段落的持久化 JSON，牌與玩家以 UUID 參照。
     * @param patch 相對前一段的投影差異。沒有變化時為 null。
     * @param index 本局牌與玩家的索引。
     * @param presentationTypes 牌張呈現字典。
     * @return 以局內索引與字典代碼表示的段落。
     */
    private fun stepFrame(frame: JsonObject, patch: JsonElement?, index: RoundIndex, presentationTypes: MutableMap<JsonElement, Int>): JsonObject {
        val presentations = translate(frame[ReplaySourceKeys.PRESENTATIONS] ?: JsonObject(emptyMap()), index) as? JsonObject
            ?: error("Replay step frame presentations must be an object")
        val sorted = translate(frame[ReplaySourceKeys.SORTED_PLAYER_IDS] ?: JsonArray(emptyList()), index) as? JsonArray
            ?: error("Replay step frame sorted players must be an array")
        return JsonObject(
            content = buildMap {
                put(ReplayFormatKeys.PATCH, patch ?: JsonNull)
                if (presentations.isNotEmpty()) {
                    put(ReplayFormatKeys.FRAME_PRESENTATIONS, JsonObject(presentations.mapValues { (_, value) -> JsonPrimitive(presentationTypes.getOrPut(value) { presentationTypes.size }) }))
                }
                if (sorted.isNotEmpty()) put(ReplayFormatKeys.FRAME_SORTED_SEATS, sorted)
            },
        )
    }

    /**
     * 將牌張呈現變化事實中的呈現結果換成字典代碼。其他事實原樣回傳。
     *
     * @param fact 已翻譯局內索引的事實。
     * @param presentationTypes 牌張呈現字典。
     * @return 呈現結果改為字典代碼的事實。
     */
    private fun compactPresentations(fact: JsonObject, presentationTypes: MutableMap<JsonElement, Int>): JsonObject {
        if ((fact[ReplaySourceKeys.TYPE] as? JsonPrimitive)?.content != HistoryFactTypeKeys.TILE_PRESENTATION_CHANGED) return fact
        val presentations = fact.getValue(ReplaySourceKeys.PRESENTATIONS) as JsonObject
        val codes = presentations.mapValues { (_, value) -> JsonPrimitive(presentationTypes.getOrPut(value) { presentationTypes.size }) }
        return JsonObject(fact + (ReplaySourceKeys.PRESENTATIONS to JsonObject(codes)))
    }

    /**
     * 將牌張呈現變化事實中的字典代碼還原為呈現結果。其他事實原樣回傳。
     *
     * @param fact 已解碼的事實。
     * @param presentationTypes 牌張呈現字典。
     * @return 呈現結果已還原的事實。
     */
    private fun expandPresentations(fact: JsonObject, presentationTypes: JsonArray): JsonObject {
        if ((fact[ReplaySourceKeys.TYPE] as? JsonPrimitive)?.content != HistoryFactTypeKeys.TILE_PRESENTATION_CHANGED) return fact
        val presentations = fact[ReplaySourceKeys.PRESENTATIONS] as? JsonObject ?: error("Replay tile presentations must be an object")
        val expanded = presentations.mapValues { (_, code) ->
            val index = (code as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: error("Replay tile presentation code must be an integer")
            require(index in presentationTypes.indices) { "Replay tile presentation code is out of range" }
            presentationTypes[index]
        }
        return JsonObject(fact + (ReplaySourceKeys.PRESENTATIONS to JsonObject(expanded)))
    }

    /**
     * 遞迴翻譯牌、玩家及牌種參照。
     *
     * 結算明細的公開牌面不是局內牌或牌種參照，原樣保留。
     *
     * @param element 待轉換的 JSON 節點。
     * @param index 本局牌與玩家的索引。
     * @return 使用局內索引的 JSON 節點。
     */
    private fun translate(element: JsonElement, index: RoundIndex): JsonElement = when (element) {
        is JsonObject if (element[ReplaySourceKeys.TYPE] as? JsonPrimitive)?.content == HistoryDetailValueTypeKeys.TILE_FACES -> element
        is JsonObject -> {
            val typeCode = index.typeCodeOf(element)
            val tileId = (element[ReplaySourceKeys.ID] as? JsonPrimitive)?.content
            if (typeCode >= 0) {
                JsonPrimitive(typeCode)
            } else if (tileId != null && element.keys == PHYSICAL_TILE_KEYS && tileId in index.tileIds) {
                val components = element.getValue(ReplaySourceKeys.COMPONENTS) as JsonArray
                val reference = JsonPrimitive(index.tileIds.getValue(tileId))
                if (components.isEmpty()) {
                    reference
                } else {
                    JsonObject(
                        content = mapOf(
                            ReplayFormatKeys.TILE_REFERENCE to reference,
                            ReplayFormatKeys.TILE_COMPONENTS to components,
                        ),
                    )
                }
            } else if (tileId != null && ReplaySourceKeys.SOURCE_DIRECTION in element && ReplaySourceKeys.MELD_TILES in element) {
                require(UUID_PATTERN.matches(tileId)) { "Invalid meld identity in replay" }
                val meldIndex = index.meldIds.getOrPut(tileId) { index.meldIds.size }
                JsonObject(
                    content = element.mapValues { (key, value) ->
                        when (key) {
                            ReplaySourceKeys.ID -> JsonPrimitive(meldIndex)
                            ReplaySourceKeys.COMPONENTS -> value
                            else -> translate(value, index)
                        }
                    },
                )
            } else {
                JsonObject(
                    content = element.map { (key, value) ->
                        val typeKey = (element[ReplaySourceKeys.TYPE_KEY] as? JsonPrimitive)?.content
                        val opaque = key == ReplaySourceKeys.COMPONENTS || (key == ReplayFormatKeys.PAYLOAD && typeKey != null && typeKey !in index.compactPayloadTypeKeys)
                        (if (opaque) key else translateKey(key, index)) to (if (opaque) value else translate(value, index))
                    }.toMap(),
                )
            }
        }
        is JsonArray -> JsonArray(element.map { translate(it, index) })
        is JsonPrimitive -> if (!element.isString || !UUID_PATTERN.matches(element.content)) {
            element
        } else {
            when {
                element.content in index.tileIds -> JsonPrimitive(index.tileIds.getValue(element.content))
                element.content in index.playerIds -> JsonPrimitive(index.playerIds.getValue(element.content))
                else -> error("Undeclared UUID in replay payload: ${element.content}")
            }
        }
    }

    /**
     * 翻譯物件鍵中的牌與玩家 UUID。
     *
     * @param key 待轉換的 JSON 欄位名稱。
     * @param index 本局牌與玩家的索引。
     * @return 對應的索引字串，或原本不是 UUID 的欄位名稱。
     */
    private fun translateKey(key: String, index: RoundIndex): String = when {
        !UUID_PATTERN.matches(key) -> key
        key in index.tileIds -> index.tileIds.getValue(key).toString()
        key in index.playerIds -> index.playerIds.getValue(key).toString()
        else -> error("Undeclared UUID key in replay payload: $key")
    }

    /**
     * 單局牌身分、牌種與座位的編碼索引。
     *
     * @property tileIds 實體牌 UUID 到局內索引的對照。
     * @property tileTypes 依局內索引排列的牌種代碼。
     * @property encodedTiles 實體牌 UUID 對應的牌種資料，用於驗證牌種不變。
     * @property playerIds 玩家 UUID 到初始座位索引的對照。
     * @property typeDictionary 跨局共用的牌種資料字典。
     * @property compactPayloadTypeKeys 登記為可壓縮的資料 type key。其他帶 type key 的資料保留原始內容。
     * @property meldIds 本局副露穩定身分的獨立索引，不與牌張索引混用。
     * @property wallLayout 本局逐筆交易保存的實體牌牆格位。
     */
    private data class RoundIndex(
        val tileIds: MutableMap<String, Int>,
        val tileTypes: MutableList<Int>,
        val encodedTiles: MutableMap<String, JsonElement>,
        val playerIds: Map<String, Int>,
        val typeDictionary: MutableMap<String, JsonElement>,
        val compactPayloadTypeKeys: Set<String>,
        val meldIds: MutableMap<String, Int> = linkedMapOf(),
        val wallLayout: ReplayWallLayoutFormat.RoundLayout = ReplayWallLayoutFormat.RoundLayout(),
    ) {
        /** 建立查詢快取時的牌種數量。牌種字典只會增加，數量不同就重建快取。 */
        private var cachedTypeCount = -1

        /** 牌種資料會出現的欄位組合。 */
        private var typeKeySets: Set<Set<String>> = emptySet()

        /** 牌種資料文字到牌種代碼的對照。 */
        private var typeCodes: Map<String, Int> = emptyMap()

        /**
         * 取得與 [element] 內容相同的牌種代碼。
         *
         * 只有欄位組合與某個牌種相同的物件才需要轉成文字比對，其餘物件直接判定不是牌種。
         *
         * @param element 待比對的 JSON 物件。
         * @return 牌種代碼。不是牌種時為 -1。
         */
        fun typeCodeOf(element: JsonObject): Int {
            if (cachedTypeCount != typeDictionary.size) {
                typeKeySets = typeDictionary.values.mapTo(mutableSetOf()) { (it as JsonObject).keys }
                typeCodes = typeDictionary.keys.withIndex().associate { it.value to it.index }
                cachedTypeCount = typeDictionary.size
            }
            if (element.keys !in typeKeySets) return -1
            return typeCodes[element.toString()] ?: -1
        }
    }

    /**
     * 編碼期間累積的單局內容與交易。
     *
     * @property number 這一局在整場對局中的順序號，從 1 開始。連莊或續局也會遞增，與封存時的局列表一致。賽程局位保存在開局投影中。
     * @property tileTypes 開局時依局內牌索引排列的牌種代碼。
     * @property initial 開局時可查閱的遊戲內容投影。
     * @property transactions 已編碼的有序交易。
     * @property replayed 最近一筆交易後的遊戲內容投影。
     */
    private data class MutableRound(
        val number: Int,
        val tileTypes: List<Int>,
        val initial: JsonElement,
        val transactions: MutableList<JsonElement>,
        var replayed: JsonElement = initial,
    ) {
        /** 將累積內容轉為單局 JSON 文件。 */
        fun toJson(): JsonObject = JsonObject(mapOf(ReplayFormatKeys.ROUND_NUMBER to JsonPrimitive(number), ReplayFormatKeys.TILES to JsonArray(tileTypes.map(::JsonPrimitive)), ReplayFormatKeys.INITIAL to initial, ReplayFormatKeys.TRANSACTIONS to JsonArray(transactions)))
    }

    /** 產生可逆的物件及列表差異，供路徑字典編碼。 */
    private object JsonDelta {
        /**
         * 比較兩份 JSON 值並回傳可套用的結構差異。
         *
         * @param before 交易前的 JSON 投影。
         * @param after 交易後的 JSON 投影。
         * @return 可逆的結構差異。內容相同時為 null。
         */
        fun diff(before: JsonElement, after: JsonElement): JsonElement? {
            if (before == after) return null
            if (before is JsonObject && after is JsonObject) {
                val fields = linkedMapOf<String, JsonElement>()
                (before.keys + after.keys).distinct().forEach { key ->
                    when {
                        key !in after -> fields[key] = JsonObject(mapOf(ReplayPatchKeys.DELETE to JsonPrimitive(true)))
                        key !in before -> fields[key] = JsonObject(mapOf(ReplayPatchKeys.VALUE to after.getValue(key)))
                        else -> diff(before.getValue(key), after.getValue(key))?.let { fields[key] = it }
                    }
                }
                return if (fields.isEmpty()) null else JsonObject(mapOf(ReplayPatchKeys.OBJECT to JsonObject(fields)))
            }
            if (before is JsonArray && after is JsonArray) {
                val prefix = before.zip(after).takeWhile { (old, new) -> old == new }.size
                val commonLimit = minOf(before.size, after.size) - prefix
                val suffix = (0 until commonLimit).takeWhile { offset ->
                    before[before.lastIndex - offset] == after[after.lastIndex - offset]
                }.count()
                val splice = JsonObject(
                    content = mapOf(
                        pair = ReplayPatchKeys.SPLICE to JsonArray(
                            content = listOf(
                                JsonPrimitive(prefix),
                                JsonPrimitive(before.size - prefix - suffix),
                                JsonArray(after.subList(prefix, after.size - suffix)),
                                JsonPrimitive(suffix),
                            ),
                        ),
                    ),
                )
                if (before.size == after.size) {
                    val changes = JsonObject(
                        content = before.indices.mapNotNull { index ->
                            diff(before[index], after[index])?.let { index.toString() to it }
                        }.toMap(),
                    )
                    val indexed = JsonObject(mapOf(ReplayPatchKeys.LIST to changes))
                    if (indexed.toString().length < splice.toString().length) return indexed
                }
                return splice
            }
            return JsonObject(mapOf(ReplayPatchKeys.VALUE to after))
        }
    }

    /**
     * 桌況投影不保存的桌級欄位：桌子身分、規則設定與只供即時呈現使用的本場局序。
     *
     * 實體牌牆格位與打牌順序會保存，回放才能照對局中的位置擺出牌牆與散放的牌河。
     */
    private val PROJECTION_EXCLUDED_TABLE_KEYS = setOf(
        ReplaySourceKeys.ID,
        ReplaySourceKeys.CONFIG,
        ReplaySourceKeys.ROUND_SERIAL,
    )

    /** 玩家投影不保存的欄位：玩家身分、AI 策略、動作歷史、規則格式的牌河與規則狀態。 */
    private val PROJECTION_EXCLUDED_PLAYER_KEYS = setOf(
        ReplaySourceKeys.ID,
        ReplaySourceKeys.AI_STRATEGY_KEY,
        ReplaySourceKeys.ACTION_HISTORY,
        ReplaySourceKeys.DISCARD_PILE,
    )

    /** 完整牌張保存格式的欄位集合。不把其他帶 id 的物件誤當牌張。 */
    private val PHYSICAL_TILE_KEYS = setOf(ReplaySourceKeys.ID, ReplaySourceKeys.TILE, ReplaySourceKeys.COMPONENTS)

    /** 唯一可接受的交易欄位。 */
    internal val TRANSACTION_KEYS = setOf(
        ReplayFormatKeys.TIME_DELTA,
        ReplayFormatKeys.ROUND_OPENING,
        ReplayFormatKeys.NEW_TILES,
        ReplayFormatKeys.FACTS,
        ReplayFormatKeys.ACTORS,
        ReplayFormatKeys.PATCH,
        ReplayFormatKeys.STEP_FRAMES,
    )

    /** 中間段落唯一可接受的欄位。 */
    private val STEP_FRAME_KEYS = setOf(ReplayFormatKeys.PATCH, ReplayFormatKeys.FRAME_PRESENTATIONS, ReplayFormatKeys.FRAME_SORTED_SEATS)

    /** 常用 UUID 文字格式。 */
    private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
}
