package com.doublemoon1119.mahjongcraft.logic.table

/**
 * 本局是否已經有人胡牌後繼續打：有玩家記著 [BuiltInPlayerComponents.WINNER_HAND]。這個組件每局重設。
 *
 * 例如四川麻將的血戰到底在第一個人胡牌之後為 true，直到換局。
 */
val TableState.hasContinuingWins: Boolean
    get() = players.any { it.components[BuiltInPlayerComponents.WINNER_HAND] != null }

/**
 * 牌牆摸完時這一局的結果分類：已經有人胡牌後繼續打時為 [RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS]，
 * 否則為 [RoundCompletionClassification.EXHAUSTIVE_DRAW]。
 */
val TableState.wallExhaustionClassification: RoundCompletionClassification
    get() = if (hasContinuingWins) RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS else RoundCompletionClassification.EXHAUSTIVE_DRAW
