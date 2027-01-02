package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

/** 讓世界保持不變的指令：時間、天氣、生物生成、方塊隨機變化與火焰蔓延都停止，也不顯示進度公告。 */
val STILL_WORLD_COMMANDS: List<String> = listOf(
    "gamerule announceAdvancements false",
    "gamerule doDaylightCycle false",
    "gamerule doWeatherCycle false",
    "gamerule doMobSpawning false",
    "gamerule randomTickSpeed 0",
    "gamerule doFireTick false",
)

/**
 * 開關指令回饋訊息的指令。
 *
 * @param shown 是否顯示指令回饋。
 * @return 不含斜線的指令。
 */
fun commandFeedbackCommand(shown: Boolean): String = "gamerule sendCommandFeedback $shown"
