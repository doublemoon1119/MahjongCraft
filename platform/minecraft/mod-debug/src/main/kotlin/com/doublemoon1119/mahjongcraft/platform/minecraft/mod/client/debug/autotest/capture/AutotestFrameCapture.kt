package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.followedEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla.readMainTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.eye
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.horizontalAngle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.verticalAngle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitAnchors
import com.mojang.blaze3d.pipeline.RenderTarget
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import java.util.UUID

/**
 * 在畫出那一幀的同一刻驗證並擷取，由版本轉接的 mixin 在各個繪製點呼叫，只在用戶端主執行緒存取。
 *
 * - 每一輪 `Minecraft.runTick` 記下實際畫了什麼（[FrameRecord]）：畫世界用的鏡頭、畫的畫面、載入覆蓋層。
 * - `blitToScreen` 之前（載入器的繪製後事件之後）判斷送出的請求；符合時在這一刻讀出主繪製目標的像素，與判斷是同一幀。
 * - 主繪製目標每次配置或釋放緩衝都讓配置代數加一，請求以它判斷繪製目標是否重新配置。
 */
internal object AutotestFrameCapture {
    /** 這一輪的紀錄。 */
    private val record = FrameRecord()

    /** 主繪製目標的配置代數。 */
    var generation: Long = 0
        private set

    /** 送出還沒結束的請求。 */
    private var pending: PendingCapture? = null

    /** 下一次經過各插入點時執行一次的動作。 */
    private val hooks = mutableMapOf<FrameHookPoint, () -> Unit>()

    /**
     * 送出擷取請求。一次只有一個請求。
     *
     * @param request 條件。
     * @param anchors 擷取所屬的世界、連線與伺服器；擷取時不同就失敗。
     * @param removed 要在畫世界時觀察是否還在的實體。
     * @return 送出的請求。
     */
    fun submit(request: FrameCaptureRequest, anchors: AutotestWaitAnchors, removed: Set<UUID> = emptySet()): PendingCapture {
        check(pending == null) { "A frame capture is already pending" }
        return PendingCapture(request = request, level = anchors.world, connection = anchors.connection, server = anchors.server, removed = removed)
            .also { pending = it }
    }

    /**
     * 結束等待：還在等就撤回；已讀出但沒有被取走的影像在這裡釋放。
     *
     * @param capture 送出的請求。
     * @param taken 影像已被取走時為 true。
     */
    fun finish(capture: PendingCapture, taken: Boolean) {
        if (pending === capture) pending = null
        capture.abandoned = true
        if (!taken) (capture.outcome as? CaptureOutcome.Captured)?.image?.close()
    }

    /**
     * 下一次經過 [point] 時執行 [action] 一次。
     *
     * @param point 插入點。
     * @param action 動作。
     */
    fun armHook(point: FrameHookPoint, action: () -> Unit) {
        hooks[point] = action
    }

    /** 撤回所有還沒執行的插入動作。 */
    fun clearHooks() {
        hooks.clear()
    }

    /** `Minecraft.runTick` 開頭。 */
    @JvmStatic
    fun onFrameStart() {
        record.reset()
        hooks.remove(FrameHookPoint.FRAME_START)?.invoke()
    }

    /**
     * 畫世界之前：記下傳入的鏡頭。
     *
     * @param camera 這次畫世界用的鏡頭。
     */
    @JvmStatic
    fun beforeWorldDraw(camera: Camera) {
        val position = camera.eye
        val removed = pending?.removed.orEmpty()
        val level = Minecraft.getInstance().level
        val present = if (removed.isEmpty() || level == null) emptyList() else level.entitiesForRendering().map { it.uuid }.filter { it in removed }
        record.world = WorldDraw(
            cameraEntity = camera.followedEntity,
            pose = CameraPose(x = position.x, y = position.y, z = position.z, yaw = camera.horizontalAngle, pitch = camera.verticalAngle),
            detached = camera.isDetached,
            generation = generation,
            removedPresent = present,
        )
        record.worldComplete = false
    }

    /** 世界畫完。 */
    @JvmStatic
    fun afterWorldDraw() {
        if (record.world != null) record.worldComplete = true
        hooks.remove(FrameHookPoint.AFTER_WORLD_DRAW)?.invoke()
    }

    /** 有世界時，介面與畫面開始畫之前。 */
    @JvmStatic
    fun beforeScreenDraw() {
        hooks.remove(FrameHookPoint.BEFORE_SCREEN_DRAW)?.invoke()
    }

    /** 畫了載入覆蓋層。 */
    @JvmStatic
    fun onOverlayDraw() {
        record.overlay = true
    }

    /**
     * 畫了一個畫面。
     *
     * @param screen 畫面物件。
     */
    @JvmStatic
    fun onScreenDraw(screen: Any) {
        record.screens += ScreenDraw(screen = screen, foreground = screen === Minecraft.getInstance().screen)
    }

    /** `GameRenderer.render` 返回。 */
    @JvmStatic
    fun onRenderReturned() {
        record.rendered = true
        hooks.remove(FrameHookPoint.AFTER_RENDER)?.invoke()
    }

    /**
     * 繪製目標配置或釋放緩衝。
     *
     * @param target 繪製目標。
     */
    @JvmStatic
    fun onTargetReallocated(target: RenderTarget) {
        if (target === Minecraft.getInstance().mainRenderTarget) generation++
    }

    /** `blitToScreen` 之前：判斷送出的請求，符合時讀出這一幀的像素。 */
    @JvmStatic
    fun beforeBlit() {
        val capture = pending ?: return
        if (!record.rendered) return
        val client = Minecraft.getInstance()
        val decision = when {
            client.level !== capture.level || client.connection !== capture.connection || client.singleplayerServer !== capture.server ->
                FrameDecision.Fail("The world, connection or server changed")
            else -> capture.request.evaluate(record, generation, client.screen)
        }
        when (decision) {
            is FrameDecision.Skip -> capture.skipped(decision)
            is FrameDecision.Fail -> complete(capture, CaptureOutcome.Failed(decision.reason))
            FrameDecision.Accept -> read(capture, client)
        }
    }

    /**
     * 讀出這一幀的像素。影像可能在之後才收到；那時請求已經結束就直接釋放。
     *
     * @param capture 請求。
     * @param client 用戶端。
     */
    private fun read(capture: PendingCapture, client: Minecraft) {
        val world = record.world
        pending = null
        readMainTarget(client) { image -> if (capture.abandoned) image.close() else capture.outcome = CaptureOutcome.Captured(image = image, world = world) }
    }

    /**
     * @param capture 請求。
     * @param outcome 結果。
     */
    private fun complete(capture: PendingCapture, outcome: CaptureOutcome) {
        capture.outcome = outcome
        pending = null
    }
}
