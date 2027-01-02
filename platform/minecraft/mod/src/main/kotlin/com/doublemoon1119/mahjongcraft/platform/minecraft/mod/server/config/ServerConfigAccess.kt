package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.ADMIN_PERMISSION_LEVEL
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.hasOperatorLevel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.ownsSingleplayerWorld
import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.level.ServerPlayer

/**
 * 指令來源是否可以查看與調整伺服器設定：具有管理權限，或是單人世界的擁有者。
 *
 * 單人世界沒有開啟作弊時擁有者沒有管理權限，因此另外判斷。
 *
 * @receiver 指令來源。
 * @return 可以使用時為 true。
 */
internal fun CommandSourceStack.canManageServerConfig(): Boolean = hasOperatorLevel(ADMIN_PERMISSION_LEVEL) || (entity as? ServerPlayer)?.ownsSingleplayerWorld == true

/**
 * 玩家是否可以查看與調整伺服器設定，條件與指令相同。
 *
 * @receiver 玩家。
 * @return 可以使用時為 true。
 */
internal fun ServerPlayer.canManageServerConfig(): Boolean = hasOperatorLevel(ADMIN_PERMISSION_LEVEL) || ownsSingleplayerWorld
