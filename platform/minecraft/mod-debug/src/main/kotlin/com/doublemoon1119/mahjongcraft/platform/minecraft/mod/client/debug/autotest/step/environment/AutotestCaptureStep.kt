package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.step.environment

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestFrameCapture
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestLoaderFrameHooks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestSolidScreen
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.CameraExpectation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.CameraPose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.CaptureOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.FrameCaptureRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.FrameHookPoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.ScreenExpectation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestStepTickLease
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.BlankOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.pixelAbgr
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.reallocateMainTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla.DebugCameraAccess
import com.mojang.blaze3d.platform.NativeImage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import net.minecraft.client.CameraType
import net.minecraft.client.gui.screens.Screen
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.Vec3

/**
 * 驗證截圖擷取的是畫出那一幀時的狀態（見 [AutotestFrameCapture]）：在一幀中途改狀態，確認判斷看的是實際畫了什麼，擷取的像素也是那一幀。
 *
 * - 畫面：畫完 A 後換成 B，擷取 A；畫 B 後換成 A，那一幀不擷取，等真的畫了 A；畫之前換掉預期的畫面，以失敗結束。
 * - 鏡頭：以錯的鏡頭畫完世界才換成要求的鏡頭，那一幀不擷取；以要求的鏡頭畫完才換走，照樣擷取。
 * - 載入覆蓋層：畫了覆蓋層的那一幀不擷取。
 * - 主繪製目標畫完後同尺寸重建：以失敗結束。
 * - 第三人稱視角下從指定位置截圖：擷取成功，視角還原。
 * - Forge／NeoForge：畫面繪製被事件取消的那一幀不擷取；繪製後事件畫的標記在擷取的像素中；被推到背景圖層的畫面以失敗結束。
 */
internal object AutotestCaptureStep : AutotestStep {
    override val id: String = "capture"

    override val tickLease: AutotestStepTickLease = AutotestStepTickLease.NONE

    /** 玩家站的位置，面向西方（看不到牆）。 */
    private val PLAYER = Vec3(0.5, -60.0, 0.5)

    /** 鏡頭眼睛的位置，面向南方（z 增加）的牆。 */
    private val EYE = Vec3(0.5, -57.5, 5.5)

    /** 鏡頭前的牆：x、y 範圍與 z。 */
    private const val WALL = "fill -1 -59 7 1 -56 7 minecraft:red_concrete"

    /** 拆掉牆。 */
    private const val CLEAR_WALL = "fill -1 -59 7 1 -56 7 minecraft:air"

    /** 畫面 A 的顏色（紅）。 */
    private const val RED = 0xFFFF0000.toInt()

    /** 畫面 B 的顏色（藍）。 */
    private const val BLUE = 0xFF0000FF.toInt()

    /** 顏色通道判斷為「高」的下限。 */
    private const val HIGH = 200

    /** 顏色通道判斷為「低」的上限。 */
    private const val LOW = 60

    /** 判斷牆的紅色時，紅色通道要比其他通道多的量。 */
    private const val RED_MARGIN = 40

    override suspend fun run(context: AutotestContext) {
        val client = context.client
        if (!context.teleport(x = PLAYER.x, y = PLAYER.y, z = PLAYER.z, yaw = 90f, pitch = 0f)) return
        if (!context.runCheckedCommand(WALL)) return
        try {
            if (!screenCases(context)) return
            if (!cameraCases(context)) return
            if (!reallocationCase(context)) return
            if (!thirdPersonCase(context)) return
            if (AutotestLoaderFrameHooks.supported) loaderCases(context)
        } finally {
            AutotestFrameCapture.clearHooks()
            AutotestLoaderFrameHooks.drawMarker = false
            AutotestLoaderFrameHooks.cancelNextDraw(null)
            client.setOverlay(null)
            client.setScreen(null)
            client.player?.let(client::setCameraEntity)
            client.options.hideGui = false
            client.options.cameraType = CameraType.FIRST_PERSON
            // 取消時也要拆掉牆，否則之後的步驟截到它。
            withContext(NonCancellable) { context.runCheckedCommand(CLEAR_WALL) }
        }
    }

