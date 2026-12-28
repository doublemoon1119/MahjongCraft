package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.liftedAlongFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.raisedAlongFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.tilted
import kotlin.uuid.Uuid

/**
 * 讓一家立著的手牌往後傾斜並整排移動，摸牌、打牌與鳴牌的途中保持連續。
 *
 * - 攤開、打出或鳴出的牌從當下的樣子漸漸回到共用的呈現。
 * - 摸到的牌出現時已經在手牌旁邊的位置上方，短短地落下。
 * - 理牌與落下時沿著往後傾斜的牌面移動，不會往鏡頭靠近。
 */
class HandPoseMotion {
    /**
     * 這一刻的手牌。
     *
     * @property standingIds 立在手上的牌，包含剛摸到的牌。
     * @property unseenIds [standingIds] 之中還看不到的牌。
     * @property laidIds 已經鳴出或移出手牌的牌。
     * @property restingY 手牌停好時的高度。沒有立牌時為 null。
     */
    data class Hand(
        val standingIds: Set<Uuid>,
        val unseenIds: Set<Uuid>,
        val laidIds: Set<Uuid>,
        val restingY: Double?,
    )

    /**
     * 一張牌在共用的呈現中這一刻的樣子。
     *
     * @property transform 位置與姿態。
     * @property size 牌的大小。
     */
    data class ShownTile(val transform: TileDisplayTransform, val size: MahjongTileSize)

    /** 哪些牌跟著手牌傾斜與移動。摸牌與出牌時逐漸加入與離開。 */
    private val membership = TileGroupMembership()

    /** 剛摸到、還沒落在手牌旁邊的牌。 */
    private val landingIds = mutableSetOf<Uuid>()

    /** 每張立牌最後一次在手牌中的位置，鳴出的牌從這裡離開。 */
    private val positions = mutableMapOf<Uuid, DiceAnimationVector>()

    /** 清除暫存，下一次的手牌直接完全跟著移動。 */
    fun clear() {
        membership.clear()
        landingIds.clear()
        positions.clear()
    }

    /**
     * 更新到指定的時間，計算跟著手牌移動的牌要畫在哪裡。
     *
     * @param hand 這一刻的手牌。
     * @param time 以 tick 為單位的時間，可以有小數。
     * @param tilt 手牌往後傾斜的角度。
     * @param offset 整排手牌移動多少。
     * @param shownOf 一張牌在共用的呈現中這一刻的樣子。看不到時為 null。
     * @return 跟著手牌移動的牌，包含正在離開手牌的。看不到的牌不列入。
     */
    fun pose(hand: Hand, time: Double, tilt: Float, offset: DiceAnimationVector, shownOf: (Uuid) -> ShownTile?): Map<Uuid, TileDisplayTransform> {
        membership.update(hand.standingIds, time, hand.unseenIds)
        landingIds += hand.unseenIds
        landingIds.retainAll(hand.standingIds)
        positions.keys.retainAll(membership.tileIds)
        return membership.tileIds.mapNotNull { tileId ->
            val tile = shownOf(tileId) ?: return@mapNotNull null
            tileId to poseTile(tileId, tile, hand, tilt, offset)
        }.toMap()
    }

    /**
     * 一張牌要畫在哪裡。
     *
     * @param tileId 牌的識別碼。
     * @param tile 牌在共用的呈現中的樣子。
     * @param hand 這一刻的手牌。
     * @param tilt 手牌往後傾斜的角度。
     * @param offset 整排手牌移動多少。
     * @return 位置與姿態。
     */
    private fun poseTile(tileId: Uuid, tile: ShownTile, hand: Hand, tilt: Float, offset: DiceAnimationVector): TileDisplayTransform {
        val shown = tile.transform
        val restingY = hand.restingY
        val standing = tileId in hand.standingIds
        if (standing) positions[tileId] = shown.position
        if (tileId !in hand.unseenIds && restingY != null && shown.position.y - restingY < RESTING_TOLERANCE) landingIds -= tileId
        val departedTicks = if (standing || tileId !in hand.laidIds) null else membership.departedTicks(tileId)
        // 鳴出的牌升起時仍留在手牌原本的位置，往副露移動時才離開。
        val weight = if (departedTicks == null) membership.weightOf(tileId) else membership.departureWeightOf(tileId) * (1 - HandDeparturePath.travel(departedTicks))
        val moving = when {
            departedTicks != null -> departing(shown, positions[tileId], departedTicks, tilt, tile.size)
            restingY == null -> shown
            else -> shown.landing(tileId, restingY).liftedAlongFace(restingY = restingY, degrees = tilt.toDouble(), weight = weight)
        }
        return moving.tilted((tilt * weight).toFloat()).let {
            val position = DiceAnimationVector(
                x = it.position.x + offset.x * weight,
                y = it.position.y + offset.y * weight,
                z = it.position.z + offset.z * weight,
            )
            it.copy(position = position)
        }
    }

    /**
     * 摸到的牌落下時離手牌多高。手牌移到鏡頭前面時，沿用桌上的高度會從很遠的地方落下。
     *
     * @receiver 共用的路徑在這一刻的位置。
     * @param tileId 牌的識別碼。
     * @param restingY 手牌停好時的高度。
     * @return 這一刻的位置。不是正在落下的牌時不變。
     */
    private fun TileDisplayTransform.landing(tileId: Uuid, restingY: Double): TileDisplayTransform = if (tileId in landingIds) copy(position = position.copy(y = restingY + (position.y - restingY) * LANDING_HEIGHT_RATIO)) else this

    /**
     * 鳴出的牌先升到手牌上方再移到副露，見 [HandDeparturePath]。
     *
     * @param shown 共用的路徑在這一刻的位置。
     * @param start 離開手牌之前的位置。不知道時為 null。
     * @param ticks 離開手牌多久。
     * @param tilt 手牌往後傾斜的角度。
     * @param size 牌的大小。
     * @return 這一刻的位置。
     */
    private fun departing(shown: TileDisplayTransform, start: DiceAnimationVector?, ticks: Double, tilt: Float, size: MahjongTileSize): TileDisplayTransform {
        val from = start ?: return shown
        val travel = HandDeparturePath.travel(ticks)
        val position = DiceAnimationVector(
            x = from.x + (shown.position.x - from.x) * travel,
            y = from.y + (shown.position.y - from.y) * travel,
            z = from.z + (shown.position.z - from.z) * travel,
        )
        return shown.copy(position = position).raisedAlongFace(tilt.toDouble(), HandDeparturePath.lift(ticks) * HandDeparturePath.LIFT_RATIO * size.height)
    }

    private companion object {
        /** 摸到的牌落下時，離手牌的高度是桌上共用高度的幾倍，約為 0.8 個牌高。 */
        const val LANDING_HEIGHT_RATIO: Double = 0.3

        /** 離手牌停好的高度小於這個距離時，視為已經落下。 */
        const val RESTING_TOLERANCE: Double = 1e-4
    }
}
