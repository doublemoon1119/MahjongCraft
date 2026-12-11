package com.doublemoon1119.mahjongcraft.flow.server.state

/** [AuthoritativeStateSaveTarget.prepare] 準備好、尚未發布的存檔內容。 */
fun interface PreparedAuthoritativeSave {
    /**
     * 把內容發布到存檔容器並標記待保存。在發布許可內執行，不得掛起或呼叫 store。
     *
     * @return 發布的結果。
     */
    fun publish(): AuthoritativeSavePublication
}
