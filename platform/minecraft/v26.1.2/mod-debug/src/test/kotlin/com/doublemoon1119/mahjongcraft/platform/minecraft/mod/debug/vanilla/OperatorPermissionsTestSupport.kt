package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import net.minecraft.server.permissions.LevelBasedPermissionSet
import net.minecraft.server.permissions.PermissionLevel
import net.minecraft.server.permissions.PermissionSet

/**
 * 建立測試用指令來源時，代表操作等級的權限。
 *
 * @param level 操作等級。
 * @return 這個版本的指令來源使用的權限。
 */
fun operatorPermissions(level: Int): PermissionSet = LevelBasedPermissionSet.forLevel(PermissionLevel.byId(level))
