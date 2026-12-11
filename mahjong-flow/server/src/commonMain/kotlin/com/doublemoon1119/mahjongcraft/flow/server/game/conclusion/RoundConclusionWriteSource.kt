package com.doublemoon1119.mahjongcraft.flow.server.game.conclusion

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition

/**
 * 一筆權威寫入的來源，決定登記本局收尾時採用的摘要檢查。只影響這一次登記，不保存。
 */
enum class RoundConclusionWriteSource {
    /** 一般寫入：流局結束的摘要分類必須是同一種流局。 */
    REGULAR,

    /**
     * 反應後特殊結果的正式入口：流局結束的摘要另可記為和牌等價或擴充結果。前值掛著
     * [PendingGameTransition.ResolveExhaustedWall] 時，可以把它換成本局結算後的待完成流程。
     */
    SPECIAL_OUTCOME,

    /**
     * 命令在同一筆寫入結束本局並寫入流局摘要，例如途中流局宣告。寫入自己交接本局的結算呈現。只有這個來源可以不自己掛上待完成流程、
     * 由登記掛上 [PendingGameTransition.BeginRoundEndDecision]。
     */
    ABORTIVE_DRAW_DECLARATION,

    /**
     * 指令在同一筆寫入強制結束本局並寫入強制結束摘要。寫入自己交接本局的結算呈現，與 [ABORTIVE_DRAW_DECLARATION] 一樣由登記掛上
     * [PendingGameTransition.BeginRoundEndDecision]。前值不能有待完成流程，只有這個來源可以寫入強制結束。
     */
    FORCED_END,

    /** 特殊結果不成立後排定一般流局結算：只能把 [PendingGameTransition.ResolveExhaustedWall] 換成 [PendingGameTransition.SettleExhaustiveDraw]。 */
    EXHAUSTED_WALL_SCHEDULE,
}
