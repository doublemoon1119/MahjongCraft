package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile

import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.HandOrderSample
import kotlin.uuid.Uuid

/**
 * 一幀擺放本人手牌時依據的資料，見 [ClientHandTileLayoutController.seatedHandFrame]。供自動測試以同一幀的排列、快照與擺放位置互相比對。
 *
 * @property tableId 本人所坐的桌子。
 * @property sample 擺放所用的排列與來源。
 * @property player 那一幀對局快照中的本人。
 * @property matchId 那一幀桌子的場次。
 * @property openingGeneration 那一幀對局快照的開局世代。
 * @property worldTime 那一幀的世界時間，包含部分 tick。
 */
@MahjongCraftInternalApi
data class SeatedHandFrame(
    val tableId: Uuid,
    val sample: HandOrderSample,
    val player: MahjongPlayerSnapshot,
    val matchId: Uuid,
    val openingGeneration: Long,
    val worldTime: Double,
)
