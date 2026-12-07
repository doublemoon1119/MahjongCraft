package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ServerThreadGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePropRestoreDebts

/**
 * Minecraft 端呈現佇列清理的 session 呈現狀態：忙碌標記、開局呈現狀態與桌面物件的重擺債務。
 *
 * - 處置與致命拆除都清除忙碌標記與開局呈現狀態，每一項是一個單位，由佇列隔離失敗。
 * - 重擺債務只在處置時清除；致命拆除後保留，由修復在世界仍運作時重擺欠下的桌子。
 *
 * @property busyTracker 牌桌呈現的忙碌標記。
 * @property restoreDebts 欠桌面物件重擺的桌子。
 * @property publisher 持有開局控制與呈現結果的呈現發布器。延後取得：發布器經呈現佇列間接依賴這份狀態。
 */
class MinecraftTablePresentationSessionState(
    private val busyTracker: TablePresentationBusyTracker,
    private val restoreDebts: TablePropRestoreDebts,
    private val publisher: Lazy<ServerThreadGamePresentationPublisher>,
) : TablePresentationSessionState {
    override fun clearSession(): List<Pair<String, () -> Unit>> = clearSteps() + ("clear table prop restore debts" to { restoreDebts.clear() })

    override fun fatalTeardown(): List<Pair<String, () -> Unit>> = clearSteps()

    override fun hasRepairDebt(): Boolean = restoreDebts.hasDebt()

    override fun repair() {
        publisher.value.repairTableProps()
    }

    /**
     * 清除忙碌標記與開局呈現狀態的各步驟。
     *
     * @return 依序執行的步驟與診斷名稱。
     */
    private fun clearSteps(): List<Pair<String, () -> Unit>> = listOf(
        "clear presentation busy state" to { busyTracker.clearAll() },
        "clear opening presentation state" to { publisher.value.clearOpeningSession() },
    )
}
