package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import net.minecraft.server.level.ServerLevel
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [InitialDealProbe]，依登記順序通知。沒有登記時什麼都不做。 */
class InitialDealProbes : InitialDealProbe {
    /** 依登記順序通知的探針。 */
    private val probes = CopyOnWriteArrayList<InitialDealProbe>()

    /**
     * 登記一個探針。
     *
     * @param probe 要登記的探針。
     */
    fun register(probe: InitialDealProbe) {
        probes += probe
    }

    override fun beforeTileSpawn(world: ServerLevel, tableId: Uuid, matchId: Uuid, tileId: Uuid, placement: MahjongTileWallPlacement) = probes.forEach {
        it.beforeTileSpawn(world, tableId, matchId, tileId, placement)
    }
}
