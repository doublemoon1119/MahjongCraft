package com.doublemoon1119.mahjongcraft.logic.table

/** 強制結束本局時寫出的一個參數值。 */
sealed interface ForcedRoundEndValue {
    /**
     * 從 [ForcedRoundEndParameterValues.Choices] 選出的名稱。
     *
     * @property token 選出的名稱。
     */
    data class Choice(val token: String) : ForcedRoundEndValue

    /**
     * [ForcedRoundEndParameterValues.WholeNumber] 範圍內的整數。
     *
     * @property value 寫出的整數。
     */
    data class WholeNumber(val value: Int) : ForcedRoundEndValue
}
