package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.WorldPace
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.advanceHeldWorldTo
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.holdWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.observationPauseAvailable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.releaseWorld
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.stepHeldWorldUntil
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.overheadScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.seatedScreenshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.standNorthOfTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.SavedTablePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.checkReloadedTablePresentationsNeverShown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.clientTablePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.reloadTablePresentations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.presentation.saveTablePresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.MinecraftServer
import net.minecraft.world.phys.Vec3
import java.util.UUID
import kotlin.uuid.Uuid

/**
 * 依序觸發和牌、結算等演出的 debug 預覽並截圖。
 *
 * - 播到固定的畫面時截圖：結算面板從坐在桌邊的眼睛高度拍，和牌與展示的牌從上方俯視。
 * - 觸發前先停住世界（見 [holdWorld]）：預覽在停住時生成，用戶端看到它們之前不會播完；之後放行到觸發後第
 *   [Presentation.captureTicks] 刻再停住截圖。加速與原速都在同一個遊戲時間截圖。
 * - 截圖之後仍停住，檢查載入的複本（見 [checkReloadedPresentations]）：它們和預覽一起到期，所以世界一刻一刻推進（見
 *   [WorldPace.Held]），用掉的刻數每次都一樣；檢查完才放行。
 * - 等每個預覽播完、清掉自己的實體後，才觸發下一個。
 * - 預覽不屬於任何牌局，在還沒有牌局的世界中執行，所以世界中本 mod 的實體只會因為預覽而增減。
 * - 預覽的結算面板、和牌展示與特效第一次出現在客戶端時就已確認。截圖後檢查它們的存檔資料，見 [checkReloadedPresentations]；
 *   預覽播完後再載入同一份資料，已過結束時間，第一次 tick 就移除，客戶端從未把它當成已確認的。
 */
internal object AutotestPresentationsStep : AutotestStep {
    override val id: String = "presentations"

    override suspend fun run(context: AutotestContext) {
        if (!context.standNorthOfTable(distance = 4.5, pitch = 35f)) return
        PRESENTATIONS.forEach { presentation -> if (!runPresentation(context, presentation)) return }
    }

    /**
     * 觸發一個預覽，截圖後等它播完。
     *
     * @param context 步驟環境。
     * @param presentation 要觸發的預覽。
     * @return 預覽正常播完、清掉自己的實體時為 true。
     */
    private suspend fun runPresentation(context: AutotestContext, presentation: Presentation): Boolean {
        val before = context.modEntityPositions().keys
        if (!context.check("The world can hold for presentation ${presentation.name}", context.observationPauseAvailable())) return false
        val saved = showHeld(context, presentation, before) ?: return false
        val finished = context.waitUntil { (context.modEntityPositions().keys - before).isEmpty() }
        if (!context.check("Presentation ${presentation.name} finishes and removes its entities", finished)) return false
        saved.data?.let { context.checkReloadedTablePresentationsNeverShown(it, "of ${presentation.name} past their end") }
        return true
    }

    /**
     * 一個預覽觸發、截圖並檢查過複本之後的結果。
     *
     * @property data 存下的資料；預覽沒有一次性桌上表演時為 null。
     */
    private class Shown(val data: List<SavedTablePresentation>?)

    /**
     * 停住世界觸發並截圖，仍停住時檢查載入的複本，最後放行，見 [runPresentation]。
     *
     * @param context 步驟環境。
     * @param presentation 要觸發的預覽。
     * @param before 觸發之前本 mod 的實體。
     * @return 存下的資料；觸發或截圖失敗時為 null。
     */
    private suspend fun showHeld(context: AutotestContext, presentation: Presentation, before: Set<UUID>): Shown? {
        try {
            if (!context.holdWorld("presentation ${presentation.name}")) return null
            if (!showPresentation(context, presentation, before)) return null
            return Shown(context.checkReloadedPresentations(presentation, before))
        } finally {
            withContext(NonCancellable) { context.releaseWorld() }
        }
    }

