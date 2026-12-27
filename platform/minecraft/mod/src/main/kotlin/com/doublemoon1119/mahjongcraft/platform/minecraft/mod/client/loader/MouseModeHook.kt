package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraPose
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import kotlin.uuid.Uuid

/** 讓 mixin 與世界中的面板取得滑鼠模式的鏡頭與游標。用戶端初始化之前都視同不在滑鼠模式中。 */
object MouseModeHook {
    /** 滑鼠模式的鏡頭與游標。用戶端初始化之前為 null。 */
    @Volatile
    private var view: MouseModeView? = null

    /**
     * 指定鏡頭與游標的來源。
     *
     * @param view 滑鼠模式的鏡頭與游標。
     */
    fun activate(view: MouseModeView) {
        this.view = view
    }

    /**
     * 游標從鏡頭看出去的方向，在滑鼠模式中取代玩家的視線。
     *
     * @return 方向。不在滑鼠模式中時為 null。
     */
    fun cursorDirection(): Vec3? = view?.cursorDirection(Minecraft.getInstance())

    /**
     * 這一幀看著一張牌桌的鏡頭，包含正在離開的時候。
     *
     * @param tableId 牌桌識別碼。
     * @return 鏡頭。沒有以滑鼠模式看著這張牌桌時為 null。
     */
    fun cameraView(tableId: Uuid): MouseModeCameraView? = view?.cameraView(tableId)

    /** 這一幀結算面板後面的暗幕。沒有調暗時為 null。 */
    fun settlementBackdrop(): MouseModeBackdrop? = view?.settlementBackdrop

    /**
     * 最近一次點擊一張牌桌的結算面板。
     *
     * @param tableId 牌桌識別碼。
     * @return 點擊。沒有以滑鼠模式看著這張牌桌時為 null。
     */
    fun settlementClick(tableId: Uuid): SettlementClick? = view?.settlementClick(tableId)

    /**
     * 在游標旁顯示一段文字，只顯示這一幀。畫世界中的面板時呼叫，不在滑鼠模式中時沒有作用。
     *
     * @param text 要顯示的文字。
     */
    fun showTooltip(text: Component) {
        view?.showTooltip(text)
    }

    /**
     * 游標指著的東西，在滑鼠模式中取代準星指著的東西。
     *
     * @param client 用戶端。
     * @return 選取結果。不在滑鼠模式中時為 null，維持準星的選取結果。
     */
    @JvmStatic
    fun pick(client: Minecraft): HitResult? = view?.pick(client)

    /**
     * 原版決定好玩家的視角之後，取得鏡頭要移到哪裡。
     *
     * @param camera 原版的鏡頭。
     * @return 鏡頭要移到哪裡。維持玩家的視角時為 null。
     */
    @JvmStatic
    fun nextFrame(camera: Camera): CameraPose? = view?.nextFrame(camera)

    /**
     * 這一幀的視野角度。
     *
     * @param player 原版決定的視野角度。
     * @return 視野角度。
     */
    @JvmStatic
    fun fov(player: Double): Double = view?.fov(player) ?: player

    /** 鏡頭是否不在玩家的視角，這時不畫玩家拿在手上的東西。 */
    @JvmStatic
    fun isAway(): Boolean = view?.isAway == true

    /**
     * 一個實體是否要藏起來才看得到牌桌：自己的身體，以及站在鏡頭與牌桌之間的人。
     *
     * @param entity 要畫的實體。
     * @return 要藏起來時為 true。
     */
    @JvmStatic
    fun hides(entity: Entity): Boolean = view?.hides(entity) == true

    /**
     * 站在鏡頭與牌桌之間的人要畫得多淡。
     *
     * @param entity 要畫的實體。
     * @return 0 到 1 之間的不透明度，1 表示照原版繪製。
     */
    @JvmStatic
    fun opacity(entity: Entity): Float = view?.opacity(entity) ?: 1f
}
