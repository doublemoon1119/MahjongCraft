package com.doublemoon1119.mahjongcraft.flow.server.state

/**
 * 測試用的存檔目標：準備與發布時各呼叫一個可替換的動作。
 *
 * @property onPrepare 準備存檔內容時呼叫，可丟錯模擬準備失敗。
 * @property onPublish 在發布許可內、狀態指派之前呼叫。
 */
internal class RecordingSaveTarget(
    var onPrepare: (AuthoritativeStateSnapshot) -> Unit = {},
    var onPublish: (AuthoritativeStateSnapshot) -> Unit = {},
) : AuthoritativeStateSaveTarget {
    override fun prepare(snapshot: AuthoritativeStateSnapshot): PreparedAuthoritativeSave {
        onPrepare(snapshot)
        return PreparedAuthoritativeSave {
            onPublish(snapshot)
            AuthoritativeSavePublication.PUBLISHED
        }
    }
}

/**
 * 安裝一個 [RecordingSaveTarget]。
 *
 * @param onPublish 每次存檔發布時呼叫。
 * @return 安裝的目標，之後可以替換它的動作。
 */
internal suspend fun AuthoritativeStateStore.installRecordingSaveTarget(onPublish: (AuthoritativeStateSnapshot) -> Unit = {}): RecordingSaveTarget = RecordingSaveTarget(onPublish = onPublish).also { installSaveTarget(it) }
