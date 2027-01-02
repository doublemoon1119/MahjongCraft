package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

/** 讓世界保持不變的指令：時間、天氣、生物生成、方塊隨機變化與火焰蔓延都停止，也不顯示進度公告。 */
val STILL_WORLD_COMMANDS: List<String> = listOf(
    "gamerule show_advancement_messages false",
    "gamerule advance_time false",
    "gamerule advance_weather false",
    "gamerule spawn_mobs false",
    "gamerule random_tick_speed 0",
    "gamerule fire_spread_radius_around_player 0",
)

/**
 * 開關指令回饋訊息的指令。
 *
 * @param shown 是否顯示指令回饋。
 * @return 不含斜線的指令。
 */
fun commandFeedbackCommand(shown: Boolean): String = "gamerule send_command_feedback $shown"
