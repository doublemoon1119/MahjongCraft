package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FrameCaptureRequestTest {
    private val camera = Any()
    private val pose = CameraPose(x = 1.0, y = 2.0, z = 3.0, yaw = 10f, pitch = 20f)

    private fun record(screens: List<ScreenDraw> = emptyList(), world: WorldDraw? = null, overlay: Boolean = false) = FrameRecord().apply {
        rendered = true
        this.screens.addAll(screens)
        this.world = world
        worldComplete = world != null
        this.overlay = overlay
    }

    private fun worldDraw(entity: Any? = camera, at: CameraPose = pose, detached: Boolean = false, generation: Long = 0) = WorldDraw(cameraEntity = entity, pose = at, detached = detached, generation = generation, removedPresent = emptyList())

    private val unspecified = FrameCaptureRequest(generation = 0, screen = ScreenExpectation.Unspecified, camera = null)

    private val cameraRequest = FrameCaptureRequest(generation = 0, screen = ScreenExpectation.Unspecified, camera = CameraExpectation(entity = camera, pose = pose))

    @Test
    fun `a rendered frame without expectations is accepted`() {
        assertEquals(FrameDecision.Accept, unspecified.evaluate(record(), generation = 0, currentScreen = null))
    }

    @Test
    fun `a frame without a render is skipped`() {
        assertIs<FrameDecision.Skip>(unspecified.evaluate(FrameRecord(), generation = 0, currentScreen = null))
    }

    @Test
    fun `a reallocated render target fails the request`() {
        assertIs<FrameDecision.Fail>(unspecified.evaluate(record(), generation = 1, currentScreen = null))
    }

    @Test
    fun `a frame with a loading overlay is skipped`() {
        assertIs<FrameDecision.Skip>(unspecified.evaluate(record(overlay = true), generation = 0, currentScreen = null))
    }

    @Test
    fun `the expected screen must be the last one drawn`() {
        val a = Any()
        val b = Any()
        val request = FrameCaptureRequest(generation = 0, screen = ScreenExpectation.Exactly(a), camera = null)

        // 以前景畫了 A 之後才換成 B：這一幀畫的是 A。
        assertEquals(FrameDecision.Accept, request.evaluate(record(screens = listOf(ScreenDraw(a, foreground = true))), generation = 0, currentScreen = b))
        // 畫了 B、目前是 A：等下一幀。
        assertIs<FrameDecision.Skip>(request.evaluate(record(screens = listOf(ScreenDraw(b, foreground = false))), generation = 0, currentScreen = a))
        // A 在背景、B 畫在上面，目前是 B：A 不可能再畫在最上面。
        assertIs<FrameDecision.Fail>(request.evaluate(record(screens = listOf(ScreenDraw(a, foreground = false), ScreenDraw(b, foreground = true))), generation = 0, currentScreen = b))
        // A 在背景、B 的繪製被取消：最後畫的是背景的 A，不算。
        assertIs<FrameDecision.Fail>(request.evaluate(record(screens = listOf(ScreenDraw(a, foreground = false))), generation = 0, currentScreen = b))
        // 繪製被取消、A 仍是目前的畫面：等下一幀。
        assertIs<FrameDecision.Skip>(request.evaluate(record(), generation = 0, currentScreen = a))
    }

    @Test
    fun `an expected screen that can no longer draw fails even when an overlay covers the frame`() {
        val a = Any()
        val request = FrameCaptureRequest(generation = 0, screen = ScreenExpectation.Exactly(a), camera = null)

        assertIs<FrameDecision.Fail>(request.evaluate(record(overlay = true), generation = 0, currentScreen = Any()))
        assertIs<FrameDecision.Skip>(request.evaluate(record(screens = listOf(ScreenDraw(a, foreground = true)), overlay = true), generation = 0, currentScreen = a))
    }

    @Test
    fun `the world must be drawn from the expected camera`() {
        assertEquals(FrameDecision.Accept, cameraRequest.evaluate(record(world = worldDraw()), generation = 0, currentScreen = null))
        assertIs<FrameDecision.Skip>(cameraRequest.evaluate(record(), generation = 0, currentScreen = null))
        assertIs<FrameDecision.Skip>(cameraRequest.evaluate(record(world = worldDraw(entity = Any())), generation = 0, currentScreen = null))
        assertIs<FrameDecision.Skip>(cameraRequest.evaluate(record(world = worldDraw(detached = true)), generation = 0, currentScreen = null))
        assertIs<FrameDecision.Skip>(cameraRequest.evaluate(record(world = worldDraw(at = pose.copy(y = 2.01))), generation = 0, currentScreen = null))
        assertIs<FrameDecision.Fail>(cameraRequest.evaluate(record(world = worldDraw(generation = 1)), generation = 0, currentScreen = null))
    }

    @Test
    fun `an unfinished world draw is skipped`() {
        val unfinished = record(world = worldDraw()).apply { worldComplete = false }

        assertIs<FrameDecision.Skip>(cameraRequest.evaluate(unfinished, generation = 0, currentScreen = null))
    }

    @Test
    fun `camera angles compare around the circle`() {
        assertTrue(CameraPose.angleDistance(359.9995f, -0.0004f) < CameraPose.ANGLE_TOLERANCE)
        assertEquals(180f, CameraPose.angleDistance(0f, 180f))
        assertTrue(pose.matches(pose.copy(yaw = 370f)))
        assertTrue(!pose.matches(pose.copy(x = 1.001)))
    }
}
