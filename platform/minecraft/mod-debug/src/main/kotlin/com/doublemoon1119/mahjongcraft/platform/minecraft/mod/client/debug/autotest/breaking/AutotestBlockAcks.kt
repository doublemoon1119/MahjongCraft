package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.breaking

import java.util.Collections
import java.util.WeakHashMap

/**
 * 用戶端世界已套用的方塊預測確認序號，由版本轉接的 mixin 在 `ClientLevel.handleBlockChangedAck(int)` 結束時呼叫。確認封包只帶
 * 累計的序號；這時到這個序號為止的預測都已結束，用戶端的方塊是預測保留的原狀態或伺服器送來的更正，由呼叫端讀方塊 ID 確認。
 */
internal object AutotestBlockAcks {
    /** 每個用戶端世界已套用的最大序號。 */
    private val applied: MutableMap<Any, Int> = Collections.synchronizedMap(WeakHashMap())

    /**
     * 套用了一個確認。
     *
     * @param level 用戶端世界。
     * @param sequence 確認的序號（到這個序號為止）。
     */
    @JvmStatic
    fun onAcknowledged(level: Any, sequence: Int) {
        applied.merge(level, sequence, ::maxOf)
    }

    /**
     * @param level 用戶端世界。
     * @return 這個世界已套用的最大序號；還沒有時為 null。
     */
    fun applied(level: Any): Int? = applied[level]

    /**
     * @param level 用戶端世界。
     * @param sequence 預測序號。
     * @return 這個世界已套用的確認涵蓋這個序號（確認是累計的）時為 true。
     */
    fun covers(level: Any, sequence: Int): Boolean = applied(level)?.let { it >= sequence } == true
}
