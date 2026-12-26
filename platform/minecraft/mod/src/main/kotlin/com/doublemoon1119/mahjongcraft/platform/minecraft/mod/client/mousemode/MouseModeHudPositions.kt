package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud.MouseModeHudLayoutConfig

/**
 * 滑鼠模式各個 HUD 目前的位置。拖動期間使用還沒保存的位置，放開才寫入個人設定。
 *
 * @property configStore 個人設定。
 */
class MouseModeHudPositions(private val configStore: MahjongClientConfigStore) {
    /** 正在拖動、還沒保存的位置。沒有在拖動時為 null。 */
    private var dragged: MouseModeHudLayoutConfig? = null

    /** 目前的位置。 */
    val current: MouseModeHudLayoutConfig get() = dragged ?: configStore.current.hudLayout.mouseMode

    /**
     * 拖動期間暫時使用新的位置。
     *
     * @param positions 新的位置。
     */
    fun preview(positions: MouseModeHudLayoutConfig) {
        dragged = positions
    }

    /** 放開後保存拖動的結果。沒有在拖動時沒有作用。 */
    fun saveDragged() {
        dragged?.let(::save)
    }

    /** 放棄拖動，回到保存的位置。沒有在拖動時沒有作用。 */
    fun cancelDragged() {
        dragged = null
    }

    /**
     * 保存新的位置。沒有改變時不寫檔。
     *
     * @param positions 新的位置。
     */
    fun save(positions: MouseModeHudLayoutConfig) {
        dragged = null
        val config = configStore.current
        if (config.hudLayout.mouseMode != positions) configStore.save(config.copy(hudLayout = config.hudLayout.copy(mouseMode = positions)))
    }
}
