package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigEditorSpec
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.room.v0.GameConfigPresentationValue

/**
 * 指令說明一個房間設定所需的內容。
 *
 * @property nameTranslationKey 設定名稱的翻譯鍵。
 * @property descriptionTranslationKey 設定說明的翻譯鍵。
 * @property value 目前的值。
 * @property editor 設定接受的值。
 * @property optionIdsByToken 選項的指令文字對應的完整 ID，依顯示順序排列。不是選項類的設定時為空。
 * @property unavailableReasonTranslationKey 目前不能修改的原因翻譯鍵。可以修改時為 null。
 */
data class RoomSettingDetails(
    val nameTranslationKey: String,
    val descriptionTranslationKey: String,
    val value: GameConfigPresentationValue,
    val editor: GameConfigEditorSpec,
    val optionIdsByToken: Map<String, String>,
    val unavailableReasonTranslationKey: String?,
) {
    /** 是否可以輸入 [NONE_TOKEN]：可以沒有值，或可以一個選項都不選。 */
    val acceptsNone: Boolean
        get() = when (editor) {
            is GameConfigEditorSpec.IntegerInput -> editor.nullable
            is GameConfigEditorSpec.MultiChoice -> editor.minimumCount == 0 && optionId(NONE_TOKEN) == null
            is GameConfigEditorSpec.SingleChoice, GameConfigEditorSpec.BooleanToggle -> false
        }

    /**
     * 把指令輸入的文字轉成設定值。
     *
     * @param tokens 輸入的文字，依輸入順序排列。
     * @return 設定值。文字無法轉換，或值不在設定的限制內時為 null。
     */
    fun parse(tokens: List<String>): GameConfigPresentationValue? = when (editor) {
        GameConfigEditorSpec.BooleanToggle -> when (tokens.singleOrNull()) {
            ON_TOKEN -> GameConfigPresentationValue.BooleanValue(true)
            OFF_TOKEN -> GameConfigPresentationValue.BooleanValue(false)
            else -> null
        }
        is GameConfigEditorSpec.IntegerInput -> when (val token = tokens.singleOrNull()) {
            null -> null
            NONE_TOKEN -> GameConfigPresentationValue.IntegerValue(null)
            else -> token.toIntOrNull()?.let(GameConfigPresentationValue::IntegerValue)
        }
        is GameConfigEditorSpec.SingleChoice -> tokens.singleOrNull()?.let(::optionId)?.let(GameConfigPresentationValue::ChoiceValue)
        is GameConfigEditorSpec.MultiChoice -> {
            val ids = if (tokens == listOf(NONE_TOKEN) && optionId(NONE_TOKEN) == null) emptyList() else tokens.map(::optionId)
            ids.filterNotNull().takeIf { it.size == ids.size }?.let { GameConfigPresentationValue.MultiChoiceValue(it.toSet()) }
        }
    }?.takeIf(editor::accepts)

    /**
     * 找出文字指定的選項。
     *
     * @param token 選項的簡短文字或完整 ID。
     * @return 選項的完整 ID。沒有這個選項時為 null。
     */
    fun optionId(token: String): String? = optionIdsByToken[token] ?: token.takeIf { it in optionIdsByToken.values }

    /** 不屬於任何規則的指令文字。 */
    companion object {
        /** 開啟。 */
        const val ON_TOKEN: String = "on"

        /** 關閉。 */
        const val OFF_TOKEN: String = "off"

        /** 沒有值，或一個選項都不選。 */
        const val NONE_TOKEN: String = "none"
    }
}
