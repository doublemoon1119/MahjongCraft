package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.selectPacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.ensureGameRunning
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match.waitUntilTableIdle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.BuiltInResourcePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ResourcePackSelection
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

/** 桌面中央的局況面板在預設外觀與木質主題下的截圖，中央沒有牌，直接顯示文字。 */
internal object AutotestTableStatusThemeStep : AutotestStep {
    override val id: String = "table-status-theme"

    override val requires: Set<String> = setOf(AutotestStepIds.TABLE)

    /** 重新載入資源時遊戲會暫停，不能在加速中進行。 */
    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    override suspend fun run(context: AutotestContext) {
        if (!context.check("A game is ready", context.ensureGameRunning())) return
        val packs = context.client.resourcePackRepository
        val selected = packs.selectedIds.toList()
        val title = BuiltInResourcePack.WOODEN.title.string
        val theme = GlobalContext.get().get<ResourcePackSelection>().themes().find { it.title.string == title }
        if (!context.check("The built-in theme is listed", theme != null) || theme == null) return
        if (!context.loadMidgame()) return
        context.shootTableStatus("default")
        try {
            if (!context.selectPacks(selected + theme.id)) return
            if (!context.loadMidgame()) return
            context.shootTableStatus("wooden")
        } finally {
            withContext(NonCancellable) { context.selectPacks(selected) }
        }
    }

    /** 載入牌局中段的情境，等演出結束。 */
    private suspend fun AutotestContext.loadMidgame(): Boolean {
        val feedback = runCommand("mahjongcraft debug scenario load $SCENARIO_ID")
        // 指令只排程載入，結果之後才以回饋送回。
        val answered = waitUntil { feedback.answered }
        if (!check("The midgame scenario loads", answered && feedback.succeeded, feedback.failures.joinToString())) return false
        client.setScreen(null)
        return check("The midgame scenario presentation finishes", waitUntilTableIdle())
    }

    /** 牌局中段的情境。 */
    private const val SCENARIO_ID = "mahjongcraft:riichi/debug/showcase_midgame"
}
