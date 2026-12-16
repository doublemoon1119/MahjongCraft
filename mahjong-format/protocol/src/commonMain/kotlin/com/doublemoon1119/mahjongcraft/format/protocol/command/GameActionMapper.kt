package com.doublemoon1119.mahjongcraft.format.protocol.command
import com.doublemoon1119.mahjongcraft.flow.api.extension.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.opening.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRoll

/**
 * 將領域資料轉換為網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun GameAction.toDto(registries: NetworkDtoConverter): GameActionDto = when (this) {
    GameAction.GameStarted -> GameActionDto.GameStarted
    GameAction.RoundStarted -> GameActionDto.RoundStarted
    GameAction.MatchEnded -> GameActionDto.MatchEnded
    is GameAction.DiceRolled -> GameActionDto.DiceRolled(roll.rollIndex, roll.playerId.toString(), roll.dice.values)
    GameAction.Draw -> GameActionDto.Draw
    is GameAction.Discard -> GameActionDto.Discard(tileId.toString())
    is GameAction.Chi -> GameActionDto.Chi(tileId.toString(), withTiles.map { it.toString() })
    is GameAction.Pon -> GameActionDto.Pon(tileId.toString(), withTiles.map { it.toString() })
    is GameAction.Kan -> GameActionDto.Kan(type.toDto(), tileId.toString(), withTiles.map { it.toString() })
    is GameAction.Ron -> GameActionDto.Ron(tileId.toString())
    GameAction.Tsumo -> GameActionDto.Tsumo
    is GameAction.Extension -> GameActionDto.Extension(value.toDto(registries))
    GameAction.Pass -> GameActionDto.Pass
    is GameAction.ExhaustiveDraw -> GameActionDto.ExhaustiveDraw(reason.toDto(registries))
}

/**
 * 將網路 DTO 還原為領域資料。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun GameActionDto.toDomain(registries: NetworkDtoConverter): GameAction = when (this) {
    GameActionDto.GameStarted -> GameAction.GameStarted
    GameActionDto.RoundStarted -> GameAction.RoundStarted
    GameActionDto.MatchEnded -> GameAction.MatchEnded
    is GameActionDto.DiceRolled -> GameAction.DiceRolled(
        roll = OpeningDiceRoll(rollIndex, parseCanonicalUuid(playerId), DiceRollResult.of(dice)),
    )
    GameActionDto.Draw -> GameAction.Draw
    is GameActionDto.Discard -> GameAction.Discard(parseCanonicalUuid(tileId))
    is GameActionDto.Chi -> GameAction.Chi(parseCanonicalUuid(tileId), withTiles.map { parseCanonicalUuid(it) })
    is GameActionDto.Pon -> GameAction.Pon(parseCanonicalUuid(tileId), withTiles.map { parseCanonicalUuid(it) })
    is GameActionDto.Kan -> GameAction.Kan(kanType.toDomain(), parseCanonicalUuid(tileId), withTiles.map { parseCanonicalUuid(it) })
    is GameActionDto.Ron -> GameAction.Ron(parseCanonicalUuid(tileId))
    GameActionDto.Tsumo -> GameAction.Tsumo
    is GameActionDto.Extension -> GameAction.Extension(value.toDomain(registries))
    GameActionDto.Pass -> GameAction.Pass
    is GameActionDto.ExhaustiveDraw -> GameAction.ExhaustiveDraw(reason.toDomain(registries))
}

/**
 * 將領域資料轉換為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun GameAction.KanType.toDto(): KanTypeDto = when (this) {
    GameAction.KanType.OPEN_KAN -> KanTypeDto.OPEN_KAN
    GameAction.KanType.CLOSED_KAN -> KanTypeDto.CLOSED_KAN
    GameAction.KanType.ADDED_KAN -> KanTypeDto.ADDED_KAN
}

/**
 * 將網路 DTO 還原為領域資料。
 *
 * @return 轉換後的資料。
 */
fun KanTypeDto.toDomain(): GameAction.KanType = when (this) {
    KanTypeDto.OPEN_KAN -> GameAction.KanType.OPEN_KAN
    KanTypeDto.CLOSED_KAN -> GameAction.KanType.CLOSED_KAN
    KanTypeDto.ADDED_KAN -> GameAction.KanType.ADDED_KAN
}
