package com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 日本麻將特有的積分配置實作。
 *
 * @property initialScore 初始點數，通常為 25000。
 * @property bustThreshold 擊飛門檻，點數低於此值則結束對局。null 表示不因點數擊飛，預設為 0。
 * @property minPointsToWin 一位必要點數（如 30000），未達標時東風戰觸發南入、半莊觸發西入。
 * @property notenPenaltyUnit 一般流局（牌山摸盡）時，不聽罰符的基數，標準值為 1000。實際罰符總額
 *   由 [MahjongRuleModule.declareExhaustiveDraw] 依對局人數換算為「基數 * (人數 - 1)」（四人對局為 3000、三人對局為 2000），
 *   而非這裡直接設定固定總額——這樣不同玩家人數的對局才能共用同一個基數設定，不需要為每種人數各自設定總額。
 *   總額除不盡聽牌或不聽人數時，每位玩家的收付向下取整，例如四人兩家聽牌時基數須為偶數才會完整分配。
 *   Minecraft 房間設定只接受 100 的倍數。
 */
data class RiichiScoreConfig(
    override val initialScore: Int = 25000,
    override val bustThreshold: Int? = 0,
    val minPointsToWin: Int = 30000,
    val notenPenaltyUnit: Int = 1000,
) : ScoreConfig