    /**
     * 畫面的三個情況。
     *
     * @param context 自動測試的環境。
     * @return 都通過時為 true。
     */
    private suspend fun screenCases(context: AutotestContext): Boolean {
        val client = context.client
        val a = AutotestSolidScreen(RED)
        val b = AutotestSolidScreen(BLUE)
        client.setScreen(a)
        AutotestFrameCapture.armHook(FrameHookPoint.AFTER_RENDER) { client.setScreen(b) }
        val drawnThenSwitched = capture(context, "screen A drawn, then switched to B", screenRequest(a)) ?: return false
        if (!context.check("A frame that drew screen A is captured even if B opens before it is shown", drawnThenSwitched.first.isRed(), drawnThenSwitched.second)) return false

        client.setScreen(b)
        AutotestFrameCapture.armHook(FrameHookPoint.AFTER_RENDER) { client.setScreen(a) }
        val waited = context.awaitFrame("screen A after a frame that drew B", screenRequest(a))
        val waitedPixel = waited.outcome.centre()
        if (!context.check("A frame that drew screen B is skipped until A is drawn", waited.skipCount > 0 && waitedPixel?.isRed() == true, "skipped ${waited.skipKinds}, centre $waitedPixel")) return false

        client.setScreen(a)
        AutotestFrameCapture.armHook(FrameHookPoint.BEFORE_SCREEN_DRAW) { client.setScreen(AutotestSolidScreen(RED)) }
        val replaced = context.awaitFrame("screen A replaced before it is drawn", screenRequest(a))
        replaced.outcome.release()
        client.setScreen(null)
        return context.check("A request for a screen that is replaced before it is drawn fails", replaced.outcome is CaptureOutcome.Failed, "${replaced.outcome}")
    }

    /**
     * 鏡頭與載入覆蓋層的情況。
     *
     * @param context 自動測試的環境。
     * @return 都通過時為 true。
     */
    private suspend fun cameraCases(context: AutotestContext): Boolean {
        val client = context.client
        val level = client.level ?: return context.check("The capture cases have a world", false)
        val player = client.player ?: return context.check("The capture cases have a player", false)
        val stand = context.cameraStand(level, EYE, yaw = 0f, pitch = 0f)
        val access = client.gameRenderer.mainCamera as DebugCameraAccess
        client.options.hideGui = true
        client.options.cameraType = CameraType.FIRST_PERSON
        val useStand = {
            client.setCameraEntity(stand)
            access.`mahjongcraft$setEyeHeight`(stand.eyeHeight)
        }

        client.setCameraEntity(player)
        AutotestFrameCapture.armHook(FrameHookPoint.AFTER_WORLD_DRAW, useStand)
        val wrongFirst = context.awaitFrame("the wall after a frame drawn from the player", cameraRequest(stand))
        val wrongPixel = wrongFirst.outcome.centre()
        if (!context.check("A frame drawn from another camera is skipped until the requested camera draws", wrongFirst.skipCount > 0 && wrongPixel?.isWallRed() == true, "skipped ${wrongFirst.skipKinds}, centre $wrongPixel")) return false

        useStand()
        AutotestFrameCapture.armHook(FrameHookPoint.AFTER_WORLD_DRAW) { client.setCameraEntity(player) }
        val rightFirst = capture(context, "the wall drawn before the camera moves away", cameraRequest(stand)) ?: return false
        if (!context.check("A frame drawn from the requested camera is captured even if the camera changes after the world is drawn", rightFirst.first.isWallRed(), rightFirst.second)) return false

        useStand()
        AutotestFrameCapture.armHook(FrameHookPoint.BEFORE_SCREEN_DRAW) { client.setOverlay(BlankOverlay()) }
        AutotestFrameCapture.armHook(FrameHookPoint.AFTER_RENDER) { client.setOverlay(null) }
        val overlay = context.awaitFrame("the wall after a frame with a loading overlay", cameraRequest(stand))
        val overlayPixel = overlay.outcome.centre()
        client.setCameraEntity(player)
        client.options.hideGui = false
        return context.check("A frame that drew a loading overlay is skipped", "overlay" in overlay.skipKinds && overlayPixel?.isWallRed() == true, "skipped ${overlay.skipKinds}, centre $overlayPixel")
    }

