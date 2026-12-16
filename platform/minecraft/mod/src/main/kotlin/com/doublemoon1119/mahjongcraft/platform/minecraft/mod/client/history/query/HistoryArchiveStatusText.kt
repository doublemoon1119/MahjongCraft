package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query

import com.doublemoon1119.mahjongcraft.platform.minecraft.history.MinecraftHistoryScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.translationKey
import net.minecraft.network.chat.Component

/**
 * 將單場保存狀態轉為畫面提示。已保存狀態不額外佔用列表空間。
 *
 * @receiver 目前保存狀態。
 * @return 應顯示的提示文字。無需提示時為 null。
 */
internal fun HistoryArchiveStatusView.text(): Component? = when (this) {
    HistoryArchiveStatusView.Idle -> null
    is HistoryArchiveStatusView.Resolved -> status.translationKey?.let(Component::translatable)
    is HistoryArchiveStatusView.Pending -> Component.translatable(MinecraftHistoryScreenKeys.ARCHIVE_STATUS_PENDING)
    is HistoryArchiveStatusView.Failed -> Component.translatable(MinecraftHistoryScreenKeys.ARCHIVE_UNAVAILABLE)
}
