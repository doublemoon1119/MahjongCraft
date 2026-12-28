package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.holdWorldWhen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.observationPauseAvailable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.AutotestTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.offeredActions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.submit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.tableScreenshots
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitForAction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongPlayerInfoEntity
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.AABB

/**
 * 立直宣告付出立直棒時，玩家資訊上短暫顯示的分數變動。
 *
 * - 需要前面步驟開好的牌局。載入日麻情境後由本人宣告立直。
 * - 宣告送出後，在伺服器第一次有玩家資訊帶著扣分的那一刻停住世界，讓變動停在畫面上截圖，之後放行。
 */
internal object AutotestScoreChangeStep : AutotestStep {
    override val id: String = "score-change"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready before the score change scenario", context.ensureGameRunning())) return
        if (!context.check("The world can hold for the score change", context.observationPauseAvailable())) return
        val feedback = context.runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = context.waitUntil { feedback.answered }
        val detail = feedback.failures.joinToString().ifEmpty { if (answered) null else "No result" }
        if (!context.check("The riichi scenario loads", answered && feedback.succeeded, detail)) return
        if (!context.check("The riichi scenario presentation finishes", context.waitUntilTableIdle())) return
        val riichi = context.waitForAction(RiichiGameAction.Riichi.id)
        if (!context.check("Riichi is offered", riichi != null, context.offeredActions()) || riichi == null) return
        try {
            if (!context.check("Riichi is accepted", context.submit(riichi))) return
            if (!context.holdWorldWhen("the riichi stick score change") { server -> server.showsScoreDecrease() }) return
            context.tableScreenshots("riichi-score-change")
        } finally {
            withContext(NonCancellable) { context.releaseWorld() }
        }
    }

    /**
     * 牌桌附近有玩家資訊此刻正顯示扣分。
     *
     * @return 有時為 true。
     */
    private fun MinecraftServer.showsScoreDecrease(): Boolean {
        val level = overworld()
        return level.getEntitiesOfClass(MahjongPlayerInfoEntity::class.java, AABB(AutotestTable.POSITION).inflate(SEARCH_RADIUS))
            .any { info -> info.scoreChanges.any { it.delta < 0 && it.isShownAt(level.gameTime) } }
    }

    /** 本人可以宣告立直的日麻情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/ippatsu_tsumo"

    /** 在牌桌周圍找玩家資訊的範圍。 */
    private const val SEARCH_RADIUS = 8.0
}
