package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResultPlayer
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.persistence.room.toPersistenceDto
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 將 [Game] 的 runtime 狀態轉換成 persistence DTO。
 *
 * @param registries 保存待完成流程所帶桌況時使用的持久化註冊表集合。
 * @return 轉換後的結果。
 */
fun Game.toRuntimeStatePersistenceDto(registries: PersistenceRegistries): GameRuntimeStatePersistenceDto = GameRuntimeStatePersistenceDto(
    remainingReserveByPlayerId = remainingReserveByPlayerId.mapKeys { (playerId, _) -> playerId.toString() },
    forcedAutoPlayPlayerIds = forcedAutoPlayPlayerIds.mapTo(mutableSetOf(), Uuid::toString),
    enabledAutomaticControlIdsByPlayerId = enabledAutomaticControlIdsByPlayerId.mapKeys { (playerId, _) ->
        playerId.toString()
    },
    automaticControlRevision = automaticControlRevision,
    isMatchOver = isMatchOver,
    pendingTransition = pendingTransition?.toPersistenceDto { state ->
        state.toPersistenceDto(
            ruleConfigRegistry = registries.ruleConfigs,
            discardPileRegistry = registries.discardPiles,
            exhaustiveDrawReasonRegistry = registries.exhaustiveDrawReasons,
            extensionGameActionRegistry = registries.extensionGameActions,
            componentRegistry = registries.components,
        )
    },
    roundCompletion = roundCompletion?.toPersistenceDto(),
    deferredWinSettlements = deferredWinSettlements.map { it.toDeferredPersistenceDto(registries.componentViews) },
    roundAccounting = roundAccounting?.toPersistenceDto(),
    concludedWinSettlement = concludedWinSettlement?.toDeferredPersistenceDto(registries.componentViews),
    matchEndReasonId = matchEndReasonId,
    matchResult = matchResult?.toPersistenceDto(),
    pendingRuleDecision = pendingRuleDecision?.toPersistenceDto(),
    ruleDecisionWin = ruleDecisionWin?.toPersistenceDto(),
    hostId = hostId.toString(),
    roomPlayerIds = roomPlayerIds.map(Uuid::toString),
    roomAdmission = roomAdmission.toPersistenceDto(),
    interruptedBaseByPlayerId = interruptedBaseByPlayerId.entries.associate { (playerId, saved) -> playerId.toString() to saved.toPersistenceDto() },
    matchId = matchId.toString(),
    aiPlayerStrategyKeys = aiPlayerStrategyKeys.mapKeys { (playerId, _) -> playerId.toString() },
    matchSeed = matchSeed.toByteArray().toHexString(),
    activePlayerIds = roundActivity.activePlayerIds.mapTo(mutableSetOf(), Uuid::toString),
    timedOutPlayerIds = roundActivity.timedOutPlayerIds.mapTo(mutableSetOf(), Uuid::toString),
    inactiveRoundStreak = inactiveRoundStreak,
    offlinePauseElapsed = offlinePauseElapsed,
    openingGeneration = openingGeneration,
    decisionRevision = decisionRevision,
)

/**
 * 將 persistence DTO 中的十六進位種子還原成對局種子。
 *
 * @return 存檔記錄的種子。
 */
fun GameRuntimeStatePersistenceDto.toMatchSeed(): MatchSeed = MatchSeed.fromByteArray(matchSeed.hexToByteArray())

/**
 * 將 persistence DTO 中的 AI 策略 key 還原成以玩家 UUID 索引的資料。
 *
 * @return 轉換後的結果。
 */
fun GameRuntimeStatePersistenceDto.toAiPlayerStrategyKeys(): Map<Uuid, String> = aiPlayerStrategyKeys.mapKeys { (playerId, _) -> parseCanonicalUuid(playerId) }

/**
 * 將 persistence DTO 中的剩餘保留思考時間還原成以玩家 UUID 索引的資料。
 *
 * @return 轉換後的結果。
 */
fun GameRuntimeStatePersistenceDto.toRemainingReserveByPlayerId(): Map<Uuid, Duration> = remainingReserveByPlayerId.mapKeys { (playerId, _) -> parseCanonicalUuid(playerId) }

