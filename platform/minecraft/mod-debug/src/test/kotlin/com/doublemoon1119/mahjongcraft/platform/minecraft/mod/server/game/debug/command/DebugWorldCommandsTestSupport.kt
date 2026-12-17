package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldCommandLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands

/** @return 沒有開啟存檔的 debug 指令查找，供只檢查指令樹結構的測試使用。 */
internal fun <T> testDebugWorldCommands(): WorldCommands<T> = WorldCommandLookup(WorldRuntimeHolder()).select { error("No world is open in structure tests") }
