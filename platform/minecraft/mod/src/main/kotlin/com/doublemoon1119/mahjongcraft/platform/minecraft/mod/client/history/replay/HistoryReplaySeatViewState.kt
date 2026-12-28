package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

/**
 * 牌譜回放選某一家的視角時，鏡頭與手牌這一刻的狀態。
 *
 * @property turned 是否自己轉動過鏡頭，不再正對那一家。
 * @property yawDegrees 鏡頭朝向的水平角度。
 * @property pitchDegrees 往下看的角度。
 * @property distance 鏡頭離所看的點多遠。
 * @property handProgress 手牌離開桌上多少，0 為在桌上，1 為完全在鏡頭前面。
 * @property settled 鏡頭與手牌是否都已經停下。
 */
data class HistoryReplaySeatViewState(
    val turned: Boolean,
    val yawDegrees: Double,
    val pitchDegrees: Double,
    val distance: Double,
    val handProgress: Double,
    val settled: Boolean,
)
