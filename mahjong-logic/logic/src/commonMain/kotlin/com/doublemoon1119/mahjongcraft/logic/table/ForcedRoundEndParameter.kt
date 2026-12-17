package com.doublemoon1119.mahjongcraft.logic.table

/**
 * 規則為強制結束本局宣告的一個參數。
 *
 * @property key 參數名稱：小寫英文字母開頭，只含小寫英文字母、數字與底線。同一份宣告中不能重複。
 * @property values 可以接受的值。
 */
data class ForcedRoundEndParameter(val key: String, val values: ForcedRoundEndParameterValues) {
    init {
        require(isValidName(key)) { "Invalid forced round end parameter key: $key" }
    }

    /**
     * 判斷 [value] 是否是這個參數可以接受的值。
     *
     * @param value 寫出的值。
     * @return 型別相符而且在可接受的值之內時為 true。
     */
    fun accepts(value: ForcedRoundEndValue): Boolean = when (values) {
        is ForcedRoundEndParameterValues.Choices -> value is ForcedRoundEndValue.Choice && value.token in values.tokens
        is ForcedRoundEndParameterValues.WholeNumber -> value is ForcedRoundEndValue.WholeNumber && value.value in values.range
    }

    /** 參數名稱與可選名稱的格式。 */
    companion object {
        private val NAME = Regex("[a-z][a-z0-9_]*")

        /**
         * 判斷 [name] 是否可以當參數名稱或可選名稱。
         *
         * @param name 名稱。
         * @return 小寫英文字母開頭，只含小寫英文字母、數字與底線時為 true。
         */
        fun isValidName(name: String): Boolean = NAME.matches(name)
    }
}
