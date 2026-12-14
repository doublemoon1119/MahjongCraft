package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

/** 一個刻速租約世代結束時，刻速的處置。 */
internal enum class TickLeaseOutcome {
    /** 取得任務開始前就已結束或有干擾，沒有寫入。 */
    NOT_WRITTEN,

    /** 取得時伺服器不符合資格（凍結、sprint、暫停、多人、區網等），沒有寫入。 */
    INELIGIBLE,

    /** 已改回基準。 */
    RESTORED,

    /** 改回已提交，但之後的通知失敗。基準已生效。 */
    RESTORED_WITH_ERROR,

    /** 外部寫入取代了租約寫的刻速；外部的值保留。 */
    EXTERNALLY_SUPERSEDED,

    /** 改回在提交前失敗，刻速仍是加速的。伺服器保留清理責任。 */
    RESTORE_FAILED,

    /** 伺服器停止時結束。 */
    SERVER_STOPPED,
}
