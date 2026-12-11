package com.doublemoon1119.mahjongcraft.flow.server.state

/** [PreparedAuthoritativeSave.publish] 的結果。 */
enum class AuthoritativeSavePublication {
    /** 內容已設定並標記待保存。 */
    PUBLISHED,

    /** 容器已凍結，內容沒有設定。寫入不會採用。 */
    FROZEN,

    /** 內容已設定，但容器在標記待保存之前凍結：最後一次存檔可能沒有包含它。寫入照常採用，遺失另外回報。 */
    PUBLISHED_LATE,
}
