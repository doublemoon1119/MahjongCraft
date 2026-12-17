package com.doublemoon1119.mahjongcraft.logic.table

/** 強制結束本局的一個參數可以接受的值。 */
sealed interface ForcedRoundEndParameterValues {
    /**
     * 從固定的名稱中選一個。
     *
     * @param tokens 可選的名稱，依列出的順序排列。至少一個、不重複，每個都是小寫英文字母開頭，只含小寫英文字母、數字與底線。
     *   建立時複製一份，之後修改傳入的清單不影響這組選項。
     */
    class Choices(tokens: List<String>) : ForcedRoundEndParameterValues {
        /** 可選的名稱，依列出的順序排列。 */
        val tokens: List<String> = tokens.toList()

        init {
            require(this.tokens.isNotEmpty()) { "Forced round end choices must not be empty" }
            require(this.tokens.toSet().size == this.tokens.size) { "Forced round end choices must be distinct: ${this.tokens}" }
            this.tokens.forEach { token -> require(ForcedRoundEndParameter.isValidName(token)) { "Invalid forced round end choice: $token" } }
        }

        override fun equals(other: Any?): Boolean = other is Choices && other.tokens == tokens

        override fun hashCode(): Int = tokens.hashCode()

        override fun toString(): String = "Choices(tokens=$tokens)"
    }

    /**
     * 範圍內的整數。
     *
     * @property range 接受的範圍，不能是空範圍。
     */
    data class WholeNumber(val range: IntRange) : ForcedRoundEndParameterValues {
        init {
            require(!range.isEmpty()) { "Forced round end number range must not be empty: $range" }
        }
    }
}
