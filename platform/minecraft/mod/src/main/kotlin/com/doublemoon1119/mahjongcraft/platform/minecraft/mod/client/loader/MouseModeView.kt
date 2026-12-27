package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraPose
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid

/** 滑鼠模式提供給畫面繪製的鏡頭與游標。 */
interface MouseModeView {
    /** 鏡頭是否不在玩家的視角。 */
    val isAway: Boolean

    /** 這一幀結算面板後面的暗幕。沒有調暗時為 null。 */
    val settlementBackdrop: MouseModeBackdrop?

    /**
     * 原版決定好玩家的視角之後，取得鏡頭要移到哪裡。
     *
     * @param camera 原版的鏡頭。
     * @return 鏡頭要移到哪裡。維持玩家的視角時為 null。
     */
    fun nextFrame(camera: Camera): CameraPose?

    /**
     * 這一幀的視野角度。
     *
     * @param player 原版決定的視野角度。
     * @return 視野角度。
     */
    fun fov(player: Double): Double

    /**
     * 游標指著的東西。
     *
     * @param client 用戶端。
     * @return 選取結果。不在滑鼠模式中時為 null。
     */
    fun pick(client: Minecraft): HitResult?

    /**
     * 游標從鏡頭看出去的方向。
     *
     * @param client 用戶端。
     * @return 方向。不在滑鼠模式中時為 null。
     */
    fun cursorDirection(client: Minecraft): Vec3?

    /**
     * 這一幀看著一張牌桌的鏡頭。
     *
     * @param tableId 牌桌識別碼。
     * @return 鏡頭。沒有以滑鼠模式看著這張牌桌時為 null。
     */
    fun cameraView(tableId: Uuid): MouseModeCameraView?

    /**
     * 最近一次點擊一張牌桌的結算面板。
     *
     * @param tableId 牌桌識別碼。
     * @return 點擊。沒有以滑鼠模式看著這張牌桌時為 null。
     */
    fun settlementClick(tableId: Uuid): SettlementClick?

    /**
     * 在游標旁顯示一段文字，只顯示這一幀。不在滑鼠模式中時沒有作用。
     *
     * @param text 要顯示的文字。
     */
    fun showTooltip(text: Component)

    /**
     * 一個實體是否要藏起來才看得到牌桌：自己的身體、站在鏡頭與牌桌之間的人，以及個人設定不顯示的牌牆。
     *
     * @param entity 要畫的實體。
     * @return 要藏起來時為 true。
     */
    fun hides(entity: Entity): Boolean

    /**
     * 站在鏡頭與牌桌之間的人要畫得多淡。
     *
     * @param entity 要畫的實體。
     * @return 0 到 1 之間的不透明度，1 表示照原版繪製。
     */
    fun opacity(entity: Entity): Float
}
