package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.SuitPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayment
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanKanPayments

/** 將定缺花色轉為 persistence DTO。 */
fun Tile.Suit.toSichuanVoidSuitDto(): SichuanVoidSuitPersistenceDto = SichuanVoidSuitPersistenceDto(
    suit = when (this) {
        Tile.Suit.Character -> SuitPersistenceDto.CHARACTER
        Tile.Suit.Dot -> SuitPersistenceDto.DOT
        Tile.Suit.Bamboo -> SuitPersistenceDto.BAMBOO
    },
)

/** 還原定缺花色。 */
fun SichuanVoidSuitPersistenceDto.toDomain(): Tile.Suit = when (suit) {
    SuitPersistenceDto.CHARACTER -> Tile.Suit.Character
    SuitPersistenceDto.DOT -> Tile.Suit.Dot
    SuitPersistenceDto.BAMBOO -> Tile.Suit.Bamboo
}

/** 將槓錢紀錄轉為 persistence DTO。 */
fun SichuanKanPayments.toPersistenceDto(): SichuanKanPaymentsPersistenceDto = SichuanKanPaymentsPersistenceDto(
    payments = payments.map { payment ->
        SichuanKanPaymentPersistenceDto(
            receiverId = payment.receiverId.toString(),
            kanTileId = payment.kanTileId.toString(),
            paymentsByPlayerId = payment.paymentsByPlayerId.mapKeys { it.key.toString() },
        )
    },
)

/** 還原槓錢紀錄。 */
fun SichuanKanPaymentsPersistenceDto.toDomain(): SichuanKanPayments = SichuanKanPayments(
    payments = payments.map { payment ->
        SichuanKanPayment(
            receiverId = parseCanonicalUuid(payment.receiverId),
            kanTileId = parseCanonicalUuid(payment.kanTileId),
            paymentsByPlayerId = payment.paymentsByPlayerId.mapKeys { parseCanonicalUuid(it.key) },
        )
    },
)
