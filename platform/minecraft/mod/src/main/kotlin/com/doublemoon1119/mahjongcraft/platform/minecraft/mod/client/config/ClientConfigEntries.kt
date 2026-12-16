package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.ConfigPresentationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.clientBooleanText
import net.minecraft.network.chat.Component
import kotlin.math.roundToInt

/**
 * 建立 client 設定的本地化欄位，名稱和值與 Client Config Screen 共用。
 *
 * @param config 目前客戶端設定。
 * @return 按畫面順序排列的設定欄位。
 */
fun clientConfigEntries(config: MahjongClientConfigState): List<ConfigPresentationEntry> = listOf(
    ConfigPresentationEntry(
        name = Component.translatable(MinecraftClientConfigScreenKeys.AUTO_SORT_HAND),
        displayedValue = clientBooleanText(config.autoSortHandEnabled),
    ),
    ConfigPresentationEntry(
        name = Component.translatable(MinecraftClientConfigScreenKeys.TILE_LABELS),
        displayedValue = clientBooleanText(config.tileLabelsEnabled),
    ),
    ConfigPresentationEntry(
        name = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_DECISION_PANEL),
        displayedValue = Component.literal("Y ${config.hudLayout.decisionPanelY.asPercent()}%"),
    ),
    ConfigPresentationEntry(
        name = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_COMPACT_PROMPT),
        displayedValue = Component.literal("X ${config.hudLayout.compactPromptX.asPercent()}%, Y ${config.hudLayout.compactPromptY.asPercent()}%"),
    ),
    ConfigPresentationEntry(
        name = Component.translatable(MinecraftClientConfigScreenKeys.HUD_LAYOUT_DISCARD_ANALYSIS),
        displayedValue = Component.literal("Y ${config.hudLayout.discardAnalysisY.asPercent()}%"),
    ),
)

/**
 * 將 HUD 比例轉換為不受系統語系影響的整數百分比。
 *
 * @return 四捨五入後的整數百分比。
 */
private fun Double.asPercent(): Int = (this * 100).roundToInt()
