package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryWinDetailQuantityDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryWinDetailValueDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/** 將網路 DTO 的有單位數值還原為語意值。 */
internal fun HistoryWinDetailQuantityDto.toQuantity(): WinSettlementQuantity = WinSettlementQuantity(unitId, amount)

/** 將網路 DTO 的條目還原為語意值。 */
internal fun HistoryWinDetailValueDto.Entries.toDetailEntries(): List<WinSettlementDetailEntry> = entries.map {
    WinSettlementDetailEntry(
        id = it.id,
        quantity = it.quantity?.toQuantity(),
        nameQuantity = it.nameQuantity?.toQuantity(),
        appliesToSomePayersOnly = it.appliesToSomePayersOnly,
    )
}

/** 條目名稱的顯示文字。 */
internal fun PresentationValue.EntryListValue.Entry.nameText(): MutableComponent = translationArgument?.let { Component.translatable(translationKey, it) } ?: Component.translatable(translationKey)

/** 本地化文字與參數的顯示文字。 */
internal fun PresentationValue.TextValue.toComponent(): MutableComponent = Component.translatable(translationKey, *arguments.toTypedArray())
