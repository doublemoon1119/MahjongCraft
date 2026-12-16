package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.query

/**
 * 一次歷史查詢取得的送出名額，見 [ClientHistoryRequestGate]。收到回覆或放棄等待時以 [settle] 交還，下一次查詢的間隔從那時起算。
 *
 * @property onSettle 交還名額時通知送出 gate。
 */
internal class ClientHistoryRequestSlot(private val onSettle: (ClientHistoryRequestSlot) -> Unit) {
    /** 是否已交還。 */
    private var settled = false

    /** 交還名額。重複呼叫不做事。 */
    fun settle() {
        val first = synchronized(this) { !settled.also { settled = true } }
        if (first) onSettle(this)
    }
}
