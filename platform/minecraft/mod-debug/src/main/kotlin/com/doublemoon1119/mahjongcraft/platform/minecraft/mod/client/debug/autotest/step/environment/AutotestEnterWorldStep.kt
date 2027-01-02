package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.STILL_WORLD_COMMANDS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.commandFeedbackCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.timeOfDay

/** 建立並進入測試世界。其他步驟都在這個世界中執行，因此一律執行。 */
internal object AutotestEnterWorldStep : AutotestStep {
    override val id: String = "world"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    /** 固定的時間，白天正午。 */
    private const val FIXED_TIME = 6000L

    /** 進入世界後設定測試環境的指令。 */
    private val SETUP_COMMANDS = listOf(commandFeedbackCommand(shown = false)) + STILL_WORLD_COMMANDS + listOf("time set $FIXED_TIME", "weather clear")

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        if (!context.waitToEnterWorld("Entered the test world", AutotestWorld.createAndEnter(client))) return
        context.check("Player is in creative mode", client.gameMode?.playerMode?.isCreative == true)
        // 固定的白天與天氣讓每次截圖的光線相同；不讓生物生成、方塊隨機變化或火焰蔓延改變畫面；關掉指令回饋與進度公告，避免
        // 聊天訊息遮住畫面。
        if (!SETUP_COMMANDS.all { context.runCheckedCommand(it) }) return
        val level = checkNotNull(client.level)
        val synced = context.waitUntil { level.timeOfDay == FIXED_TIME && !level.isRaining }
        if (!context.check("The client shows the fixed time and clear weather", synced)) return
        context.screenshot("entered")
    }
}
