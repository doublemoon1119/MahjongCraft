package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/**
 * 加入呈現項目時的準備交易。準備函式每取得一項資源（例如忙碌標記），就立即登記撤銷它的動作。
 *
 * - 項目沒有被接受時（準備函式回傳 null 或丟出例外、提交失敗），佇列依登記的相反順序執行撤銷，各自隔離失敗。
 * - 項目被接受之後不再執行撤銷，資源改由項目的結算釋放。
 * - 只在加入的那一次呼叫內、佇列鎖內使用。
 */
class PresentationPreparation internal constructor() {
    /** 依登記順序的撤銷動作。 */
    private val rollbacks = ArrayList<Pair<String, () -> Unit>>()

    /**
     * 登記一個撤銷動作。
     *
     * @param name 診斷用的名稱。
     * @param action 撤銷動作。
     */
    fun onRollback(name: String, action: () -> Unit) {
        rollbacks += name to action
    }

    /**
     * 取出全部撤銷動作，依登記的相反順序排列。之後清單為空。
     *
     * @return 撤銷動作。
     */
    internal fun takeRollbacks(): List<Pair<String, () -> Unit>> = rollbacks.asReversed().toList().also { rollbacks.clear() }
}
