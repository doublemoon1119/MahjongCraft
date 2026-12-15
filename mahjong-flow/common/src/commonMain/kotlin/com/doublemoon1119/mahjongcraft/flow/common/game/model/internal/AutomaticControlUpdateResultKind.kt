package com.doublemoon1119.mahjongcraft.flow.common.game.model.internal

/** 伺服器處理一筆自動操作更新請求的結果種類。 */
enum class AutomaticControlUpdateResultKind {
    /** 請求已接受。 */
    ACCEPTED,

    /** 請求內容無效或不受目前規則支援。 */
    REJECTED,

    /** 請求所依據的版本已過期。 */
    STALE,

    /** 指定對局不存在、已結束或目前無法提供設定。 */
    UNAVAILABLE,
}
