package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import net.minecraft.server.Services

/** @return 不連線、也沒有任何玩家名稱紀錄的伺服器外部服務。 */
internal fun emptyServerServices(): Services = WorldRuntimeTestSupport.allocate(Services::class.java)
