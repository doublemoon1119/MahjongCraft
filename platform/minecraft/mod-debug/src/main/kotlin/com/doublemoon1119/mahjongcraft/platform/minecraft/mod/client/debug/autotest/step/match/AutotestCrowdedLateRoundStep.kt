package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import net.minecraft.world.phys.Vec3

/**
 * 載入台灣麻將最擠的局末：本人當莊家，四家都有五組明槓，八張花都在本人的花牌區，牌河幾乎放滿。截圖看各家的牌有沒有疊在一起。
 *
 * - 需要前面步驟開好的牌局。場景把牌桌換成台灣麻將，排在其他台灣麻將步驟之後。
 * - 截圖有本人的視角、牌桌前上方俯視，以及本人那一側的正上方。
 */
internal object AutotestCrowdedLateRoundStep : AutotestStep {
    override val id: String = "crowded-late-round"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the crowded late round scenario", context.ensureGameRunning())) return
        val feedback = context.runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = context.waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!context.check("The crowded late round scenario loads", answered && feedback.succeeded, detail)) return
        if (!context.check("The crowded late round scenario presentation finishes", context.waitUntilTableIdle())) return

        context.tableScreenshots("crowded-late-round")
        val center = Vec3.atBottomCenterOf(AutotestTable.POSITION)
        val player = checkNotNull(context.client.player).position()
        // 往本人那一側偏移，避開牌桌中央上方的局況顯示。
        val toward = Vec3(player.x - center.x, 0.0, player.z - center.z).normalize().scale(SEAT_SIDE_OFFSET)
        context.screenshotFrom("crowded-late-round-top", eye = center.add(toward).add(0.0, TOP_CAMERA_HEIGHT, 0.0), yaw = 0f, pitch = TOP_CAMERA_PITCH)
    }

    /** 最擠的局末場景。 */
    private const val SCENARIO_ID = "mahjongcraft:taiwan/debug/crowded_late_round"

    /** 正上方鏡頭比牌桌控制方塊底部高多少格。 */
    private const val TOP_CAMERA_HEIGHT = 3.0

    /** 正上方鏡頭往本人那一側偏移多少格。 */
    private const val SEAT_SIDE_OFFSET = 1.0

    /** 正上方鏡頭的俯角，朝正下方。 */
    private const val TOP_CAMERA_PITCH = 90f
}
