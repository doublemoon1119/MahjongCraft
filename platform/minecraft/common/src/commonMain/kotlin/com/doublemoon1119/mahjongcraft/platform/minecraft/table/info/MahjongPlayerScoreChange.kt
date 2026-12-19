package com.doublemoon1119.mahjongcraft.platform.minecraft.table.info

/**
 * 玩家資訊上短暫顯示的一次分數增減，例如動作成立當下的收付。
 *
 * @property seatIndex 增減的玩家座位。
 * @property delta 點數增減，不可為 0。
 * @property startGameTime 開始顯示的遊戲時間。
 * @property endGameTime 停止顯示的遊戲時間，不含這個時刻。
 * @property reasonId 收付原因的識別碼，例如日麻的立直棒。
 */
data class MahjongPlayerScoreChange(
    val seatIndex: Int,
    val delta: Int,
    val startGameTime: Long,
    val endGameTime: Long,
    val reasonId: String,
) {
    init {
        require(delta != 0) { "Score change must not be zero" }
        require(endGameTime > startGameTime) { "Score change must be shown for a positive duration" }
    }

    /**
     * 指定時刻是否正在顯示。
     *
     * @param gameTime 目前遊戲時間。
     * @return 在顯示期間內時為 true。
     */
    fun isShownAt(gameTime: Long): Boolean = gameTime in startGameTime until endGameTime

    companion object {
        /** 每次增減顯示的時間。 */
        const val DISPLAY_DURATION_TICKS: Long = 60L
    }
}

/**
 * 指定座位在某時刻正在顯示的增減，依原因各列一項。
 *
 * - 同一原因同時有多筆時加總成一項，加總為 0 的不列。
 * - 依各原因最早開始顯示的先後排列。
 *
 * @param seatIndex 玩家座位。
 * @param gameTime 目前遊戲時間。
 * @return 原因識別碼與增減。
 */
fun List<MahjongPlayerScoreChange>.shownChangesFor(seatIndex: Int, gameTime: Long): List<Pair<String, Int>> = filter { it.seatIndex == seatIndex && it.isShownAt(gameTime) }
    .sortedBy { it.startGameTime }
    .groupBy { it.reasonId }
    .map { (reasonId, changes) -> reasonId to changes.sumOf { it.delta.toLong() } }
    .filter { (_, delta) -> delta != 0L }
    .map { (reasonId, delta) -> reasonId to delta.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt() }
