package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

/**
 * 牌譜回放在一種視角中，本局資訊與各家玩家資訊是否顯示。
 *
 * @property shownByDefault 沒有改過的項目是否顯示。
 */
internal class HistoryReplayPanelVisibility(private val shownByDefault: Boolean) {
    /** 與預設不同的玩家資訊，記錄初始座位。 */
    private val changedPlayers = mutableSetOf<Int>()

    /** 是否顯示本局資訊。 */
    var roundInfo: Boolean = shownByDefault

    /** 是否所有項目都是預設值。 */
    val isDefault: Boolean get() = roundInfo == shownByDefault && changedPlayers.isEmpty()

    /**
     * 一家的玩家資訊是否顯示。
     *
     * @param seat 初始座位。
     * @return 顯示時為 true。
     */
    fun playerInfo(seat: Int): Boolean = shownByDefault != (seat in changedPlayers)

    /**
     * 設定一家的玩家資訊是否顯示。
     *
     * @param seat 初始座位。
     * @param shown 是否顯示。
     */
    fun setPlayerInfo(seat: Int, shown: Boolean) {
        if (shown == shownByDefault) changedPlayers.remove(seat) else changedPlayers.add(seat)
    }

    /** 所有項目恢復預設值。 */
    fun reset() {
        roundInfo = shownByDefault
        changedPlayers.clear()
    }
}
