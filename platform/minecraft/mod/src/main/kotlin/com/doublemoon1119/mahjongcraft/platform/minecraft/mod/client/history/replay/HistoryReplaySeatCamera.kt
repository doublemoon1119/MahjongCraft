package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraOrbit
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeZoom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.MouseModeZoomLimits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.handCloseUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode.tableShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController.HandSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import net.minecraft.world.phys.AABB
import kotlin.math.abs
import kotlin.math.min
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
    private var zoom = MouseModeZoom.of(settings())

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

    /** 最多能放大到的倍率。 */
    private val zoomLimits = MouseModeZoomLimits()

    /** 上一幀最多能放大到的倍率。還沒決定鏡頭時為 null。 */
    private var maximumZoom: Double? = null

    /** 是否剛回到正對著一家，還沒決定那一家的鏡頭。 */
    private var undecided = false

    /** 鏡頭是否已經停下。回到正對著一家之後，到下一次決定鏡頭之前都還沒停下。 */
    val settled: Boolean
        get() {
            if (undecided) return false
            val goal = target ?: return true
            val now = shot ?: return false
            return listOf(now.pose.x - goal.pose.x, now.pose.y - goal.pose.y, now.pose.z - goal.pose.z, now.fovDegrees - goal.fovDegrees).all { abs(it) < SETTLED_DISTANCE }
        }

    /** 回到正對著一家。 */
    fun straighten() {
        orbit = null
        undecided = true
    }

    /** 離開某一家的視角。下一次選一家時直接從那一家的鏡頭開始。 */
    fun leave() {
        orbit = null
        target = null
        shot = null
        handArea = null
        undecided = false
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
        zoom = MouseModeZoom.scrolled(zoom = zoom, amount = amount, maximum = maximumZoom ?: TableCameraView.ZOOM_RANGE.endInclusive) ?: return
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
        val limit = zoomLimits.of(aspect = aspect, pitchDegrees = pitch, tiltDegrees = settings().handTilt.degrees.toDouble(), hand = handSize)
        maximumZoom = limit
        val goal = seat.tableShot(view = TableCameraView(aspect = aspect, pitchDegrees = pitch, zoom = min(zoom, limit)), orbit = orbit)
        target = goal
        undecided = false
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
     * @param laidTiles 那一家平放在桌上的副露等牌的世界範圍，手牌不會蓋住它們。
     * @return 要移動多少。還沒決定鏡頭時為 null。
     */
    fun handOffset(seat: MouseModeSeat, aspect: Double, handSize: HandSize, shift: Double, laidTiles: List<AABB>): DiceAnimationVector? {
        val goal = target ?: return null
        val closeUp = seat.handCloseUp(
            shot = goal,
            aspect = aspect,
            pitchDegrees = pitch,
            tiltDegrees = settings().handTilt.degrees.toDouble(),
            hand = handSize,
            shift = shift,
            laidTiles = laidTiles,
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
     * 手牌在畫面上的範圍，以畫面中心為 0，右邊緣與上緣為 1。
     *
     * @property left 左緣。
     * @property right 右緣。
     * @property bottom 下緣。
     * @property top 上緣。
     */
    data class HandArea(val left: Double, val right: Double, val bottom: Double, val top: Double)

    private companion object {
        /** 與停下的鏡頭相差不到這個距離時看不出差別。 */
        const val SETTLED_DISTANCE: Double = 1e-3
    }
}
