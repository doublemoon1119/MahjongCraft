package com.doublemoon1119.mahjongcraft.flow.server.game.repository

/**
 * [GameRepository.withExpectedGame] 的結果。
 *
 * @param T 命令的回傳型別。
 */
sealed interface ExpectedGameResult<out T> {
    /**
     * 命令已在預期的遊戲上執行完畢。
     *
     * @property value 命令的回傳值。
     */
    data class Applied<T>(val value: T) : ExpectedGameResult<T>

    /**
     * 命令沒有寫入這一局，結果不能套用：寫入前權威遊戲已不是預期的遊戲而被中止，或命令沒有寫入就返回時權威遊戲已不是預期的遊戲。
     *
     * 範圍只判定這一局；命令對其他局的寫入或已發生的回呼不會撤銷。
     */
    data object Stale : ExpectedGameResult<Nothing>
}
