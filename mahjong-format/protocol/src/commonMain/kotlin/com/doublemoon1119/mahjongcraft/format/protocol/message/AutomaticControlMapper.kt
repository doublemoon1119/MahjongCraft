package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlResyncReply
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlResyncRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerAutomaticControlSnapshot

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
    forcedControlIds = forcedControlIds,
)

/**
 * 將網路快照還原成個人權威狀態。
 *
 * @return 轉換後的資料。
 * @throws IllegalArgumentException 識別碼不是標準 UUID。
 */
fun AutomaticControlSnapshotDto.toDomain(): PlayerAutomaticControlSnapshot = PlayerAutomaticControlSnapshot(
    gameId = parseCanonicalUuid(gameId),
    matchId = parseCanonicalUuid(matchId),
    ruleModuleId = ruleModuleId,
    revision = revision,
    supportedControlIds = supportedControlIds,
    enabledControlIds = enabledControlIds,
    forcedControlIds = forcedControlIds,
)

/**
 * 將更新請求轉換為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun AutomaticControlUpdateRequest.toDto(): AutomaticControlUpdateRequestDto = AutomaticControlUpdateRequestDto(
    requestId = requestId.toString(),
    gameId = gameId.toString(),
    matchId = matchId.toString(),
    expectedRevision = expectedRevision,
    enabledControlIds = enabledControlIds,
)

/**
 * 將收到的更新請求還原成領域資料。
 *
 * @return 轉換後的資料。
 * @throws IllegalArgumentException 識別碼不是標準 UUID。
 */
fun AutomaticControlUpdateRequestDto.toDomain(): AutomaticControlUpdateRequest = AutomaticControlUpdateRequest(
    requestId = parseCanonicalUuid(requestId),
    gameId = parseCanonicalUuid(gameId),
    matchId = parseCanonicalUuid(matchId),
    expectedRevision = expectedRevision,
    enabledControlIds = enabledControlIds,
)

/**
 * 將更新結果轉換為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun AutomaticControlUpdateResult.toDto(): AutomaticControlUpdateResultDto = AutomaticControlUpdateResultDto(
    requestId = requestId.toString(),
    gameId = gameId.toString(),
    result = when (result) {
        AutomaticControlUpdateResultKind.ACCEPTED -> AutomaticControlUpdateResultKindDto.ACCEPTED
        AutomaticControlUpdateResultKind.REJECTED -> AutomaticControlUpdateResultKindDto.REJECTED
        AutomaticControlUpdateResultKind.STALE -> AutomaticControlUpdateResultKindDto.STALE
        AutomaticControlUpdateResultKind.UNAVAILABLE -> AutomaticControlUpdateResultKindDto.UNAVAILABLE
    },
    snapshot = snapshot?.toDto(),
)

/**
 * 將收到的更新結果還原成領域資料。
 *
 * @return 轉換後的資料。
 * @throws IllegalArgumentException 識別碼不是標準 UUID。
 */
fun AutomaticControlUpdateResultDto.toDomain(): AutomaticControlUpdateResult = AutomaticControlUpdateResult(
    requestId = parseCanonicalUuid(requestId),
    gameId = parseCanonicalUuid(gameId),
    result = when (result) {
        AutomaticControlUpdateResultKindDto.ACCEPTED -> AutomaticControlUpdateResultKind.ACCEPTED
        AutomaticControlUpdateResultKindDto.REJECTED -> AutomaticControlUpdateResultKind.REJECTED
        AutomaticControlUpdateResultKindDto.STALE -> AutomaticControlUpdateResultKind.STALE
        AutomaticControlUpdateResultKindDto.UNAVAILABLE -> AutomaticControlUpdateResultKind.UNAVAILABLE
    },
    snapshot = snapshot?.toDomain(),
)

/**
 * 將重新同步請求轉換為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun AutomaticControlResyncRequest.toDto(): AutomaticControlResyncRequestDto = AutomaticControlResyncRequestDto(
    requestId = requestId.toString(),
    gameId = gameId.toString(),
    matchId = matchId.toString(),
)

/**
 * 將收到的重新同步請求還原成領域資料。
 *
 * @return 轉換後的資料。
 * @throws IllegalArgumentException 識別碼不是標準 UUID。
 */
fun AutomaticControlResyncRequestDto.toDomain(): AutomaticControlResyncRequest = AutomaticControlResyncRequest(
    requestId = parseCanonicalUuid(requestId),
    gameId = parseCanonicalUuid(gameId),
    matchId = parseCanonicalUuid(matchId),
)

/**
 * 將重新同步回覆轉換為網路 DTO。
 *
 * @return 轉換後的資料。
 */
fun AutomaticControlResyncReply.toDto(): AutomaticControlResyncReplyDto = AutomaticControlResyncReplyDto(
    requestId = requestId.toString(),
    snapshot = snapshot?.toDto(),
)

/**
 * 將收到的重新同步回覆還原成領域資料。
 *
 * @return 轉換後的資料。
 * @throws IllegalArgumentException 識別碼不是標準 UUID。
 */
fun AutomaticControlResyncReplyDto.toDomain(): AutomaticControlResyncReply = AutomaticControlResyncReply(
    requestId = parseCanonicalUuid(requestId),
    snapshot = snapshot?.toDomain(),
)

/**
 * 同 [AutomaticControlSnapshotDto.toDomain]，但識別碼不是標準 UUID 時回傳 null。
 *
 * @return 轉換後的資料。識別碼無效時為 null。
 */
fun AutomaticControlSnapshotDto.toDomainOrNull(): PlayerAutomaticControlSnapshot? = orNullOnInvalidId { toDomain() }

/**
 * 同 [AutomaticControlUpdateResultDto.toDomain]，但任何識別碼不是標準 UUID 時回傳 null。
 *
 * @return 轉換後的資料。識別碼無效時為 null。
 */
fun AutomaticControlUpdateResultDto.toDomainOrNull(): AutomaticControlUpdateResult? = orNullOnInvalidId { toDomain() }

/**
 * 同 [AutomaticControlResyncReplyDto.toDomain]，但任何識別碼不是標準 UUID 時回傳 null。
 *
 * @return 轉換後的資料。識別碼無效時為 null。
 */
fun AutomaticControlResyncReplyDto.toDomainOrNull(): AutomaticControlResyncReply? = orNullOnInvalidId { toDomain() }

/**
 * 執行一次轉換，識別碼無效（[IllegalArgumentException]）時回傳 null。
 *
 * @param T 轉換結果的型別。
 * @param convert 轉換。
 * @return 轉換結果。識別碼無效時為 null。
 */
private inline fun <T> orNullOnInvalidId(convert: () -> T): T? = try {
    convert()
} catch (_: IllegalArgumentException) {
    null
}
