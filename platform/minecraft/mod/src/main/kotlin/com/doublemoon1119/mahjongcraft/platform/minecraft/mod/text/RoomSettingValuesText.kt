package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomSettingDetails
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * 列出一個房間設定在指令中可以輸入的值。
 *
 * - 開關列出 `on` 與 `off`。
 * - 整數列出範圍，有倍數限制時一併寫出。
 * - 選項列出指令文字，括號內是選項名稱。
 * - 可以沒有值，或可以一個選項都不選時，最後列出 `none`。
 * - 多選最後寫出可以選的數量。
 *
 * @param setting 設定。
 * @return 以逗號分隔的本地化文字。
 */
fun roomSettingValuesText(setting: RoomSettingDetails): MutableComponent {
    val values = when (val editor = setting.editor) {
        GameConfigEditorSpec.BooleanToggle -> listOf(Component.literal(RoomSettingDetails.ON_TOKEN), Component.literal(RoomSettingDetails.OFF_TOKEN))
        is GameConfigEditorSpec.IntegerInput -> listOf(
            element = if (editor.multipleOf == 1) {
                Component.literal("${editor.minimum}–${editor.maximum}")
            } else {
                Component.translatable(
                    MinecraftMessageKeys.ROOM_CONFIG_RANGE_MULTIPLE,
                    editor.minimum.toString(),
                    editor.maximum.toString(),
                    editor.multipleOf.toString(),
                )
            },
        )
        is GameConfigEditorSpec.ChoiceEditor -> setting.optionIdsByToken.map { (token, optionId) ->
            val name = editor.translationKeyFor(optionId)?.let(Component::translatable)
            Component.literal(token).also { text -> name?.let { text.append(" (").append(it).append(")") } }
        }
    }
    val none = Component.literal(RoomSettingDetails.NONE_TOKEN).takeIf { setting.acceptsNone }
    val text = (values + listOfNotNull(none)).foldIndexed(Component.empty()) { index, text, value ->
        if (index > 0) text.append(", ")
        text.append(value)
    }
    val limits = setting.editor as? GameConfigEditorSpec.MultiChoice ?: return text
    return text.append(" (").append(Component.translatable(MinecraftRoomScreenKeys.SELECTION_OUT_OF_RANGE, limits.minimumCount, limits.maximumCount)).append(")")
}