    /**
     * 畫完之後同尺寸重建主繪製目標。
     *
     * @param context 自動測試的環境。
     * @return 通過時為 true。
     */
    private suspend fun reallocationCase(context: AutotestContext): Boolean {
        val client = context.client
        AutotestFrameCapture.armHook(FrameHookPoint.AFTER_RENDER) {
            reallocateMainTarget(client)
        }
        val rebuilt = context.awaitFrame("a frame whose render target is rebuilt", FrameCaptureRequest(generation = AutotestFrameCapture.generation, screen = ScreenExpectation.Unspecified, camera = null))
        rebuilt.outcome.release()
        return context.check("A frame whose render target is rebuilt after drawing fails the request", (rebuilt.outcome as? CaptureOutcome.Failed)?.reason?.contains("reallocated") == true, "${rebuilt.outcome}")
    }

    /**
     * 第三人稱視角下從指定位置截圖。
     *
     * @param context 自動測試的環境。
     * @return 通過時為 true。
     */
    private suspend fun thirdPersonCase(context: AutotestContext): Boolean {
        val client = context.client
        client.options.cameraType = CameraType.THIRD_PERSON_BACK
        val captured = context.screenshotFrom("third-person", EYE, yaw = 0f, pitch = 0f)
        val restored = client.options.cameraType == CameraType.THIRD_PERSON_BACK
        client.options.cameraType = CameraType.FIRST_PERSON
        return context.check("A screenshot from a camera position works in third person and restores the perspective", captured && restored, "captured $captured, restored $restored")
    }

    /**
     * Forge／NeoForge 才有的繪製途徑。
     *
     * @param context 自動測試的環境。
     */
    private suspend fun loaderCases(context: AutotestContext) {
        val client = context.client
        val a = AutotestSolidScreen(RED)
        client.setScreen(a)
        AutotestLoaderFrameHooks.cancelNextDraw(a)
        val cancelled = context.awaitFrame("screen A after a cancelled draw", screenRequest(a))
        val cancelledPixel = cancelled.outcome.centre()
        if (!context.check("A frame whose screen draw was cancelled by the loader event is skipped", cancelled.skipCount > 0 && cancelledPixel?.isRed() == true, "skipped ${cancelled.skipKinds}, centre $cancelledPixel")) return

        AutotestLoaderFrameHooks.drawMarker = true
        val marked = capture(context, "a frame with the post-render marker", screenRequest(a))
        AutotestLoaderFrameHooks.drawMarker = false
        if (marked == null) return
        if (!context.check("The capture includes what the loader's post-render event drew", marked.first.isMagenta(), marked.second)) return

        val pushLayer = AutotestLoaderFrameHooks.pushLayer ?: return
        pushLayer(AutotestSolidScreen(BLUE))
        val layered = context.awaitFrame("screen A under another layer", screenRequest(a))
        layered.outcome.release()
        if (!context.check("A request for a screen pushed into the background fails", layered.outcome is CaptureOutcome.Failed, "${layered.outcome}")) return

        // 前景的 B 的繪製被取消時，最後畫的是背景的 A，仍不算。
        val b = AutotestSolidScreen(BLUE)
        client.setScreen(a)
        pushLayer(b)
        AutotestLoaderFrameHooks.cancelNextDraw(b)
        val uncovered = context.awaitFrame("screen A under a layer whose draw is cancelled", screenRequest(a))
        uncovered.outcome.release()
        client.setScreen(null)
        context.check("A background screen does not count when the foreground draw is cancelled", uncovered.outcome is CaptureOutcome.Failed, "${uncovered.outcome}")
    }

