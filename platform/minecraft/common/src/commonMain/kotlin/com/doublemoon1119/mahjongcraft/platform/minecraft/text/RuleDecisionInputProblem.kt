package com.doublemoon1119.mahjongcraft.platform.minecraft.text

/** 指令回答規則選擇時，輸入不符合目前選擇的原因。 */
sealed interface RuleDecisionInputProblem {
    /** 這次只需要確認，輸入了別的內容。 */
    data object ConfirmationOnly : RuleDecisionInputProblem

    /** 只能選一個選項，輸入的數量不是一個。 */
    data object SingleOptionOnly : RuleDecisionInputProblem

    /**
     * 沒有這個選項。
     *
     * @property token 輸入的文字。
     */
    data class UnknownOption(val token: String) : RuleDecisionInputProblem

    /**
     * 不是目前可以選的手牌。
     *
     * @property token 輸入的文字。
     */
    data class TileNotSelectable(val token: String) : RuleDecisionInputProblem

    /**
     * 同一張牌輸入了兩次。
     *
     * @property token 重複的文字。
     */
    data class RepeatedTile(val token: String) : RuleDecisionInputProblem

    /**
     * 張數不符合要求。
     *
     * @property minCount 最少要選的張數。
     * @property maxCount 最多能選的張數。
     * @property selectedCount 輸入的張數。
     */
    data class WrongTileCount(
        val minCount: Int,
        val maxCount: Int,
        val selectedCount: Int,
    ) : RuleDecisionInputProblem

    /** 選的牌不屬於同一組。 */
    data object MixedGroups : RuleDecisionInputProblem
}