/**
 * 將 persistence DTO 中的強制自動操作玩家還原成 UUID 集合。
 *
 * @return 轉換後的結果。
 */
fun GameRuntimeStatePersistenceDto.toForcedAutoPlayPlayerIds(): Set<Uuid> = forcedAutoPlayPlayerIds.mapTo(
    destination = mutableSetOf(),
    transform = ::parseCanonicalUuid,
)

/**
 * 將 persistence DTO 中的本局自動操作控制還原成以玩家 UUID 索引的資料。
 *
 * @return 轉換後的結果。
 */
fun GameRuntimeStatePersistenceDto.toEnabledAutomaticControlIdsByPlayerId(): Map<Uuid, Set<String>> = enabledAutomaticControlIdsByPlayerId.mapKeys { (playerId, _) -> parseCanonicalUuid(playerId) }

/**
 * 將 persistence DTO 中的中斷基本思考時間還原成以玩家 UUID 索引的資料。
 *
 * @return 轉換後的結果。
 */
fun GameRuntimeStatePersistenceDto.toInterruptedBaseByPlayerId(): Map<Uuid, InterruptedDecisionBase> = interruptedBaseByPlayerId.entries.associate { (playerId, saved) ->
    parseCanonicalUuid(playerId) to saved.toDomain()
}

/**
 * 將保存的基本思考時間轉換成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
private fun InterruptedDecisionBase.toPersistenceDto(): InterruptedDecisionBasePersistenceDto = InterruptedDecisionBasePersistenceDto(
    decision = PlayerDecisionIdentityPersistenceDto(
        matchId = decision.matchId.toString(),
        roundSerial = decision.roundSerial,
        openingGeneration = decision.openingGeneration,
        phase = PlayerDecisionPhasePersistenceDto.valueOf(decision.phase.name),
        occasionId = decision.occasionId?.toString(),
        ownTurnRevision = decision.ownTurnRevision,
    ),
    base = base,
)

/**
 * 將 persistence DTO 還原成保存的基本思考時間。
 *
 * @return 轉換後的結果。
 */
private fun InterruptedDecisionBasePersistenceDto.toDomain(): InterruptedDecisionBase = InterruptedDecisionBase(
    decision = PlayerDecisionIdentity(
        matchId = parseCanonicalUuid(decision.matchId),
        roundSerial = decision.roundSerial,
        openingGeneration = decision.openingGeneration,
        phase = PlayerDecisionPhase.valueOf(decision.phase.name),
        occasionId = decision.occasionId?.let(::parseCanonicalUuid),
        ownTurnRevision = decision.ownTurnRevision,
    ),
    base = base,
)

/**
 * 將 persistence DTO 中的本局玩家活動還原成領域模型。
 *
 * @return 轉換後的結果。
 */
fun GameRuntimeStatePersistenceDto.toRoundActivity(): RoundPlayerActivity = RoundPlayerActivity(
    activePlayerIds = activePlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
    timedOutPlayerIds = timedOutPlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
)

/**
 * 將終局結果轉換成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
private fun MatchResult.toPersistenceDto(): MatchResultPersistenceDto = MatchResultPersistenceDto(
    matchId = matchId.toString(),
    players = players.map { player ->
        MatchResultPlayerPersistenceDto(
            playerId = player.playerId.toString(),
            isAi = player.isAi,
            finalScore = player.finalScore,
            rank = player.rank,
        )
    },
)

/**
 * 將 persistence DTO 中的終局結果還原成領域模型。
 *
 * @return 存檔記錄的結果。尚未終局時為 null。
 */
fun GameRuntimeStatePersistenceDto.toMatchResult(): MatchResult? = matchResult?.let { saved ->
    MatchResult(
        matchId = parseCanonicalUuid(saved.matchId),
        players = saved.players.map { player ->
            MatchResultPlayer(
                playerId = parseCanonicalUuid(player.playerId),
                isAi = player.isAi,
                finalScore = player.finalScore,
                rank = player.rank,
            )
        },
    )
}