    /**
     * 觸發一個預覽，等用戶端看到它的桌上表演，播到要截圖的畫面時截圖。
     *
     * @param context 步驟環境。
     * @param presentation 要觸發的預覽。
     * @param before 觸發之前本 mod 的實體。
     * @return 播到截圖的畫面時為 true；截圖本身的失敗另記為檢查。
     */
    private suspend fun showPresentation(context: AutotestContext, presentation: Presentation, before: Set<UUID>): Boolean {
        val triggeredAt = context.onServer { server -> server.overworld().gameTime }
        if (!context.runCheckedCommand(presentation.command)) return false
        // 一出現就記下預覽的桌上表演，之後任何一個在用戶端看到之前離開伺服器，就不會再等到。
        val expected = mutableSetOf<UUID>()
        val spawned = context.waitUntil { context.newTablePresentationIds(before).also { expected += it }.isNotEmpty() }
        if (!context.check("Presentation ${presentation.name} spawns its entities", spawned)) return false
        val firstSeen = mutableMapOf<UUID, Boolean>()
        val pairing = context.awaitOutcome("Presentation ${presentation.name} pairing") {
            val serverIds = context.newTablePresentationIds(before)
            expected += serverIds
            serverIds.forEach { id -> context.clientTablePresentation(id)?.let { entity -> firstSeen.getOrPut(id) { entity.displayConfirmed } } }
            val lost = expected - serverIds - firstSeen.keys
            when {
                lost.isNotEmpty() -> AutotestWaitOutcome.Failed("The preview removed $lost before the client saw them")
                firstSeen.keys.containsAll(expected) -> AutotestWaitOutcome.Ready(Unit)
                else -> AutotestWaitOutcome.Pending("${firstSeen.size} of ${expected.size} seen")
            }
        }
        val paired = pairing is AutotestWaitResult.Ready
        val pairingDetail = (pairing as? AutotestWaitResult.Failed)?.reason ?: "${firstSeen.size} seen"
        if (!context.check("Presentation ${presentation.name} pairs its table presentations with the client", paired, pairingDetail)) return false
        val hidden = firstSeen.filterValues { confirmed -> !confirmed }.keys
        context.check("Presentation ${presentation.name} is confirmed when the client first sees it", hidden.isEmpty(), "${hidden.size} of ${firstSeen.size} unconfirmed")
        if (!context.advanceHeldWorldTo("presentation ${presentation.name}", triggeredAt + presentation.captureTicks)) return false
        val positions = context.modEntityPositions().filterKeys { it !in before }.values
        if (!context.check("Presentation ${presentation.name} is still showing at the capture time", positions.isNotEmpty())) return false
        // 預覽依玩家的位置擺放，鏡頭對準預覽實體範圍的中心。結算面板在最高的實體上方，其他實體（例如攤開的手牌）在桌面。
        val x = positions.map { it.x }.average()
        val z = positions.map { it.z }.average()
        if (presentation.seated) {
            context.seatedScreenshot("presentation-${presentation.name}", Vec3(x, positions.maxOf { it.y }, z))
        } else {
            context.overheadScreenshot("presentation-${presentation.name}", Vec3(x, positions.minOf { it.y }, z))
        }
        return true
    }

    /**
     * 預覽仍在播放時，它的一次性桌上表演經過存檔再載入（換新的實體識別碼）：
     *
     * - 預覽的表演識別碼仍有效：載入的複本確認並顯示，與原本的實體一起播到結束時間後移除。
     * - 存檔中的表演識別碼換成別的：第一次 tick 就移除，客戶端從未把它當成已確認的。
     *
     * 世界在觀察暫停中，所有等待都一刻一刻推進（見 [WorldPace.Held]），複本與預覽一起到期之前要等到的事，每次用掉的刻數都一樣。
     *
     * 存下的資料留給 [runPresentation] 在預覽播完、已過結束時間之後再載入一次，那時同樣在第一次 tick 就移除。
     *
     * @param presentation 預覽。
     * @param before 觸發預覽之前本 mod 的實體。
     * @return 存下的資料。預覽沒有一次性桌上表演時為 null。
     */
    private suspend fun AutotestContext.checkReloadedPresentations(presentation: Presentation, before: Set<UUID>): List<SavedTablePresentation>? {
        val name = presentation.name
        val saved = onServer { server -> newTablePresentations(server, before).map(::saveTablePresentation) }
        if (!check("Presentation $name has table presentations to reload", saved.isNotEmpty())) return null
        val copies = onServer { server -> reloadTablePresentations(server, saved) }
        val pace = WorldPace.Held("the reloaded table presentations of $name", maxTicks = RELOAD_MAX_HELD_TICKS)
        val shown = stepHeldWorldUntil(pace.subject, pace.maxTicks) {
            val removed = onServer { server -> copies.filter { id -> server.overworld().getEntity(id) == null } }
            when {
                copies.all { id -> clientTablePresentation(id)?.displayConfirmed == true } -> AutotestWaitOutcome.Ready(Unit)
                removed.isNotEmpty() -> AutotestWaitOutcome.Failed("The server removed $removed before the client confirmed them")
                else -> AutotestWaitOutcome.Pending("Not all confirmed on the client")
            }
        }
        check("Reloaded table presentations of $name are confirmed while their key is current", shown is AutotestWaitResult.Ready, "$shown")
        // 同一刻載入的原識別碼複本必須留著，換了識別碼的複本被移除只能是因為識別碼不符。
        checkReloadedTablePresentationsNeverShown(saved.map { it.withKey(Uuid.random()) }, "of $name with another key", validControl = saved, pace = pace)
        return saved
    }

