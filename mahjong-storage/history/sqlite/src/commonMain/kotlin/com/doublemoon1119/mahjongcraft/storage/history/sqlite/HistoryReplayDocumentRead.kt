package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlinx.serialization.json.JsonObject

/** 讀取一場已封存牌譜文件的結果。 */
sealed interface HistoryReplayDocumentRead {
    /** 查無這一場的牌譜。 */
    data object Missing : HistoryReplayDocumentRead

    /** 牌譜的存放大小或解壓後大小超過上限。 */
    data object TooLarge : HistoryReplayDocumentRead

    /** 存放內容無法還原成文字。 */
    data object Unreadable : HistoryReplayDocumentRead

    /**
     * 存放版本不是這個版本的程式讀得懂的版本，例如較新的 MahjongCraft 寫出的牌譜。
     *
     * @property formatVersion 資料列記錄的存放版本。
     */
    data class Unsupported(val formatVersion: Int) : HistoryReplayDocumentRead

    /** 還原後的文字不是上限內可解析的 JSON 物件。 */
    data object Unparseable : HistoryReplayDocumentRead

    /**
     * 已解析的牌譜文件。
     *
     * @property document 封存時寫入的精簡牌譜文件。
     */
    data class Found(val document: JsonObject) : HistoryReplayDocumentRead
}
