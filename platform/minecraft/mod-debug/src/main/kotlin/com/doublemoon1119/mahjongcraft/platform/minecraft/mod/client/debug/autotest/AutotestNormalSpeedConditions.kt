@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.DiceRollPresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.MahjongDiceEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.TablePresentationEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import net.minecraft.server.MinecraftServer
import kotlin.uuid.toJavaUuid

/**
 * 世界中是否還有到了時間就自己消失的演出物件，例如結算面板、和牌特效、語音、骰子與點數面板。在伺服器執行緒呼叫。
 *
 * - 加速時這些物件可能在用戶端看到之前就消失，所以有這些物件時伺服器照原本的速度跑，見 [AutotestClientRunner]。
 * - 只算所在位置有在跑實體的物件：沒在跑的物件不會自己消失，留著也不影響。
 * - 骰子只算牌局的骰子，以及還在滾的自由骰子；玩家放著不動的自由骰子不會消失。
 *
 * @param server 伺服器。
 * @return 還有這類物件時為 true。
 */
internal fun hasTimedPresentations(server: MinecraftServer): Boolean = server.allLevels.any { level ->
    level.allEntities.any { entity ->
        val timed = when (entity) {
            is TablePresentationEntity, is DiceRollPresentationEntity -> true
            is MahjongDiceEntity -> entity.managedByGame || entity.isAnimating
            else -> false
        }
        timed && level.isPositionEntityTicking(entity.blockPosition())
    }
}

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
