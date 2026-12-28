package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUpRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraOrbit
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController.HandSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeZoomLimit
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.time.Duration

/**
 * 牌譜回放選某一家的視角時使用的鏡頭，與滑鼠模式旁觀時相同。
 *
 * - 遠近與往下看的角度一開始使用玩家的滑鼠模式設定，在回放中調整後不會改變那份設定。
 * - 拖曳後不再正對那一家，可以從任何方向看，直到 [straighten]。
 *
 * @property settings 玩家的滑鼠模式設定。
 */
internal class HistoryReplaySeatCamera(private val settings: () -> MouseModeConfig) {
    /** 想要的放大倍率，顯示時不超過手牌不會沉到桌面下的最大倍率。 */
    private var zoom = settings().zoomPercent / PERCENT

    /** 正對著一家時往下看的角度。 */
    private var pitch = settings().pitchDegrees.toDouble()

    /** 自己轉動過的鏡頭。正對著一家時為 null。 */
    var orbit: TableCameraOrbit? = null
        private set

    /** 鏡頭的移動。 */
    private val motion = TableCameraMotion()

    /** 鏡頭要停在哪裡。不在某一家的視角時為 null。 */
    private var target: CameraShot? = null

    /** 這一刻的鏡頭。不在某一家的視角時為 null。 */
    var shot: CameraShot? = null
        private set

    /** 這一幀移到鏡頭前面的手牌停下時在畫面上的範圍，包含摸牌的位置。沒有移動手牌時為 null。 */
    var handArea: HandArea? = null
        private set

    /** 上一次算出的最大放大倍率與它的條件。 */
    private var limit: Pair<LimitKey, Double>? = null

    /** 鏡頭是否已經停下。 */
    val settled: Boolean
        get() {
            val goal = target ?: return true
            val now = shot ?: return false
            return listOf(now.pose.x - goal.pose.x, now.pose.y - goal.pose.y, now.pose.z - goal.pose.z, now.fovDegrees - goal.fovDegrees).all { abs(it) < SETTLED_DISTANCE }
        }

    /** 回到正對著一家。 */
    fun straighten() {
        orbit = null
    }

    /** 離開某一家的視角。下一次選一家時直接從那一家的鏡頭開始。 */
    fun leave() {
        orbit = null
        target = null
        shot = null
        handArea = null
        motion.cut()
    }

    /**
     * 拖曳轉動鏡頭。
     *
     * @param seatYaw 正在看的那一家面向桌子中心的角度，從正對著它的方向開始轉。
     * @param right 往右拖曳的 GUI 像素。
     * @param down 往下拖曳的 GUI 像素。
     */
    fun turnBy(seatYaw: Double, right: Double, down: Double) {
        orbit = (orbit ?: TableCameraOrbit(yawDegrees = seatYaw, pitchDegrees = pitch)).dragged(right, down)
    }

    /**
     * 放大或縮小。
     *
     * @param amount 捲動量，往上為正、放大。
     */
    fun zoomBy(amount: Double) {
        val maximum = limit?.second ?: TableCameraView.ZOOM_RANGE.endInclusive
        val shown = min(zoom, maximum)
        // 已經放到最大時維持想要的倍率，換成較窄的手牌時才會跟著放大。
        if (amount > 0 && shown >= maximum) return
        zoom = (shown * ZOOM_STEP.pow(amount)).coerceIn(TableCameraView.ZOOM_RANGE.start, maximum)
    }

    /**
     * 改變往下看的角度，轉一格一度。
     *
     * @param amount 捲動量，往上為正、從更高的地方往下看。
     */
    fun tiltBy(amount: Double) {
        val turned = orbit
        if (turned != null) orbit = turned.tilted(amount) else pitch = (pitch + amount).coerceIn(MouseModeConfig.PITCH_DEGREES_RANGE.first.toDouble(), MouseModeConfig.PITCH_DEGREES_RANGE.last.toDouble())
    }

    /**
     * 前進到這一幀。
     *
     * @param seat 正在看的那一家的座位。
     * @param aspect 場景範圍的寬度除以高度。
     * @param handSize 那一家的手牌全部排在桌上時佔的大小。
     * @param elapsed 離上一幀多久。
     * @return 這一刻的鏡頭。
     */
    fun advance(seat: MouseModeSeat, aspect: Double, handSize: HandSize, elapsed: Duration): CameraShot {
        val goal = framed(seat, aspect, min(zoom, maximumZoom(aspect, handSize)), orbit)
        target = goal
        handArea = null
        motion.advance(goal, elapsed)
        // 剛選一家時以那一家的鏡頭作為起點，因此一開始就在那裡，不會從別處移過來。
        return CameraShot(pose = motion.blend(goal.pose), fovDegrees = motion.blendFov(goal.fovDegrees), focusDistance = goal.focusDistance).also { shot = it }
    }

