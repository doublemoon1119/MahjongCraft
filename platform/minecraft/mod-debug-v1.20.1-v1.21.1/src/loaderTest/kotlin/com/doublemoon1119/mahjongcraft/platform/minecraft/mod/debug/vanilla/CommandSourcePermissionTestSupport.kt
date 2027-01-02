package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import net.minecraft.commands.CommandSourceStack

/**
 * 寫入略過建構子的指令來源的操作等級。
 *
 * @param level 操作等級。
 */
fun CommandSourceStack.assignOperatorLevel(level: Int) {
    CommandSourceStack::class.java.getDeclaredField("permissionLevel").apply { isAccessible = true }.setInt(this, level)
}