    /**
     * 等一次擷取，讀出要比對的像素後釋放影像。
     *
     * @param context 自動測試的環境。
     * @param operation 在等什麼。
     * @param request 條件。
     * @return 中央（或標記位置）的像素與說明；擷取不到時記為失敗的檢查並回傳 null。
     */
    private suspend fun capture(context: AutotestContext, operation: String, request: FrameCaptureRequest): Pair<Pixels, String>? {
        val result = context.awaitFrame(operation, request)
        val outcome = result.outcome
        if (outcome !is CaptureOutcome.Captured) return null.also { context.check("Captured $operation", false, "$outcome") }
        return outcome.image.use { Pixels.of(it) } to "skipped ${result.skipKinds}"
    }

    /**
     * @param screen 預期的畫面。
     * @return 只看畫面的請求。
     */
    private fun screenRequest(screen: Screen) = FrameCaptureRequest(generation = AutotestFrameCapture.generation, screen = ScreenExpectation.Exactly(screen), camera = null)

    /**
     * @param stand 預期的鏡頭實體。
     * @return 要以這個鏡頭畫世界的請求。
     */
    private fun cameraRequest(stand: ArmorStand) = FrameCaptureRequest(
        generation = AutotestFrameCapture.generation,
        screen = ScreenExpectation.Unspecified,
        camera = CameraExpectation(entity = stand, pose = CameraPose(x = EYE.x, y = EYE.y, z = EYE.z, yaw = 0f, pitch = 0f)),
    )

    /** @return 擷取到的影像的像素；失敗時為 null。影像在這裡釋放。 */
    private fun CaptureOutcome.centre(): Pixels? = (this as? CaptureOutcome.Captured)?.image?.use { Pixels.of(it) }

    /** 釋放擷取到但不需要的影像。 */
    private fun CaptureOutcome.release() {
        (this as? CaptureOutcome.Captured)?.image?.close()
    }

    /**
     * 要比對的兩個像素。
     *
     * @property centre 中央的 RGB。
     * @property marker 左下角標記位置的 RGB。
     */
    private data class Pixels(val centre: Rgb, val marker: Rgb) {
        fun isRed() = centre.red >= HIGH && centre.green <= LOW && centre.blue <= LOW

        fun isWallRed() = centre.red >= centre.green + RED_MARGIN && centre.red >= centre.blue + RED_MARGIN

        fun isMagenta() = marker.red >= HIGH && marker.green <= LOW && marker.blue >= HIGH

        companion object {
            /** 標記內離邊緣的距離（像素）。 */
            private const val MARKER_INSET = 4

            /**
             * @param image 影像。
             * @return 影像的中央與左下角標記位置的像素。
             */
            fun of(image: NativeImage) = Pixels(
                centre = Rgb.of(image.pixelAbgr(image.width / 2, image.height / 2)),
                marker = Rgb.of(image.pixelAbgr(MARKER_INSET, image.height - 1 - MARKER_INSET)),
            )
        }
    }

    /**
     * 一個像素的顏色。
     *
     * @property red 紅。
     * @property green 綠。
     * @property blue 藍。
     */
    private data class Rgb(val red: Int, val green: Int, val blue: Int) {
        companion object {
            /** 一個顏色通道的位元。 */
            private const val CHANNEL = 0xFF

            /** 綠色通道的位移。 */
            private const val GREEN_SHIFT = 8

            /** 藍色通道的位移。 */
            private const val BLUE_SHIFT = 16

            /**
             * @param abgr `NativeImage` 的像素（ABGR）。
             * @return 顏色。
             */
            fun of(abgr: Int) = Rgb(red = abgr and CHANNEL, green = (abgr shr GREEN_SHIFT) and CHANNEL, blue = (abgr shr BLUE_SHIFT) and CHANNEL)
        }
    }
}
