package com.doublemoon1119.mahjongcraft.platform.minecraft.config.debug

/** 開發指令 `[key=value,...]` 選項錯誤的本地化翻譯鍵。 */
object DebugOptionKeys {
    /** 選項要以 `[` 開頭。 */
    const val EXPECTED_OPEN: String = "mahjongcraft.debug.options.expected_open"

    /** 這裡要寫選項名稱；參數為可用的名稱。 */
    const val EXPECTED_OPTION: String = "mahjongcraft.debug.options.expected_option"

    /** 沒有這個選項；參數為寫出的名稱與可用的名稱。 */
    const val UNKNOWN_OPTION: String = "mahjongcraft.debug.options.unknown_option"

    /** 選項重複；參數為名稱。 */
    const val DUPLICATE_OPTION: String = "mahjongcraft.debug.options.duplicate_option"

    /** 名稱之後要寫 `=`；參數為名稱。 */
    const val EXPECTED_EQUALS: String = "mahjongcraft.debug.options.expected_equals"

    /** `=` 之後沒有值；參數為名稱。 */
    const val MISSING_VALUE: String = "mahjongcraft.debug.options.missing_value"

    /** 值不被接受；參數為名稱、寫出的值與可用值。 */
    const val INVALID_VALUE: String = "mahjongcraft.debug.options.invalid_value"

    /** 一個選項之後要寫 `,` 或 `]`。 */
    const val EXPECTED_SEPARATOR: String = "mahjongcraft.debug.options.expected_separator"

    /** `]` 之後還有文字。 */
    const val TRAILING_TEXT: String = "mahjongcraft.debug.options.trailing_text"

    /** 一個選項的值不能大於另一個選項的值；參數為兩個名稱與後者的值。 */
    const val NOT_MORE_THAN: String = "mahjongcraft.debug.options.not_more_than"
}
