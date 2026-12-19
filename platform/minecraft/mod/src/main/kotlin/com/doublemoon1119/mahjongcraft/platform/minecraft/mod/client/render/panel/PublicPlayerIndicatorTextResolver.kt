package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel

import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicator
import com.doublemoon1119.mahjongcraft.logic.module.PublicPlayerIndicatorValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PublicPlayerIndicatorDisplayRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.Component

/** 將規則公開 indicator 統一解析成世界面板與 GUI 共用的本地化文字及顏色。 */
class PublicPlayerIndicatorTextResolver(
    private val displays: PublicPlayerIndicatorDisplayRegistry,
) {
    private val logger = mahjongCraftLogger(PublicPlayerIndicatorTextResolver::class)

    private val warnedIndicatorIds = mutableSetOf<String>()

    /**
     * 將規則公開指示器解析為文字與不透明 ARGB 顏色。未知顯示設定使用 ID 字面值與預設色。
     *
     * @param indicator 要顯示的公開指示器。
     * @return 本地化或 fallback 文字及對應顏色。
     */
    fun resolve(indicator: PublicPlayerIndicator): Pair<Component, Int> {
        val valueId = (indicator.indicatorValue as? PublicPlayerIndicatorValue.Option)?.optionId
        val displayId = valueId ?: indicator.id
        val display = displays.find(displayId)
        if (display == null && warnedIndicatorIds.add(displayId)) {
            logger.warn("Unknown public player indicator display: {}", displayId)
        }
        // 帶數值的標記把數值交給翻譯文字排版；找不到顯示設定時以識別碼加數值呈現。
        val value = (indicator.indicatorValue as? PublicPlayerIndicatorValue.Count)?.value
        val text = when {
            display == null -> Component.literal(value?.let { "$displayId ×$it" } ?: displayId)
            value != null -> Component.translatable(display.translationKey, value)
            else -> Component.translatable(display.translationKey)
        }
        return text to (0xFF000000.toInt() or (display?.colorRgb ?: DEFAULT_COLOR))
    }

    /**
     * 將幾個識別碼依序解析，各自接上一段文字後以分隔字串接起來，例如一位玩家的幾個收付原因與各自的分數。
     *
     * @param entries 依顯示順序排列的識別碼與接在它後面的文字，以空格隔開。
     * @return 串接的文字與第一個識別碼的不透明 ARGB 顏色。沒有識別碼時為 null。
     */
    fun resolveJoined(entries: List<Pair<String, String>>): Pair<Component, Int>? {
        if (entries.isEmpty()) return null
        val resolved = entries.map { (id, suffix) -> resolve(PublicPlayerIndicator(id)) to suffix }
        val text = Component.empty()
        resolved.forEachIndexed { index, (indicator, suffix) ->
            if (index > 0) text.append(Component.translatable(MinecraftMessageKeys.LIST_SEPARATOR))
            text.append(indicator.first).append(" ").append(suffix)
        }
        return text to resolved.first().first.second
    }

    private companion object {
        const val DEFAULT_COLOR = 0xFFE08A
    }
}
