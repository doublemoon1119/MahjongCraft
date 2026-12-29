package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUpRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraOrbit
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController.HandSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import net.minecraft.world.phys.AABB

/**
 * 從這個座位看整張牌桌的鏡頭。
 *
 * @receiver 座位。
 * @param view 畫面比例、往下看的角度與放大倍率。
 * @param orbit 自己轉動過的鏡頭。正對著這個座位時為 null。
 * @return 沒有東西擋住時的鏡頭。
 */
internal fun MouseModeSeat.tableShot(view: TableCameraView, orbit: TableCameraOrbit? = null): CameraShot = TableCameraFraming.of(view = view, orbit = orbit).shot(centerX, tabletopY, centerZ, orbit?.yawDegrees ?: yaw)

/**
 * 這個座位的手牌要移到鏡頭前面的哪裡。
 *
 * @receiver 座位。
 * @param shot 鏡頭要停的位置。
 * @param aspect 畫面寬度除以高度。
 * @param pitchDegrees 鏡頭往下看的角度。
 * @param tiltDegrees 手牌往後傾斜的角度。
 * @param hand 手牌佔的大小。
 * @param shift 整排立牌的中間離 [MouseModeSeat.handCenter] 多遠。
 * @param laidTiles 平放在桌上的副露等牌的世界範圍，手牌不會蓋住它們。
 * @return 手牌的位置。
 */
internal fun MouseModeSeat.handCloseUp(
    shot: CameraShot,
    aspect: Double,
    pitchDegrees: Double,
    tiltDegrees: Double,
    hand: HandSize,
    shift: Double,
    laidTiles: List<AABB>,
): HandCloseUp {
    val (x, z) = handCenterAt(shift)
    return HandCloseUp.of(
        shot = shot,
        normalShot = tableShot(TableCameraView(aspect = aspect, pitchDegrees = pitchDegrees, zoom = TableCameraView.DEFAULT_ZOOM)),
        row = HandCloseUpRow(
            foot = DiceAnimationVector(x, tabletopY, z),
            seatYaw = yaw,
            tiltDegrees = tiltDegrees,
            width = hand.width,
            standingReach = hand.standingReach,
            drawnReach = hand.drawnReach,
            rightReach = hand.rightReach,
            tileSize = hand.tileSize,
        ),
        baseline = handBaseline,
        obstacles = laidTiles.mapNotNull { shot.obstacleOf(it, aspect) },
        aspect = aspect,
    )
}

/**
 * 一張平放的牌在畫面上的範圍。
 *
 * @receiver 鏡頭要停的位置。
 * @param box 牌的世界範圍。
 * @param aspect 畫面寬度除以高度。
 * @return 畫面上的範圍。有一部分在鏡頭後方時為 null。
 */
private fun CameraShot.obstacleOf(box: AABB, aspect: Double): HandCloseUp.Obstacle? {
    val corners = listOf(box.minX, box.maxX).flatMap { x -> listOf(box.minZ, box.maxZ).map { z -> x to z } }
        .flatMap { (x, z) -> listOf(box.minY, box.maxY).map { y -> screenPosition(x, y, z, aspect) ?: return null } }
    return HandCloseUp.Obstacle(left = corners.minOf { it.first }, bottom = corners.minOf { it.second })
}
