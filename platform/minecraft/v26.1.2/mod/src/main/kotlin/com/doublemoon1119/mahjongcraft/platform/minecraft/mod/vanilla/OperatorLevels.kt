package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.permissions.Permission
import net.minecraft.server.permissions.PermissionLevel

/**
 * 指令來源是否至少具有指定的管理員等級。
 *
 * @param level 原版的管理員等級，1 到 4。
 * @return 具有時為 true。
 */
fun CommandSourceStack.hasOperatorLevel(level: Int): Boolean = permissions().hasPermission(Permission.HasCommandLevel(PermissionLevel.byId(level)))

/**
 * 玩家是否至少具有指定的管理員等級。
 *
 * @param level 原版的管理員等級，1 到 4。
 * @return 具有時為 true。
 */
fun ServerPlayer.hasOperatorLevel(level: Int): Boolean = permissions().hasPermission(Permission.HasCommandLevel(PermissionLevel.byId(level)))
