package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.PassingLane
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.uuid.Uuid

/**
 * 一張牌在一步之中的動作。
 *
 * @property tileId 牌的識別碼。
 * @property kind 動作種類。
 * @property fromRow 這一步開始時所在的那一排。[TileMotionKind.PLACE] 或 [TileMotionKind.DROP] 時為 null。
 * @property toRow 這一步結束時所在的那一排。
 * @property from 這一步開始時的位置。[TileMotionKind.PLACE] 或 [TileMotionKind.DROP] 時為 null。
 * @property to 這一步結束時的位置。
 * @property fromPose 這一步開始時的姿態。[TileMotionKind.PLACE] 或 [TileMotionKind.DROP] 時為 null。
 * @property toPose 這一步結束時的姿態。
 * @property passingLane [TileMotionKind.PASS] 沿著繞行的走道。其他動作為 null。
 * @property crossingLayer [TileMotionKind.ARC] 在同一排一起越過其他牌的牌之中的層數，見 [TableStepMotionPlanner.crossingLayers]。
 *   其他動作為 0。
 * @property rowTopCrossingLayer 落在同一排的 [TileMotionKind.ARC] 之中最上層的層數。大於 0 時這一排的
 *   [TileMotionKind.ARC] 與 [TileMotionKind.SLIDE] 依 [MahjongTileMotionTimings.ROW_ARC_STAGGER_TICKS] 說明的順序播放。
 * @property roomReadyTick 移入副露或移出區的 [TileMotionKind.FLIGHT] 落地的時間，相對這一步開始：等同一步留在原排的牌讓開位置才落地。
 *   沒有牌要讓位，或不是這種動作時為 0，依固定時長飛行。
 */
data class PlannedTileMotion(
    val tileId: Uuid,
    val kind: TileMotionKind,
    val fromRow: TileRowKey?,
    val toRow: TileRowKey,
    val from: MahjongTileWallPlacement?,
    val to: MahjongTileWallPlacement,
    val fromPose: TilePose?,
    val toPose: TilePose,
    val passingLane: PassingLane? = null,
    val crossingLayer: Int = 0,
    val rowTopCrossingLayer: Int = 0,
    val roomReadyTick: Int = 0,
)
