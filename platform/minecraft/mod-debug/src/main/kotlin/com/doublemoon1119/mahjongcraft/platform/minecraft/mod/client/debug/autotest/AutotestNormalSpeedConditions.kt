@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import net.minecraft.server.MinecraftServer
import kotlin.uuid.toJavaUuid

/**
 * 是否有在線的玩家（本機玩家或測試加入的機器人）正在倒數決策時間。在伺服器執行緒呼叫。
 *
 * 決策時間以伺服器的刻計算，加速時倒數也跟著變快，測試可能來不及選；所以倒數期間伺服器照原本的速度跑，見 [AutotestClientRunner]。
 * AI 玩家不在線上，不算在內。
 *
 * @param server 伺服器。
 * @param services 這次存檔的服務。
 * @return 有在線玩家正在倒數時為 true。
 */
internal fun hasOnlinePlayerCountdown(server: MinecraftServer, services: WorldEntryServices): Boolean = services.decisionTimerManager.getAllStatuses().values.any { statuses ->
    statuses.keys.any { playerId -> server.playerList.getPlayer(playerId.toJavaUuid()) != null }
}
