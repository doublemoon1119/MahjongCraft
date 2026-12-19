package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry

/**
 * 將規則中立明細值映射為明確保存種類。
 *
 * @param componentViews 牌面特徵的保存轉換。
 * @return 數值、已裁切牌面或條目 DTO。
 */
internal fun WinSettlementDetailValue.toPersistenceDto(componentViews: ComponentViewPersistenceRegistry): HistoryWinDetailValuePersistenceDto = when (this) {
    is WinSettlementDetailValue.Quantities -> HistoryWinDetailValuePersistenceDto.Quantities(quantities.map { it.toPersistenceDto() })
    is WinSettlementDetailValue.TileFaces -> HistoryWinDetailValuePersistenceDto.TileFaces(faces.map { it.toPersistenceDto(componentViews) })
    is WinSettlementDetailValue.Entries -> HistoryWinDetailValuePersistenceDto.Entries(
        entries = entries.map { entry ->
            HistoryWinDetailValuePersistenceDto.Entries.Entry(
                id = entry.id,
                quantity = entry.quantity?.toPersistenceDto(),
                nameQuantity = entry.nameQuantity?.toPersistenceDto(),
                appliesToSomePayersOnly = entry.appliesToSomePayersOnly,
            )
        },
    )
}

/**
 * 將保存的明細值還原，不執行規則計算。
 *
 * @param componentViews 牌面特徵的保存轉換。
 * @return 原有順序的明細值。
 */
internal fun HistoryWinDetailValuePersistenceDto.toDomain(componentViews: ComponentViewPersistenceRegistry): WinSettlementDetailValue = when (this) {
    is HistoryWinDetailValuePersistenceDto.Quantities -> WinSettlementDetailValue.Quantities(quantities.map { it.toDomain() })
    is HistoryWinDetailValuePersistenceDto.TileFaces -> WinSettlementDetailValue.TileFaces(faces.map { it.toDomain(componentViews) })
    is HistoryWinDetailValuePersistenceDto.Entries -> WinSettlementDetailValue.Entries(
        entries = entries.map { entry ->
            WinSettlementDetailEntry(
                id = entry.id,
                quantity = entry.quantity?.toDomain(),
                nameQuantity = entry.nameQuantity?.toDomain(),
                appliesToSomePayersOnly = entry.appliesToSomePayersOnly,
            )
        },
    )
}

/** 將有單位數值映射為保存格式。 */
private fun WinSettlementQuantity.toPersistenceDto() = HistoryWinDetailQuantityPersistenceDto(unitId, amount)

/** 將保存的有單位數值還原。 */
private fun HistoryWinDetailQuantityPersistenceDto.toDomain() = WinSettlementQuantity(unitId, amount)
