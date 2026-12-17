package com.doublemoon1119.mahjongcraft.format.protocol.command
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.NetworkDtoConverter
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDomain
import com.doublemoon1119.mahjongcraft.format.protocol.model.toDto
import kotlin.uuid.Uuid

/**
 * 將領域資料轉換為網路 DTO。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun GameCommand.toDto(registries: NetworkDtoConverter): GameCommandDto = when (this) {
    is GameCommand.SubmitRuleDecision -> GameCommandDto.SubmitRuleDecision(windowId.toString(), submission.toDto())
    is GameCommand.Extension -> GameCommandDto.Extension(value.toDto(registries))
    GameCommand.Draw -> GameCommandDto.Draw
    is GameCommand.Discard -> GameCommandDto.Discard(tileId.toString())
    GameCommand.Tsumo -> GameCommandDto.Tsumo
    is GameCommand.Kan -> GameCommandDto.Kan(type.toDto(), tileId.toString())
    is GameCommand.RespondToDiscard -> GameCommandDto.RespondToDiscard(
        action = action.toDto(registries),
        reactionId = reactionId.toString(),
        selectedTileIds = selectedTileIds.map(Uuid::toString),
    )
    is GameCommand.RespondToRobbing -> GameCommandDto.RespondToRobbing(action.toDto(registries), reactionId.toString())
    is GameCommand.DeclareExhaustiveDraw -> GameCommandDto.DeclareExhaustiveDraw(reason.toDto(registries))
}

/**
 * 將網路 DTO 還原為領域資料。
 *
 * @param registries 網路 DTO 的動態註冊表集合。
 * @return 轉換後的資料。
 */
fun GameCommandDto.toDomain(registries: NetworkDtoConverter): GameCommand = when (this) {
    is GameCommandDto.SubmitRuleDecision -> GameCommand.SubmitRuleDecision(parseCanonicalUuid(windowId), submission.toDomain())
    is GameCommandDto.Extension -> GameCommand.Extension(value.toDomain(registries))
    GameCommandDto.Draw -> GameCommand.Draw
    is GameCommandDto.Discard -> GameCommand.Discard(parseCanonicalUuid(tileId))
    GameCommandDto.Tsumo -> GameCommand.Tsumo
    is GameCommandDto.Kan -> GameCommand.Kan(kanType.toDomain(), parseCanonicalUuid(tileId))
    is GameCommandDto.RespondToDiscard -> GameCommand.RespondToDiscard(
        action = action.toDomain(registries),
        reactionId = parseCanonicalUuid(reactionId),
        selectedTileIds = selectedTileIds.map(::parseCanonicalUuid),
    )
    is GameCommandDto.RespondToRobbing -> GameCommand.RespondToRobbing(action.toDomain(registries), parseCanonicalUuid(reactionId))
    is GameCommandDto.DeclareExhaustiveDraw -> GameCommand.DeclareExhaustiveDraw(reason.toDomain(registries))
}
