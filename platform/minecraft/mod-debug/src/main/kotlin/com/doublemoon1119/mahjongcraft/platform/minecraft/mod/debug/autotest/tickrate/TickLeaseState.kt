package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

/**
 * 一個刻速租約世代的狀態。每個狀態都帶著世代號，只有同一世代的轉換會成功。
 *
 * - 用戶端的換算 hook 只在 [Owned] 時套用租約的間隔；其他狀態一律走原版。
 * - 第一次偵測到的干擾原因在 [Acquiring]、[Writing]、[Owned] 會讓狀態直接變成 [Closing]；在 [Closing] 時記進原因。
 *   [Sealed] 之後的干擾不影響證據。
 */
internal sealed interface TickLeaseState {
    /** 世代號。 */
    val generation: Long

    /** 已登記，取得任務還沒在伺服器執行緒上開始。 */
    data class Acquiring(override val generation: Long) : TickLeaseState

    /** 取得任務已開始，正在寫入加速的間隔。 */
    data class Writing(override val generation: Long) : TickLeaseState

    /**
     * 已寫入並公布。
     *
     * @property sequence 這次寫入的序號，用來把排程、抵達與換算歸給它。
     * @property intervalNanos 每刻間隔（奈秒）。
     */
    data class Owned(override val generation: Long, val sequence: Long, val intervalNanos: Long) : TickLeaseState

    /**
     * 已要求結束，等伺服器的釋放任務封存。
     *
     * @property interference 封存之前第一次偵測到的干擾；沒有時為 null。
     * @property sequence 結束前公布過的序號；沒有公布過時為 null。
     */
    data class Closing(override val generation: Long, val interference: String?, val sequence: Long?) : TickLeaseState

    /**
     * 伺服器的釋放任務已讀出伺服器計數；之後的干擾不影響證據。
     *
     * @property interference 封存之前第一次偵測到的干擾；沒有時為 null。
     * @property server 封存時的伺服器計數。
     */
    data class Sealed(override val generation: Long, val interference: String?, val server: TickLeaseServerCounts) : TickLeaseState

    /**
     * 已結束。
     *
     * @property result 終止結果。
     */
    data class Ended(override val generation: Long, val result: TickLeaseResult) : TickLeaseState
}
