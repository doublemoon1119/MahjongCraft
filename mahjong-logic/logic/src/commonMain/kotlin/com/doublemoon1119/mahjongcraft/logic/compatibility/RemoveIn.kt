package com.doublemoon1119.mahjongcraft.logic.compatibility

/**
 * 標記只為了相容舊版而保留、到了指定版本要移除的程式。
 *
 * - `verifyPendingRemovals` 從原始碼讀取這個標記。模組所屬版本線的版本到達 [version]（含開發中的 `-SNAPSHOT`）時失敗，並列出位置與 [action]。
 * - 標在屆時要刪除或改寫的宣告上，呼叫它的地方不必標。
 * - 兩個參數都要直接寫成字串，不能用常數，檢查才讀得到。
 * - 給自己看的提醒，不會通知擴充作者。公開 API 棄用時另外使用 `@Deprecated`。
 * - MahjongCraft 自己使用，不屬於公開 API，擴充不應該使用。
 *
 * @property version 開始不再保留的版本，例如 `0.5.0`。
 * @property action 屆時要做的事，以英文撰寫。
 */
@Retention(AnnotationRetention.SOURCE)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class RemoveIn(val version: String, val action: String)
