package com.doublemoon1119.mahjongcraft.extension.testing.v0

/** [ExtensionTestTable] 房間裡的一個座位。 */
sealed interface ExtensionTestSeat {
    /** 由測試替他送出命令的真人玩家。 */
    data object Human : ExtensionTestSeat

    /**
     * 由伺服器 AI 決策的玩家。
     *
     * @property strategyKey 使用的 AI 策略；null 時使用預設策略。
     */
    data class Ai(val strategyKey: String? = null) : ExtensionTestSeat
}
