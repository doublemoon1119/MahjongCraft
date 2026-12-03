@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldCommandLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder

/** @return 沒有開啟存檔的 debug 指令查找，供只檢查指令樹結構的測試使用。 */
internal fun testDebugWorldCommands(): DebugWorldCommands = DebugWorldCommands(WorldCommandLookup(WorldRuntimeHolder()))
