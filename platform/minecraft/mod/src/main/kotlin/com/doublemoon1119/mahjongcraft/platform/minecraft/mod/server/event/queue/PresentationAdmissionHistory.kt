package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

/** 這個世界執行期的呈現佇列是否曾經開放收件，供只能在開放收件之前執行的啟動步驟檢查。 */
fun interface PresentationAdmissionHistory {
    /**
     * 呈現佇列是否曾經開放收件。開放之後即使關閉或處置也維持 true。
     *
     * @return 曾經開放收件時為 true。
     */
    fun hasOpened(): Boolean
}
