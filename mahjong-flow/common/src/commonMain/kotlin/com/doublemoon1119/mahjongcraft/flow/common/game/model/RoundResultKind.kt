package com.doublemoon1119.mahjongcraft.flow.common.game.model

/** 局結算的類型，只用來分類聊天文字。途中流局等語意由規則模組與結果 ID 表示。 */
enum class RoundResultKind {
    /** 和牌。 */
    WIN,

    /** 流局，包含途中流局。 */
    DRAW,
}
