package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.Serializable

/** 一局完成結果分類的 persistence DTO。 */
@Serializable
enum class RoundCompletionClassificationPersistenceDto {
    /** 胡牌或胡牌等價結果。 */
    WIN,

    /** 一般荒牌流局。 */
    EXHAUSTIVE_DRAW,

    /** 本局有人胡牌後繼續打，之後才摸完牌牆。 */
    WALL_EXHAUSTED_AFTER_WINS,

    /** 途中流局。 */
    ABORTIVE_DRAW,

    /** 第三方規則結果。 */
    EXTENSION,

    /** 指令直接結束本局。 */
    FORCED_END,
}
