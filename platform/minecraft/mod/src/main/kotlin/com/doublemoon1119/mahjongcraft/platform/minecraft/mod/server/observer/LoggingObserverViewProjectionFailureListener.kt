package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewProjectionFailureListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 把降級的觀察者投影記進日誌。
 *
 * 同一場對局每次狀態改變都會重新投影，因此每張桌子的每一場只在第一次失敗時記成 warn，之後記成 debug。
 */
class LoggingObserverViewProjectionFailureListener : ObserverViewProjectionFailureListener {
    /** 投影失敗的專用 logger。 */
    private val logger = mahjongCraftLogger(LoggingObserverViewProjectionFailureListener::class)

    /** 已記成 warn 的桌子與場次。 */
    private val reported = ConcurrentHashMap.newKeySet<Pair<Uuid, Uuid>>()

    override fun onDegradedProjection(game: Game, observerId: Uuid, failure: Throwable) {
        if (reported.add(game.id to game.matchId)) {
            logger.warn("Rule code failed while projecting game {} for observer {}; sending a reduced view", game.id, observerId, failure)
        } else {
            logger.debug("Rule code failed again while projecting game {} for observer {}", game.id, observerId, failure)
        }
    }
}
