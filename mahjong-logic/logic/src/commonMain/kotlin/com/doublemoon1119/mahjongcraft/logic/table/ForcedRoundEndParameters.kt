package com.doublemoon1119.mahjongcraft.logic.table

/** 內建規則共用的強制結束本局參數。 */
object ForcedRoundEndParameters {
    /** 下一局的莊家：`pass` 過莊給座位順序的下一位（預設），`repeat` 連莊。 */
    val DEALER: ForcedRoundEndParameter = ForcedRoundEndParameter(
        key = "dealer",
        values = ForcedRoundEndParameterValues.Choices(listOf(DEALER_PASS, DEALER_REPEAT)),
    )

    /** 下一局開局時的連莊次數（例如日麻的本場數）。沒寫時由規則的換局政策計算。 */
    val COMBO: ForcedRoundEndParameter = ForcedRoundEndParameter(
        key = "combo",
        values = ForcedRoundEndParameterValues.WholeNumber(0..MAX_COMBO),
    )

    /**
     * 取得 [DEALER] 寫出的莊家去留。
     *
     * @param values 寫出的參數。
     * @return 寫 `repeat` 時連莊，其他時候過莊給下一位。
     */
    fun dealerDirective(values: Map<String, ForcedRoundEndValue>): RoundTransitionDirective = when ((values[DEALER.key] as? ForcedRoundEndValue.Choice)?.token) {
        DEALER_REPEAT -> RoundTransitionDirective.RepeatDealer
        else -> RoundTransitionDirective.PassToNextSeat
    }

    /**
     * 取得 [COMBO] 寫出的連莊次數。
     *
     * @param values 寫出的參數。
     * @return 寫出的次數。沒寫時為 null。
     */
    fun comboCount(values: Map<String, ForcedRoundEndValue>): Int? = (values[COMBO.key] as? ForcedRoundEndValue.WholeNumber)?.value
}

/** [ForcedRoundEndParameters.DEALER] 的過莊名稱。 */
private const val DEALER_PASS: String = "pass"

/** [ForcedRoundEndParameters.DEALER] 的連莊名稱。 */
private const val DEALER_REPEAT: String = "repeat"

/** [ForcedRoundEndParameters.COMBO] 可以寫的最大次數。 */
private const val MAX_COMBO: Int = 99