    /**
     * 伺服器上觸發預覽之後才出現的一次性桌上表演實體。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     * @param before 觸發預覽之前本 mod 的實體。
     * @return 實體。
     */
    private fun newTablePresentations(server: MinecraftServer, before: Set<UUID>): List<TablePresentationEntity> = server.allLevels.flatMap { level -> level.allEntities.filterIsInstance<TablePresentationEntity>().filter { it.uuid !in before } }

    /**
     * 伺服器上觸發預覽之後才出現的一次性桌上表演實體識別碼。在伺服器執行緒呼叫。
     *
     * @param server 伺服器。
     * @param before 觸發預覽之前本 mod 的實體。
     * @return 實體識別碼。
     */
    private fun newTablePresentationIds(server: MinecraftServer, before: Set<UUID>): Set<UUID> = newTablePresentations(server, before).map(TablePresentationEntity::getUUID).toSet()

    /**
     * 伺服器上觸發預覽之後才出現的一次性桌上表演實體識別碼。
     *
     * @param before 觸發預覽之前本 mod 的實體。
     * @return 實體識別碼。
     */
    private suspend fun AutotestContext.newTablePresentationIds(before: Set<UUID>): Set<UUID> = onServer { server -> newTablePresentationIds(server, before) }

    /**
     * 伺服器上本 mod 所有實體的位置。
     *
     * @return 實體識別碼對位置。
     */
    private suspend fun AutotestContext.modEntityPositions(): Map<UUID, Vec3> = onServer { server ->
        server.allLevels.flatMap { level ->
            level.allEntities.filter { BuiltInRegistries.ENTITY_TYPE.getKey(it.type).namespace == MinecraftModMetadata.MOD_ID }.map { it.uuid to it.position() }
        }.toMap()
    }

    /**
     * 一個要觸發的預覽。
     *
     * @property name 截圖與檢查使用的名稱。
     * @property command 不含開頭斜線的指令。
     * @property captureTicks 觸發後到截圖的遊戲刻數，對應想看的畫面。
     * @property seated 從坐在桌邊的眼睛高度截圖，用於直立的結算面板；否則從上方俯視，用於擺在桌上的牌。
     */
    private data class Presentation(val name: String, val command: String, val captureTicks: Int, val seated: Boolean = true)

    /** 依序觸發的預覽。 */
    private val PRESENTATIONS = listOf(
        Presentation(name = "win-tsumo", command = "mahjongcraft debug win tsumo", captureTicks = 50, seated = false),
        Presentation(name = "showcase-ron", command = "mahjongcraft debug showcase ron", captureTicks = 160, seated = false),
        Presentation(name = "win-settlement", command = "mahjongcraft debug win_settlement riichi tsumo", captureTicks = 160),
        // 排名落定的閃爍之後，名稱下方才展開每位玩家逐筆的收付，截在展開之後。
        Presentation(name = "win-settlement-ranking", command = "mahjongcraft debug win_settlement riichi tsumo", captureTicks = 300),
        Presentation(name = "win-settlement-pao", command = "mahjongcraft debug win_settlement riichi pao", captureTicks = 270),
        Presentation(name = "win-settlement-double-ron", command = "mahjongcraft debug win_settlement riichi ron 2", captureTicks = 470),
        Presentation(name = "win-settlement-sichuan-tsumo", command = "mahjongcraft debug win_settlement sichuan tsumo", captureTicks = 290),
        Presentation(name = "win-settlement-sichuan-ron", command = "mahjongcraft debug win_settlement sichuan ron", captureTicks = 290),
        // 中途胡牌只列分數變化，不展開明細。
        Presentation(name = "win-settlement-sichuan-continuing", command = "mahjongcraft debug win_settlement sichuan continuing", captureTicks = 25),
        Presentation(name = "win-settlement-sichuan-round-end-earlier", command = "mahjongcraft debug win_settlement sichuan round_end", captureTicks = 120),
        Presentation(name = "win-settlement-sichuan-round-end", command = "mahjongcraft debug win_settlement sichuan round_end", captureTicks = 390),
        Presentation(name = "win-settlement-sichuan-round-end-next-turn", command = "mahjongcraft debug win_settlement sichuan round_end", captureTicks = 450),
        Presentation(name = "exhaustive-draw", command = "mahjongcraft debug exhaustive_draw_settlement riichi [tenpai=2]", captureTicks = 210),
        Presentation(name = "exhaustive-draw-sichuan", command = "mahjongcraft debug exhaustive_draw_settlement sichuan", captureTicks = 210),
        Presentation(name = "match-settlement", command = "mahjongcraft debug match_settlement", captureTicks = 160),
    )
}

/** 檢查載入的複本時最多推進的刻數；複本與預覽一起到期，遠在這之前就會等到或失敗。 */
private const val RELOAD_MAX_HELD_TICKS = 20L * 60L
