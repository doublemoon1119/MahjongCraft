package com.doublemoon1119.mahjongcraft.platform.minecraft.room

/** 房間畫面規則選單列出的規則。 */
object RuleSelectorCandidates {
    /**
     * 決定規則選單列出哪些規則。
     *
     * - 只列伺服器開放、客戶端也有設定呈現的規則，依伺服器的順序。
     * - 房間目前的規則一定列出，即使伺服器之後關掉了它，讓玩家看得到目前的規則；它排在最後，由畫面標成不可選。
     * - 還沒收到伺服器的開放清單時列出客戶端所有的規則。
     *
     * @param known 客戶端有設定呈現的規則，依登記順序。
     * @param open 伺服器開放的規則。沒收到時為 null。
     * @param current 房間目前的規則。
     * @return 要列出的規則模組 ID。
     */
    fun of(known: List<String>, open: List<String>?, current: String): List<String> {
        if (open == null) return known
        val listed = open.filter { it in known }
        return if (current in listed || current !in known) listed else listed + current
    }
}
