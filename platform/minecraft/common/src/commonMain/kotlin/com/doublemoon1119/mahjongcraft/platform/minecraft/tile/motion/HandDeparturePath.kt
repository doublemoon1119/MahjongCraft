package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

/**
 * 手牌移到鏡頭前面時，自己鳴出的牌怎麼離開手牌。
 *
 * 先沿著牌面原地升到手牌上方，再往副露移動，過了手牌之後才落下，途中不碰到留在手上的牌。
 */
object HandDeparturePath {
    /** 升到最高時離手牌多少個牌高，牌的下緣高過手牌的上緣。 */
    const val LIFT_RATIO: Double = 1.15

    /** 從離開手牌到落在副露的 tick 數。 */
    const val DURATION_TICKS: Double = 8.0

    /** 升到最高的 tick 數。 */
    private const val LIFT_TICKS: Double = 1.5

    /** 開始往副露移動的時間。 */
    private const val TRAVEL_START_TICK: Double = 1.0

    /** 到達副露上方的時間。 */
    private const val TRAVEL_END_TICK: Double = 7.0

    /** 開始落下的時間。 */
    private const val DROP_START_TICK: Double = 5.0

    /**
     * 離開手牌一段時間後，沿著牌面升高多少。
     *
     * @param ticks 離開手牌多久。
     * @return 0 為沒有升高，1 為升到最高。
     */
    fun lift(ticks: Double): Double = eased(ticks / LIFT_TICKS) * (1 - eased((ticks - DROP_START_TICK) / (DURATION_TICKS - DROP_START_TICK)))

    /**
     * 離開手牌一段時間後，跟上共用的移動路徑多少。
     *
     * @param ticks 離開手牌多久。
     * @return 0 為留在原本的位置，1 為完全在共用的路徑上。
     */
    fun travel(ticks: Double): Double = eased((ticks - TRAVEL_START_TICK) / (TRAVEL_END_TICK - TRAVEL_START_TICK))

    /** 頭尾放慢的進度。 */
    private fun eased(progress: Double): Double = progress.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
}
