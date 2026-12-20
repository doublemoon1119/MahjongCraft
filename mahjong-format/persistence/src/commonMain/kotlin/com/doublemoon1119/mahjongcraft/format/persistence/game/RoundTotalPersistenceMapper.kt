package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotal
import com.doublemoon1119.mahjongcraft.logic.table.RoundTotalPlayer
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason

/**
 * 將整局合計轉成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun RoundTotal.toPersistenceDto(): RoundTotalPersistenceDto = RoundTotalPersistenceDto(
    players = players.map { player ->
        RoundTotalPlayerPersistenceDto(
            playerId = player.playerId.toString(),
            previousScore = player.previousScore,
            currentScore = player.currentScore,
            lines = player.lines.map { SettlementPaymentReasonPersistenceDto(it.reasonId, it.amount) },
        )
    },
)

/**
 * 將 persistence DTO 還原成整局合計。
 *
 * @return 轉換後的結果。
 */
fun RoundTotalPersistenceDto.toDomain(): RoundTotal = RoundTotal(
    players = players.map { player ->
        RoundTotalPlayer(
            playerId = parseCanonicalUuid(player.playerId),
            previousScore = player.previousScore,
            currentScore = player.currentScore,
            lines = player.lines.map { SettlementPaymentReason(it.reasonId, it.amount) },
        )
    },
)
