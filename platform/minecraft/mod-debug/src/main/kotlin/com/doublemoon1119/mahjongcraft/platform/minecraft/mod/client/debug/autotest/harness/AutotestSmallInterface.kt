package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.applyGuiSize
import net.minecraft.client.gui.navigation.ScreenRectangle

/** 畫面的高度少於幾個 GUI 單位。低於這個高度時資訊面板會縮小。 */
private const val SMALL_INTERFACE_HEIGHT = 300

/**
 * 以較大的介面大小執行 [action]，可用的空間和小視窗差不多。結束時恢復。
 *
 * @param action 要執行的檢查。
 * @return [action] 的結果。
 */
internal suspend fun <T> AutotestContext.withSmallInterface(action: suspend () -> T): T {
    val guiScale = client.options.guiScale().get()
    try {
        client.options.guiScale().set(client.window.height / SMALL_INTERFACE_HEIGHT + 1)
        client.applyGuiSize()
        return action()
    } finally {
        client.options.guiScale().set(guiScale)
        client.applyGuiSize()
    }
}

/** 每一個範圍都沒有與別的範圍重疊時為 true。 */
internal fun List<ScreenRectangle>.areSeparate(): Boolean = indices.all { first -> drop(first + 1).none { this[first].intersection(it) != null } }
