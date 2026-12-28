package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command

import net.minecraft.commands.CommandSourceStack
import net.minecraft.server.level.ServerPlayer

/** 指令成功的回傳值。 */
internal const val COMMAND_SUCCESS: Int = 1

/** 指令失敗的回傳值。 */
internal const val COMMAND_FAILURE: Int = 0

/** 管理功能需要的原版權限等級。 */
internal const val ADMIN_PERMISSION_LEVEL: Int = 2

/**
 * 以執行指令的玩家執行操作。
 *
 * @param source 指令來源。
 * @param action 以該玩家執行的操作。
 * @return 來源是玩家時為 [COMMAND_SUCCESS]。來源不是玩家時不執行，為 [COMMAND_FAILURE]，例如主控台。
 */
internal fun withPlayer(source: CommandSourceStack, action: (ServerPlayer) -> Unit): Int {
    val player = source.player ?: return COMMAND_FAILURE
    action(player)
    return COMMAND_SUCCESS
}
