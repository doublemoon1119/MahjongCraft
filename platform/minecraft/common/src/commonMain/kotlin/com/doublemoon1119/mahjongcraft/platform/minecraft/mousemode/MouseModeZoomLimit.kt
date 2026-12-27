package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUpRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.uuid.Uuid

/**
 * 滑鼠模式最多能放大到多少。
 *
 * 手牌在畫面上的大小固定，所以放大牌桌時鏡頭與桌緣的距離變短，與手牌的距離不變。再放大時手牌會比桌緣遠，下緣沉到桌面下。
 * 手牌越寬、畫面越窄時手牌離鏡頭越遠，能放大的就越少。
 */
object MouseModeZoomLimit {
    /** 逼近的次數，誤差遠小於百分之一。 */
    private const val SEARCH_STEPS: Int = 12

    /**
     * 手牌不會沉到桌面下的最大放大倍率。
     *
     * @param aspect 畫面寬度除以高度。
     * @param pitchDegrees 往下看的角度。
     * @param tiltDegrees 手牌往後傾斜的角度。
     * @param handWidth 整排手牌的寬度，包含摸牌的位置。
     * @param tileSize 一張牌的大小。
     * @return 放大倍率，不小於預設的倍率，也不超過 [TableCameraView.ZOOM_RANGE]。
     */
    fun of(aspect: Double, pitchDegrees: Double, tiltDegrees: Double, handWidth: Double, tileSize: MahjongTileSize): Double {
        val seat = MouseModeSeat(tableId = Uuid.NIL, seatIndex = 0, centerX = 0.0, tabletopY = 0.0, centerZ = 0.0, yaw = 0.0)
        val (handX, handZ) = seat.handCenter
        val row = HandCloseUpRow(
            foot = DiceAnimationVector(handX, seat.tabletopY, handZ),
            seatYaw = seat.yaw,
            tiltDegrees = tiltDegrees,
            width = handWidth,
            standingReach = 0.0,
            drawnReach = 0.0,
            rightReach = 0.0,
            tileSize = tileSize,
        )

        /** 指定倍率的鏡頭。 */
        fun shot(zoom: Double) = TableCameraFraming.of(TableCameraView(aspect = aspect, pitchDegrees = pitchDegrees, zoom = zoom))
            .shot(seat.centerX, seat.tabletopY, seat.centerZ, seat.yaw)
        val normalShot = shot(TableCameraView.DEFAULT_ZOOM)

        /** 手牌留在桌上時最低的邊剛好碰到桌面，往下移就會沉下去。 */
        fun sinks(zoom: Double): Boolean = HandCloseUp.of(
            shot = shot(zoom),
            normalShot = normalShot,
            row = row,
            baseline = seat.handBaseline,
            obstacles = emptyList(),
            aspect = aspect,
        ).offset.y < 0.0

        var clear = TableCameraView.DEFAULT_ZOOM
        var limit = TableCameraView.ZOOM_RANGE.endInclusive
        if (!sinks(limit)) return limit
        repeat(SEARCH_STEPS) {
            val middle = (clear + limit) / 2
            if (sinks(middle)) limit = middle else clear = middle
        }
        return clear
    }
}
