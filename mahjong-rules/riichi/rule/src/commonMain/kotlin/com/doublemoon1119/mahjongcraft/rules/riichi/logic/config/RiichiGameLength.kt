package com.doublemoon1119.mahjongcraft.rules.riichi.logic.config

import com.doublemoon1119.mahjongcraft.logic.config.GameLength

/**
 * 立直麻將的遊戲長度
 */
sealed interface RiichiGameLength : GameLength {
    /**
     * 一局
     */
    data object OneGame : RiichiGameLength {
        override val totalRounds: Int = 1
    }

    /**
     * 東風戰
     */
    data object East : RiichiGameLength {
        override val totalRounds: Int = 4
    }

    /**
     * 半莊 (東南風)
     */
    data object TwoWinds : RiichiGameLength {
        override val totalRounds: Int = 8
    }
}
