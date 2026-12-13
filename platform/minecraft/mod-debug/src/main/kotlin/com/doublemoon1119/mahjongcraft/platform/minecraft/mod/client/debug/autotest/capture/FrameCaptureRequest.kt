package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/**
 * 一次擷取的條件，只看這一幀實際畫了什麼的紀錄（[FrameRecord]），不看判斷那一刻的即時狀態。
 *
 * @property generation 送出時主繪製目標的配置代數。
 * @property screen 預期的畫面。
 * @property camera 預期的世界鏡頭；為 null 時不要求畫了世界。
 */
internal class FrameCaptureRequest(val generation: Long, val screen: ScreenExpectation, val camera: CameraExpectation?) {
    /**
     * 判斷這一幀。
     *
     * - 主繪製目標的配置代數改變（重新配置，包含尺寸改了又改回或同尺寸重建）時失敗。
     * - 預期某個畫面時，這一幀要以前景畫它、且它是最後畫的。不符合且它已不是目前的畫面（被關掉、換成新的畫面物件或被推到背景
     *   圖層）時失敗，這個判斷在覆蓋層之前；仍是目前的畫面時等下一幀。
     * - 畫了載入覆蓋層時等下一幀。
     * - 預期鏡頭時：這一幀要畫完世界、畫世界時的配置代數相同、不是第三人稱，鏡頭實體與姿勢都符合，否則等下一幀。
     *
     * @param record 這一幀的紀錄。
     * @param generation 判斷這一刻主繪製目標的配置代數。
     * @param currentScreen 判斷這一刻的畫面，只用來判斷預期的畫面是否已不可能再畫。
     * @return 判斷。
     */
    fun evaluate(record: FrameRecord, generation: Long, currentScreen: Any?): FrameDecision {
        if (generation != this.generation) return FrameDecision.Fail("The main render target was reallocated")
        if (!record.rendered) return FrameDecision.Skip(kind = "render", reason = "Nothing was rendered in this frame")
        val screen = screen
        val screenDrawn = screen !is ScreenExpectation.Exactly || record.screens.lastOrNull()?.let { it.screen === screen.screen && it.foreground } == true
        if (screen is ScreenExpectation.Exactly && !screenDrawn && currentScreen !== screen.screen) {
            return FrameDecision.Fail("The expected screen ${screen.screen.javaClass.simpleName} is no longer the foreground screen")
        }
        if (record.overlay) return FrameDecision.Skip(kind = "overlay", reason = "A loading overlay was drawn")
        if (!screenDrawn) {
            return FrameDecision.Skip(kind = "screen", reason = "The expected screen was not drawn on top in the foreground; drew ${record.screens.map { it.screen.javaClass.simpleName }}")
        }
        val camera = camera ?: return FrameDecision.Accept
        val world = record.world
        return when {
            world == null || !record.worldComplete -> FrameDecision.Skip(kind = "world", reason = "The world was not drawn")
            world.generation != this.generation -> FrameDecision.Fail("The main render target was reallocated")
            world.detached -> FrameDecision.Skip(kind = "camera", reason = "The world was drawn in third person")
            world.cameraEntity !== camera.entity -> FrameDecision.Skip(kind = "camera", reason = "The world was drawn from another camera entity")
            !world.pose.matches(camera.pose) -> FrameDecision.Skip(kind = "camera", reason = "The world was drawn from ${world.pose}, expected ${camera.pose}")
            else -> FrameDecision.Accept
        }
    }
}
