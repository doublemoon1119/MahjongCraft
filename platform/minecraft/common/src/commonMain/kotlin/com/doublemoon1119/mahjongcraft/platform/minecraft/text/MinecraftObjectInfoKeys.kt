package com.doublemoon1119.mahjongcraft.platform.minecraft.text

/** 準星指到麻將物件時，資訊提示模組（例如 Jade）顯示的文字。 */
object MinecraftObjectInfoKeys {
    /** 牌桌正在對局。 */
    const val TABLE_PLAYING = "mahjongcraft.object_info.table_playing"

    /** 點棒的點數。參數為點數。 */
    const val SCORING_STICK_POINTS = "mahjongcraft.object_info.scoring_stick_points"

    /** AI 玩家使用的策略。參數為策略名稱。 */
    const val AI_STRATEGY = "mahjongcraft.object_info.ai_strategy"

    /** Jade 設定畫面中，牌桌資訊的開關名稱。 */
    const val JADE_TABLE = "config.jade.plugin_mahjongcraft.table"

    /** Jade 設定畫面中，麻將牌資訊的開關名稱。 */
    const val JADE_TILE = "config.jade.plugin_mahjongcraft.tile"

    /** Jade 設定畫面中，點棒資訊的開關名稱。 */
    const val JADE_SCORING_STICK = "config.jade.plugin_mahjongcraft.scoring_stick"

    /** Jade 設定畫面中，麻將機器人資訊的開關名稱。 */
    const val JADE_BOT = "config.jade.plugin_mahjongcraft.bot"
}
