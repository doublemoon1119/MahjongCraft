package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason

/** 將收付原因轉成存檔 DTO。 */
internal fun SettlementPaymentReason.toPersistenceDto(): SettlementPaymentReasonPersistenceDto = SettlementPaymentReasonPersistenceDto(reasonId, amount)

/** 將已保存的收付原因還原成領域值。 */
internal fun SettlementPaymentReasonPersistenceDto.toDomain(): SettlementPaymentReason = SettlementPaymentReason(reasonId, amount)
