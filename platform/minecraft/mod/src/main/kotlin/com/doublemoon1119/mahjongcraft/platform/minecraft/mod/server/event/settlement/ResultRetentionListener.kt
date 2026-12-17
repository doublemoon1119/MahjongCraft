package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDeliveryListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ResultMatchKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network.ResultNameDescriptors
import kotlin.uuid.Uuid

/**
 * 結果交付不再保留一場時移除它的名稱描述，並記錄較晚揭曉的局結算與送出失敗。
 *
 * @property names 各場的名稱描述。
 */
class ResultRetentionListener(private val names: ResultNameDescriptors) : ObserverResultDeliveryListener {
    /** 記錄終局收下後才揭曉的局結算與送出失敗。 */
    private val logger = mahjongCraftLogger(ResultRetentionListener::class)

    override fun matchRetired(venueId: Uuid, loadGeneration: Long, matchId: Uuid) {
        names.forget(venueId, ResultMatchKey(loadGeneration, matchId))
    }

    override fun lateRoundRevealed(venueId: Uuid, matchId: Uuid) {
        logger.debug("A round result was revealed after its match result; connections past the match result skip it: venueId={} matchId={}", venueId, matchId)
    }

    override fun deliveryFailed(venueId: Uuid, observerId: Uuid, failure: Throwable) {
        logger.error("Failed to send a result; it will be retried: venueId={} observerId={}", venueId, observerId, failure)
    }
}