    /**
     * 那一家的手牌要移到鏡頭前面的哪裡。先呼叫 [advance] 決定鏡頭。
     *
     * @param seat 正在看的那一家的座位。
     * @param aspect 場景範圍的寬度除以高度。
     * @param handSize 那一家的手牌全部排在桌上時佔的大小。
     * @param shift 整排立牌的中間離 [MouseModeSeat.handCenter] 多遠。
     * @param laidTiles 那一家平放在桌上的副露等牌佔的範圍，手牌不會蓋住它們。
     * @return 要移動多少。還沒決定鏡頭時為 null。
     */
    fun handOffset(seat: MouseModeSeat, aspect: Double, handSize: HandSize, shift: Double, laidTiles: List<TileBox>): DiceAnimationVector? {
        val goal = target ?: return null
        val (x, z) = seat.handCenterAt(shift)
        val closeUp = HandCloseUp.of(
            shot = goal,
            normalShot = framed(seat, aspect, TableCameraView.DEFAULT_ZOOM, turned = null),
            row = HandCloseUpRow(
                foot = DiceAnimationVector(x, seat.tabletopY, z),
                seatYaw = seat.yaw,
                tiltDegrees = settings().handTilt.degrees.toDouble(),
                width = handSize.width,
                standingReach = handSize.standingReach,
                drawnReach = handSize.drawnReach,
                rightReach = handSize.rightReach,
                tileSize = handSize.tileSize,
            ),
            baseline = seat.handBaseline,
            obstacles = laidTiles.mapNotNull { it.obstacle(goal, aspect) },
            aspect = aspect,
        )
        val scale = (closeUp.standingRight - closeUp.right) / handSize.standingReach
        handArea = HandArea(
            left = closeUp.right - handSize.standingReach * scale,
            right = closeUp.right + handSize.rightReach * scale,
            bottom = closeUp.bottom,
            top = closeUp.top,
        )
        return closeUp.offset
    }

    /**
     * 看得到整張牌桌的鏡頭。
     *
     * @param seat 正在看的那一家的座位。
     * @param aspect 場景範圍的寬度除以高度。
     * @param zoom 放大倍率。
     * @param turned 自己轉動過的鏡頭。正對著 [seat] 時為 null。
     * @return 鏡頭。
     */
    private fun framed(seat: MouseModeSeat, aspect: Double, zoom: Double, turned: TableCameraOrbit?): CameraShot = TableCameraFraming.of(
        view = TableCameraView(aspect = aspect, pitchDegrees = pitch, zoom = zoom),
        orbit = turned,
    ).shot(seat.centerX, seat.tabletopY, seat.centerZ, turned?.yawDegrees ?: seat.yaw)

    /**
     * 手牌不會沉到桌面下的最大放大倍率。條件不變時沿用上次的結果。
     *
     * @param aspect 場景範圍的寬度除以高度。
     * @param handSize 手牌佔的大小。
     * @return 放大倍率。
     */
    private fun maximumZoom(aspect: Double, handSize: HandSize): Double {
        val key = LimitKey(aspect = aspect, pitch = pitch, tilt = settings().handTilt.degrees.toDouble(), handSize = handSize)
        limit?.takeIf { it.first == key }?.let { return it.second }
        return MouseModeZoomLimit.of(
            aspect = aspect,
            pitchDegrees = pitch,
            tiltDegrees = key.tilt,
            handWidth = handSize.width,
            tileSize = handSize.tileSize,
        ).also { limit = key to it }
    }

    /**
     * 一張平放的牌佔的範圍。
     *
     * @property x 中心的 X 座標。
     * @property y 底部的 Y 座標。
     * @property z 中心的 Z 座標。
     * @property halfWidth 水平方向從中心到邊緣的距離。
     * @property height 高度。
     */
    data class TileBox(val x: Double, val y: Double, val z: Double, val halfWidth: Double, val height: Double) {
        /**
         * 在畫面上的範圍。
         *
         * @param shot 鏡頭。
         * @param aspect 場景範圍的寬度除以高度。
         * @return 範圍。有一部分在鏡頭後方時為 null。
         */
        fun obstacle(shot: CameraShot, aspect: Double): HandCloseUp.Obstacle? {
            val corners = listOf(x - halfWidth, x + halfWidth).flatMap { cornerX -> listOf(z - halfWidth, z + halfWidth).map { cornerX to it } }
                .flatMap { (cornerX, cornerZ) -> listOf(y, y + height).map { shot.screenPosition(cornerX, it, cornerZ, aspect) ?: return null } }
            return HandCloseUp.Obstacle(left = corners.minOf { it.first }, bottom = corners.minOf { it.second })
        }
    }

    /**
     * 手牌在畫面上的範圍，以畫面中心為 0，右邊緣與上緣為 1。
     *
     * @property left 左緣。
     * @property right 右緣。
     * @property bottom 下緣。
     * @property top 上緣。
     */
    data class HandArea(val left: Double, val right: Double, val bottom: Double, val top: Double)

    /**
     * 決定最大放大倍率的條件。
     *
     * @property aspect 場景範圍的寬度除以高度。
     * @property pitch 往下看的角度。
     * @property tilt 手牌往後傾斜的角度。
     * @property handSize 手牌佔的大小。
     */
    private data class LimitKey(val aspect: Double, val pitch: Double, val tilt: Double, val handSize: HandSize)

    private companion object {
        /** 百分比換算成倍率。 */
        const val PERCENT: Double = 100.0

        /** 滾輪一格放大的倍數，與滑鼠模式相同。 */
        const val ZOOM_STEP: Double = 1.08

        /** 與停下的鏡頭相差不到這個距離時看不出差別。 */
        const val SETTLED_DISTANCE: Double = 1e-3
    }
}
