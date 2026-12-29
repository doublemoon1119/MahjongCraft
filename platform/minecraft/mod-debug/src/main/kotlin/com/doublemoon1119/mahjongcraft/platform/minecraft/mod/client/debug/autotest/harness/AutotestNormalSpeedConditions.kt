package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugDecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugFastCountdown
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import net.minecraft.server.MinecraftServer
import kotlin.uuid.toJavaUuid

/**
 * 是否有在線的玩家（本機玩家或測試加入的機器人）正在倒數決策時間，而且倒數不能加速。在伺服器執行緒呼叫。
 *
 * - 決策時間以伺服器的刻計算，加速時倒數也跟著變快，測試可能來不及選；所以倒數期間伺服器照原本的速度跑，見 [AutotestClientRunner]。
 * - 場地的逾時被擋住（見 [DebugDecisionTimeoutHold]）時，倒數用完也不會代打，不算在內。
 * - 測試宣告這個決策的倒數可以加速（見 [DebugFastCountdown]）時不算在內。
 * - AI 玩家不在線上，不算在內。
 *
 * @param server 伺服器。
 * @param services 這次存檔的服務。
 * @return 有在線玩家正在倒數而且不能加速時為 true。
 */
internal fun hasOnlinePlayerCountdown(server: MinecraftServer, services: WorldEntryServices): Boolean {
    val debug = AutotestWorldServices.debug(server)
    return services.decisionTimerManager.samples.value.venues.any { (venueId, venue) ->
        !debug.decisionTimeoutHold.holds(venueId) &&
            venue.timers.any { (playerId, timer) ->
                !debug.fastCountdown.allows(venueId, timer.decision) && server.playerList.getPlayer(playerId.toJavaUuid()) != null
            }
    }
}
