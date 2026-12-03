package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

/**
 * 一筆權威寫入的來源，決定登記本局收尾時採用的摘要檢查。只影響這一次登記，不保存。
 */
enum class RoundConclusionWriteSource {
    /** 一般寫入：流局結束的摘要分類必須是同一種流局。 */
    REGULAR,

    /** 反應後特殊結果的正式入口：流局結束的摘要另可記為和牌等價或擴充結果。 */
    SPECIAL_OUTCOME,
}
