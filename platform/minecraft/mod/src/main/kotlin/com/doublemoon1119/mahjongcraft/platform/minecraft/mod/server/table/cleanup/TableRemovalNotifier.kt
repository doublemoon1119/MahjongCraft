package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import kotlin.uuid.Uuid

/** 捕捉桌子移除通知的來源，並在權威清理完成後安排不阻塞主執行緒的交付。 */
interface TableRemovalNotifier {
    /**
     * 取得仍存在的原桌子與追蹤者。沒有有效 session 時不建立通知。
     *
     * @param tableId 要清理的桌子。
     * @return 可以安排通知的原來源。未啟動 session 時為 null。
     */
    suspend fun capture(tableId: Uuid): TableRemovalNotification?

    /**
     * 確認捕捉的來源未被取代。
     *
     * @param notification 清理前捕捉的來源。
     * @return 原 session 與條目仍有效時為 true。
     */
    fun isCurrent(notification: TableRemovalNotification): Boolean

    /**
     * 登記成功清理，阻止原來源再交付可重建桌況的回覆。
     *
     * @param notification 已確認完成權威移除的來源。
     * @return 原來源仍相符並已登記時為 true。被取代時不得繼續清理。
     */
    fun beginRemoval(notification: TableRemovalNotification): Boolean

    /**
     * 位置條目實際刪除後，在同一次主執行緒執行內確定移除並安排交付，不等待送出工作完成。
     *
     * @param notification 清理前捕捉的來源。
     * @param removedPlayerIds 清理交易實際移除的房間或對局中的真人。登記失效時取他們當下的連線。
     */
    fun completeRemoval(notification: TableRemovalNotification, removedPlayerIds: Set<Uuid>)

    /**
     * 清理在確定移除之前失敗、過期或取消時，釋放本次開始清理的標記，不回復已提交的權威狀態。
     *
     * @param notification 需要釋放的原來源。
     */
    fun cancelRemoval(notification: TableRemovalNotification)
}
