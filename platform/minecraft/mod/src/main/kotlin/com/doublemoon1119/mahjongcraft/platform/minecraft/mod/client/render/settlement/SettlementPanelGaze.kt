package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.MouseModeHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.eye
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.lookDirection
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.Vec3
import kotlin.math.abs
import kotlin.uuid.Uuid

/**
 * 找出準星落在結算面板上哪一點，用來決定玩家正看著排名的哪一行。只有本機玩家蹲下時才算在看，見 [inspecting]。
 *
 * 面板的位置與朝向見 [SettlementPanelPlacement]；這裡求準星射線與面板平面的交點。
 */
object SettlementPanelGaze {
    /** 超過這個距離的面板不看視線，避免遠處的人誤觸展開。 */
    private const val MAX_DISTANCE = 24.0

    /** 準星方向與面板平面接近平行時不算看著，交點會在很遠的地方。 */
    private const val MIN_FACING = 1.0e-3

    /**
     * 本機玩家是否正蹲下仔細看。面板很大，只是轉頭經過不算在看，免得明細區停住或跳到掃過的那一行。
     *
     * @return 本機玩家按著蹲下時為 true。滑鼠模式中改為點擊玩家，見 [aim]。
     */
    fun inspecting(): Boolean = Minecraft.getInstance().player?.isShiftKeyDown == true

    /**
     * 玩家看著與點擊面板上的哪裡。滑鼠模式中鏡頭不動，改看游標指著哪裡。
     *
     * @param camera 目前的鏡頭。
     * @param tableId 面板所屬的牌桌。
     * @param placement 面板的位置。
     * @param raise 面板內容往上移多少，以文字座標表示。
     * @return 看著與點擊的位置。
     */
    internal fun aim(camera: Camera, tableId: Uuid?, placement: SettlementPanelPlacement, raise: Float): SettlementPanelAim {
        val click = tableId?.let(MouseModeHook::settlementClick)
        val look = MouseModeHook.cursorDirection() ?: camera.lookDirection.let { Vec3(it.x().toDouble(), it.y().toDouble(), it.z().toDouble()) }
        return SettlementPanelAim(
            look = placement.pointOnPanel(camera.eye, look),
            clicked = click?.direction?.let { placement.pointOnPanel(camera.eye, it) },
            clickCount = click?.count,
        ).raised(raise)
    }

    /**
     * 準星在面板上的位置，以面板的文字座標表示。
     *
     * @param offset 面板原點相對鏡頭的位置。
     * @param look 鏡頭正前方的單位向量。
     * @param up 鏡頭正上方的單位向量。
     * @param left 鏡頭正左方的單位向量。
     * @param scale 面板一個文字座標單位的世界長度。
     * @param normal 面板平面的法向量。預設與畫面平行。
     * @return 準星在面板上的位置。面板在鏡頭後方、太遠，或準星與面板平行時為 null。
     */
    fun pointOnPanel(
        offset: DiceAnimationVector,
        look: DiceAnimationVector,
        up: DiceAnimationVector,
        left: DiceAnimationVector,
        scale: Float,
        normal: DiceAnimationVector = look,
    ): Pair<Float, Float>? {
        val facing = look.dot(normal)
        if (abs(facing) < MIN_FACING) return null
        // 準星射線走多遠碰到面板平面。
        val depth = offset.dot(normal) / facing
        if (depth <= 0.0 || depth > MAX_DISTANCE) return null
        // 準星射線在面板深度的位置，減去面板原點，得到交點相對面板原點的位置。
        val hitX = look.x * depth - offset.x
        val hitY = look.y * depth - offset.y
        val hitZ = look.z * depth - offset.z
        val right = -(hitX * left.x + hitY * left.y + hitZ * left.z)
        val upward = hitX * up.x + hitY * up.y + hitZ * up.z
        return (right / scale).toFloat() to (-upward / scale).toFloat()
    }

    /**
     * 準星落在哪一行。
     *
     * @param point 準星在面板上的位置，見 [pointOnPanel]。
     * @param panelHalfWidth 面板寬度的一半。
     * @param rows 每一行的識別、上緣與下緣，以面板的文字座標表示。
     * @return 準星所在那一行。沒有看著任何一行時為 null。
     */
    fun <K> rowAt(point: Pair<Float, Float>?, panelHalfWidth: Float, rows: List<Triple<K, Float, Float>>): K? = rows.firstOrNull { (_, top, bottom) -> within(point, panelHalfWidth, top, bottom) }?.first

    /**
     * 準星是否落在面板上的一段高度內，例如明細區。
     *
     * @param point 準星在面板上的位置，見 [pointOnPanel]。
     * @param panelHalfWidth 面板寬度的一半。
     * @param top 範圍上緣，以面板的文字座標表示。
     * @param bottom 範圍下緣。
     * @return 落在範圍內時為 true。
     */
    fun within(point: Pair<Float, Float>?, panelHalfWidth: Float, top: Float, bottom: Float): Boolean {
        val (x, y) = point ?: return false
        return x >= -panelHalfWidth && x <= panelHalfWidth && y >= top && y < bottom
    }

    /**
     * 兩向量的內積。
     *
     * @param other 另一個向量。
     * @return 內積。
     */
    private fun DiceAnimationVector.dot(other: DiceAnimationVector): Double = x * other.x + y * other.y + z * other.z
}
