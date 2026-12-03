package com.doublemoon1119.mahjongcraft.example.ai

/** 範例模組提供的 AI 策略識別碼。 */
object ExampleAiStrategyIds {
    /** 以剛摸入的牌為優先捨牌目標的摸切策略。 */
    const val TSUMOGIRI: String = "mahjongcraft_example:tsumogiri"

    /** 沿用內建期望值策略、更重視防守的謹慎策略。 */
    const val CAUTIOUS: String = "mahjongcraft_example:cautious"
}
