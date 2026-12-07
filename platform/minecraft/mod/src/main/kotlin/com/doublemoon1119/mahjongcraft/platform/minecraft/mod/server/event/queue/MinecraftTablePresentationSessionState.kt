package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ServerThreadGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TableOpeningPresentationOperationTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker

/**
 * Minecraft 端呈現佇列清理的 session 呈現狀態：忙碌標記、開局操作與開局暫存資料。
 *
 * - 處置與致命拆除都清除這三項，每一項是一個單位，由佇列隔離失敗。
 * - 目前沒有桌面物件的重擺債務。
 *
 * @property busyTracker 牌桌呈現的忙碌標記。
 * @property openingOperations 開局呈現的進行中操作。
 * @property publisher 持有開局暫存資料的呈現發布器。
 */
class MinecraftTablePresentationSessionState(
    private val busyTracker: TablePresentationBusyTracker,
    private val openingOperations: TableOpeningPresentationOperationTracker,
    private val publisher: ServerThreadGamePresentationPublisher,
) : TablePresentationSessionState {
    override fun clearSession(): List<Pair<String, () -> Unit>> = clearSteps()

    override fun fatalTeardown(): List<Pair<String, () -> Unit>> = clearSteps()

    override fun hasRepairDebt(): Boolean = false

    override fun repair() = Unit

    /**
     * 清除 session 呈現狀態的各步驟。
     *
     * @return 依序執行的步驟與診斷名稱。
     */
    private fun clearSteps(): List<Pair<String, () -> Unit>> = listOf(
        "clear presentation busy state" to { busyTracker.clearAll() },
        "clear opening presentation operations" to { openingOperations.clearAll() },
        "clear opening presentation state" to { publisher.clearOpeningSession() },
    )
}
