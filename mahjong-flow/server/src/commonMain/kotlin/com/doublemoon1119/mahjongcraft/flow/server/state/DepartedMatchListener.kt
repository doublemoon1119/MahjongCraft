package com.doublemoon1119.mahjongcraft.flow.server.state

/**
 * 接收權威交易中離開場地的場次。
 *
 * 在權威交易鎖內、新狀態採用之後同步呼叫，每筆有場次離開的交易一次。實作須快、不可掛起、不得阻塞、不得重入 store；丟出的錯誤
 * 照提交後的錯誤處理，不撤回已採用的狀態。以 [AuthoritativeStateStore.load] 換上的狀態不經過這裡。
 */
fun interface DepartedMatchListener {
    /**
     * 接收一筆交易中所有離開的場次。
     *
     * @param departures 離開的場次，至少一筆。
     */
    fun onDeparted(departures: List<DepartedMatch>)

    /** 不接收通知的實作。 */
    companion object {
        /** 不處理任何通知。 */
        val NONE: DepartedMatchListener = DepartedMatchListener { }
    }
}
