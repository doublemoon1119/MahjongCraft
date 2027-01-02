package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.background.drawButtonImage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.MahjongButton
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * 房間頁籤旁的排除名單入口，使用一般按鈕底與屏障圖示。
 *
 * @param x 按鈕左界。
 * @param y 按鈕上界。
 * @property count 房主目前可讀的排除人數。
 * @param open 開啟名單畫面，不直接解除任何排除。
 */
internal class RoomExcludedParticipantsButton(
    x: Int,
    y: Int,
    private val count: () -> Int,
    open: () -> Unit,
) : MahjongButton(x, y, 20, 20, Component.translatable(MinecraftRoomScreenKeys.EXCLUDED_PARTICIPANTS), { open() }, DEFAULT_NARRATION) {
    /** 原版圖示只建立一次，不在每一幀建立 ItemStack。 */
    private val icon = ItemStack(Items.BARRIER)

    override fun renderContents(context: GuiCanvas, mouseX: Int, mouseY: Int, delta: Float) {
        val label = Component.translatable(MinecraftRoomScreenKeys.EXCLUDED_COUNT, count())
        setTooltip(Tooltip.create(label))
        setMessage(Component.empty())
        try {
            if (!context.drawButtonImage(button = this, alpha = alpha)) super.renderContents(context, mouseX, mouseY, delta)
        } finally {
            setMessage(label)
        }
        context.renderItem(icon, x + 2, y + 2)
    }
}
