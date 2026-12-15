@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.SeatedHandFrame
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [HandTileRenderProbe]，依登記順序通知。沒有登記時什麼都不做。 */
class HandTileRenderProbes : HandTileRenderProbe {
    /** 依登記順序通知的探針。 */
    private val probes = CopyOnWriteArrayList<HandTileRenderProbe>()

    /** 是否有登記的探針。沒有時呼叫端可以略過準備通知的內容。 */
    val active: Boolean
        get() = probes.isNotEmpty()

    /**
     * 登記一個探針。
     *
     * @param probe 要登記的探針。
     */
    fun register(probe: HandTileRenderProbe) {
        probes += probe
    }

    /**
     * 移除一個探針。
     *
     * @param probe 要移除的探針。
     */
    fun unregister(probe: HandTileRenderProbe) {
        probes -= probe
    }

    override fun layoutSampled(layoutFrame: Long, seated: SeatedHandFrame?) = probes.forEach { it.layoutSampled(layoutFrame, seated) }

    override fun handOrderResetApplied(layoutFrame: Long, tableId: Uuid, matchId: Uuid, openingGeneration: Long) = probes.forEach { it.handOrderResetApplied(layoutFrame, tableId, matchId, openingGeneration) }

    override fun tileSubmitted(layoutFrame: Long, entityId: UUID, handLayoutOverride: Boolean, animating: Boolean, shadowPass: Boolean) = probes.forEach { it.tileSubmitted(layoutFrame, entityId, handLayoutOverride, animating, shadowPass) }
}
