package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.ActiveDiceRolls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.TablePresentationSessionState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.restore.TablePropRestoration
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TablePropRestoreDebts
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresenter

/**
 * Minecraft 端呈現佇列清理的 session 呈現狀態：忙碌標記、開局呈現狀態與桌面物件的重擺債務。
 *
 * - 處置與致命拆除都清除忙碌標記與開局呈現狀態，每一項是一個單位，由佇列隔離失敗。
 * - 開局呈現狀態依序清除：正式開局的投擲改為無效（在丟棄開局控制之前，所以已擺出的骰子與點數面板之後會移除）、開局控制、
 *   呈現結果、桌中央預約。開發工具預覽的投擲由預覽自己的清除處理。
 * - 重擺債務只在處置時清除；致命拆除後保留，由修復在世界仍運作時重擺欠下的桌子。
 *
 * @property busyTracker 牌桌呈現的忙碌標記。
 * @property activeDiceRolls 仍有效的投擲。
 * @property openingControls 各場地的開局控制。
 * @property presentedTables 各桌最後一次呈現的結果。
 * @property tablePropPresenter 持有桌中央預約的桌面物件呈現。
 * @property restoreDebts 欠桌面物件重擺的桌子。
 * @property tableProps 修復時重擺欠重擺的桌子。
 */
class MinecraftTablePresentationSessionState(
    private val busyTracker: TablePresentationBusyTracker,
    private val activeDiceRolls: ActiveDiceRolls,
    private val openingControls: OpeningControls,
    private val presentedTables: PresentedTables,
    private val tablePropPresenter: TablePropPresenter,
    private val restoreDebts: TablePropRestoreDebts,
    private val tableProps: TablePropRestoration,
) : TablePresentationSessionState<MinecraftPresentationServerThread> {
    override fun clearSession(): List<Pair<String, () -> Unit>> = clearSteps() + ("clear table prop restore debts" to { restoreDebts.clear() })

    override fun fatalTeardown(): List<Pair<String, () -> Unit>> = clearSteps()

    override fun hasRepairDebt(): Boolean = restoreDebts.hasDebt()

    override fun repair(world: MinecraftPresentationServerThread) {
        tableProps.repairOwed(world.server)
    }

    /**
     * 清除忙碌標記與開局呈現狀態的各步驟。
     *
     * @return 依序執行的步驟與診斷名稱。
     */
    private fun clearSteps(): List<Pair<String, () -> Unit>> = listOf(
        "clear presentation busy state" to { busyTracker.clearAll() },
        "invalidate opening dice rolls" to { activeDiceRolls.invalidateFormal() },
        "clear opening controls" to { openingControls.clearAll() },
        "clear presented tables" to { presentedTables.clear() },
        "reset center reservations" to { tablePropPresenter.resetSession() },
    )
}
