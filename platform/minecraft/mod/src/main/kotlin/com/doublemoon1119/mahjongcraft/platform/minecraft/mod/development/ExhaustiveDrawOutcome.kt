package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.RoundResultKey

/** 一次 [ExhaustiveDrawPublication] 的結果。每次演出只有一個結果。 */
sealed interface ExhaustiveDrawOutcome {
    /**
     * 排定時同步丟出例外，包括加入演出佇列時丟出。
     *
     * @property failure 丟出的例外。
     */
    data class Failed(val failure: Throwable) : ExhaustiveDrawOutcome

    /** 演出佇列沒有接受這份工作。 */
    data object Refused : ExhaustiveDrawOutcome

    /** 佇列接受了工作，但演出沒有走到確認局的地方，例如還沒開始就因佇列退休而結算，或開始後等待時被取消。 */
    data object NotStarted : ExhaustiveDrawOutcome

    /**
     * 演出開始後沒有執行，沒有準備也沒有揭曉。
     *
     * @property stale 確認局時場地已不是這一局。為 false 時是佇列已不允許這份工作。
     * @property currentRoundSerial [stale] 時場地目前的局，只在場地仍是同一場、同一開局時有值，其他情況為 null。
     */
    data class Skipped(val stale: Boolean, val currentRoundSerial: Int?) : ExhaustiveDrawOutcome

    /**
     * 演出確認過局並執行了。
     *
     * @property captured 排定時是否擷取到結果票據。
     * @property preparationFailure 準備流局結算時丟出的例外。準備成功或沒有執行到準備時為 null。
     * @property prepared 是否準備好流局結算。
     * @property revealed 揭曉時結果交付接受的局結算。沒有揭曉或交付沒有接受時為 null。
     * @property staged 是否生成了流局舞台。
     * @property failure 演出本體丟出的例外。沒有丟出時為 null。
     */
    data class Ran(
        val captured: Boolean,
        val preparationFailure: Throwable?,
        val prepared: Boolean,
        val revealed: RoundResultKey?,
        val staged: Boolean,
        val failure: Throwable?,
    ) : ExhaustiveDrawOutcome
}
