package com.doublemoon1119.mahjongcraft.flow.network.dto.message
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerAutomaticControlSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid

/**
 * 將領域資料轉換為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun PlayerAutomaticControlSnapshot.toDto(): AutomaticControlSnapshotDto = AutomaticControlSnapshotDto(
    gameId = gameId.toString(),
    matchId = matchId.toString(),
    ruleModuleId = ruleModuleId,
    revision = revision,
    supportedControlIds = supportedControlIds,
    enabledControlIds = enabledControlIds,
)

/**
 * 將網路快照還原成個人權威狀態。
 *
 * @return 轉換後的資料。
 */
fun AutomaticControlSnapshotDto.toDomain(): PlayerAutomaticControlSnapshot = PlayerAutomaticControlSnapshot(
    gameId = parseCanonicalUuid(gameId),
    matchId = parseCanonicalUuid(matchId),
    ruleModuleId = ruleModuleId,
    revision = revision,
    supportedControlIds = supportedControlIds,
    enabledControlIds = enabledControlIds,
)
