package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseFlightPath.horizontalRelative
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseFlightPath.seededUnit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseQuads.texturedVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseQuads.thinQuad
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.easeOut
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.lerp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.smoothStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.tntFlashVisible
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.FUSE_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.IGNITION_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TITLE_TEXT_START_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TNT_HANDOFF_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TNT_PLACEMENT_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.render
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationCinematicTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.block.BlockRenderDispatcher
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.level.block.Blocks
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 和牌展示中的 TNT 演出：點火火花、引信閃光、爆炸光環與煙霧。
 *
 * @property blockRenderManager 繪製 TNT 方塊。
 */
internal class ShowcaseTntRenderer(
    private val blockRenderManager: BlockRenderDispatcher,
) {
    /**
     * 播放 TNT 放置、引信點燃及爆炸煙霧的完整段落，使用單一低成本模型、引信閃白與向外擴張的白色爆炸。
     *
     * @param entity 提供演出 seed、翼資料及世界資訊的 showcase entity。
     * @param formation 最終編隊，用於將煙霧分配到各翼。
     * @param elapsed 演出已經過的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供 TNT 與特效頂點緩衝。
     * @param light 世界光照值。
     */
    fun render(
        entity: WinCelebrationShowcaseEntity,
        formation: ShowcaseFormationLayout,
        elapsed: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        if (elapsed in TNT_PLACEMENT_TICK..<EXPLOSION_TICK) {
            val handoff = smoothStep(((elapsed - TNT_PLACEMENT_TICK) / TNT_HANDOFF_TICKS).coerceIn(0.0, 1.0))
            val fuse = ((elapsed - IGNITION_TICK) / (EXPLOSION_TICK - IGNITION_TICK)).coerceIn(0.0, 1.0)
            val floatProgress = smoothStep(((elapsed - FUSE_TICK) / (EXPLOSION_TICK - FUSE_TICK)).coerceIn(0.0, 1.0))
            val floatY = floatProgress * TNT_AIR_HEIGHT
            val pulse = if (elapsed < IGNITION_TICK) 1.0 else 1.0 + sin(fuse * fuse * PI * 18.0) * TNT_MAX_PULSE * fuse
            matrices.pushPose()
            matrices.translate(0.0, TABLE_SURFACE_HEIGHT + floatY, 0.0)
            matrices.scale((TNT_WORLD_SCALE * handoff * pulse).toFloat(), (TNT_WORLD_SCALE * handoff * pulse).toFloat(), (TNT_WORLD_SCALE * handoff * pulse).toFloat())
            if (elapsed >= IGNITION_TICK && tntFlashVisible(fuse)) renderTntFlash(matrices, consumers, fuse)
            matrices.translate(-0.5, 0.0, -0.5)
            blockRenderManager.renderSingleBlock(Blocks.TNT.defaultBlockState(), matrices, consumers, light, OverlayTexture.NO_OVERLAY)
            matrices.popPose()
        }
        if (elapsed in IGNITION_TICK..<FUSE_TICK) renderIgnitionSparks(entity, elapsed, billboardRotation, matrices, consumers)
        if (elapsed in EXPLOSION_TICK..<TITLE_TEXT_START_TICK) {
            renderTntExplosion(entity, formation, elapsed, billboardRotation, matrices, consumers)
        }
    }

    /**
     * 繪製覆蓋 TNT 模型的白色閃光面。
     *
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供閃光頂點緩衝。
     * @param fuse 引信燃燒進度，用來調整範圍與透明度。
     */
    private fun renderTntFlash(matrices: PoseStack, consumers: MultiBufferSource, fuse: Double) {
        val buffer = consumers.getBuffer(RenderType.lightning())
        val matrix = matrices.last().pose()
        val extent = 0.505 + fuse * 0.012
        val alpha = (155 + fuse * 100).toInt()
        val faces = listOf(
            arrayOf(doubleArrayOf(-extent, -0.005, -extent), doubleArrayOf(extent, -0.005, -extent), doubleArrayOf(extent, 1.005, -extent), doubleArrayOf(-extent, 1.005, -extent)),
            arrayOf(doubleArrayOf(extent, -0.005, extent), doubleArrayOf(-extent, -0.005, extent), doubleArrayOf(-extent, 1.005, extent), doubleArrayOf(extent, 1.005, extent)),
            arrayOf(doubleArrayOf(-extent, -0.005, extent), doubleArrayOf(-extent, -0.005, -extent), doubleArrayOf(-extent, 1.005, -extent), doubleArrayOf(-extent, 1.005, extent)),
            arrayOf(doubleArrayOf(extent, -0.005, -extent), doubleArrayOf(extent, -0.005, extent), doubleArrayOf(extent, 1.005, extent), doubleArrayOf(extent, 1.005, -extent)),
            arrayOf(doubleArrayOf(-extent, 1.005, -extent), doubleArrayOf(extent, 1.005, -extent), doubleArrayOf(extent, 1.005, extent), doubleArrayOf(-extent, 1.005, extent)),
            arrayOf(doubleArrayOf(-extent, -0.005, extent), doubleArrayOf(extent, -0.005, extent), doubleArrayOf(extent, -0.005, -extent), doubleArrayOf(-extent, -0.005, -extent)),
        )
        faces.forEach { face ->
            (face + face.reversedArray()).forEach { point ->
                buffer.addVertex(matrix, point[0].toFloat(), point[1].toFloat(), point[2].toFloat())
                    .setColor(255, 255, 255, alpha.coerceIn(0, 255)).finishVertex()
            }
        }
    }

    /**
     * 依演出 seed 繪製引信點燃時向外散出的短火花。
     *
     * @param entity 提供動畫 seed 的 showcase entity。
     * @param elapsed 演出已經過的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供火花頂點緩衝。
     */
    private fun renderIgnitionSparks(
        entity: WinCelebrationShowcaseEntity,
        elapsed: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val progress = ((elapsed - IGNITION_TICK) / (FUSE_TICK - IGNITION_TICK)).coerceIn(0.0, 1.0)
        val origin = Vector3f(0.0f, (TABLE_SURFACE_HEIGHT + TNT_WORLD_SCALE).toFloat(), 0.0f)
        val buffer = consumers.getBuffer(RenderType.lightning())
        val matrix = matrices.last().pose()
        repeat(7) { index ->
            val angle = seededUnit(entity.animationSeed, index * 37) * PI * 2.0
            val radius = progress * (0.05 + seededUnit(entity.animationSeed, index * 71) * 0.13)
            val end = horizontalRelative(cos(angle) * radius, origin.y + sin(progress * PI) * 0.08 + index * 0.004, sin(angle) * radius, billboardRotation)
            thinQuad(buffer, matrix, origin.x.toDouble(), origin.y.toDouble(), origin.z.toDouble(), end.x.toDouble(), end.y.toDouble(), end.z.toDouble(), 0.004, ((1.0 - progress) * 220).toInt(), SPARK_COLOR)
        }
    }

    /**
     * 繪製 TNT 閃光、擴張波紋及依翼數分配的煙霧。
     *
     * @param entity 提供演出 seed、翼資料及世界資訊的 showcase entity。
     * @param formation 各翼中心位置，用於定位煙霧。
     * @param elapsed 演出已經過的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供爆炸頂點緩衝。
     */
    private fun renderTntExplosion(
        entity: WinCelebrationShowcaseEntity,
        formation: ShowcaseFormationLayout,
        elapsed: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val explosionProgress = ((elapsed - EXPLOSION_TICK) / EXPLOSION_VISUAL_TICKS).coerceIn(0.0, 1.0)
        val centerY = TABLE_SURFACE_HEIGHT + TNT_AIR_HEIGHT + TNT_WORLD_SCALE / 2.0
        val buffer = consumers.getBuffer(RenderType.lightning())
        val matrix = matrices.last().pose()
        if (explosionProgress < 0.10) {
            val flashRadius = 0.18 + explosionProgress / 0.10 * 1.15
            repeat(16) { index ->
                val angle = index * PI / 8.0
                thinQuad(buffer, matrix, 0.0, centerY, 0.0, cos(angle) * flashRadius, centerY + sin(angle * 1.7) * flashRadius * 0.4, sin(angle) * flashRadius, 0.035, ((1.0 - explosionProgress / 0.10) * 255).toInt(), TNT_FLASH_COLOR)
            }
        }
        repeat(EXPLOSION_RING_COUNT) { ring ->
            val local = ((explosionProgress - ring * EXPLOSION_RING_DELAY) / (1.0 - ring * EXPLOSION_RING_DELAY)).coerceIn(0.0, 1.0)
            if (local <= 0.0 || local >= 1.0) return@repeat
            val ringProgress = easeOut(local)
            val radius = lerp(0.08, EXPLOSION_MAX_RADIUS, ringProgress)
            repeat(EXPLOSION_RING_SEGMENTS) { index ->
                val a = index * PI * 2.0 / EXPLOSION_RING_SEGMENTS
                val b = (index + 1) * PI * 2.0 / EXPLOSION_RING_SEGMENTS
                val waveY = centerY + sin(a * 2.0 + ring) * radius * 0.08
                thinQuad(buffer, matrix, cos(a) * radius, waveY, sin(a) * radius, cos(b) * radius, waveY, sin(b) * radius, 0.022, (sin(local * PI) * 235).toInt(), TNT_FLASH_COLOR)
            }
        }
        val wingCount = entity.wings.size.coerceAtLeast(1)
        val smokePerWing = when (wingCount) {
            1 -> 30
            2 -> 14
            else -> 10
        }
        val smokeCount = SHARED_SMOKE_COUNT + wingCount * smokePerWing
        repeat(smokeCount) { index ->
            val delay = seededUnit(entity.animationSeed, 700 + index * 29) * SMOKE_MAX_DELAY_TICKS
            val lifetime = SMOKE_MIN_LIFETIME_TICKS + seededUnit(entity.animationSeed, 800 + index * 37) * SMOKE_LIFETIME_VARIANCE_TICKS
            val progress = ((elapsed - EXPLOSION_TICK - delay) / lifetime).coerceIn(0.0, 1.0)
            if (progress <= 0.0 || progress >= 1.0) return@repeat
            val phase = seededUnit(entity.animationSeed, 900 + index * 43) * PI * 2.0
            val travel = easeOut(progress)
            val isShared = index < SHARED_SMOKE_COUNT
            val wingIndex = if (isShared) -1 else (index - SHARED_SMOKE_COUNT) % wingCount
            val wingCenterX = if (isShared) 0.0 else formation.wingCenters[wingIndex]
            val spread = if (isShared) SMOKE_SHARED_SPREAD else SMOKE_WING_SPREAD
            val radialDistance = (0.45 + seededUnit(entity.animationSeed, 1200 + index * 59) * spread) * travel
            val localX = wingCenterX * travel + cos(phase) * radialDistance
            val localZ = sin(phase) * radialDistance * SMOKE_DEPTH_SCALE
            val rise = (SMOKE_MIN_RISE + seededUnit(entity.animationSeed, 1600 + index * 31) * SMOKE_RISE_VARIANCE) * travel
            val position = horizontalRelative(
                localX = localX,
                y = centerY + rise + sin(phase * 1.7) * radialDistance * 0.18,
                localZ = localZ,
                billboardRotation = billboardRotation,
            )
            renderSmokePuff(position, progress, index, billboardRotation, matrices, consumers)
        }
    }

    /**
     * 依進度與序號繪製單個 billboard 煙霧粒子。
     *
     * @param position 粒子世界位置。
     * @param progress 粒子生命週期進度。
     * @param index 決定粒子尺寸與顏色的穩定索引。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供煙霧貼圖頂點緩衝。
     */
    private fun renderSmokePuff(
        position: Vector3f,
        progress: Double,
        index: Int,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val appear = smoothStep((progress / SMOKE_APPEAR_FRACTION).coerceIn(0.0, 1.0))
        val disappear = 1.0 - smoothStep(((progress - SMOKE_FADE_START_FRACTION) / (1.0 - SMOKE_FADE_START_FRACTION)).coerceIn(0.0, 1.0))
        val alpha = (appear * disappear * SMOKE_MAX_ALPHA).toInt().coerceIn(0, SMOKE_MAX_ALPHA.toInt())
        if (alpha <= 1) return
        val sizeVariance = seededUnit(index.toLong(), 2300 + index * 17) * SMOKE_SIZE_VARIANCE
        val size = (SMOKE_START_SIZE + progress * SMOKE_GROWTH + sizeVariance).toFloat()
        matrices.pushPose()
        matrices.translate(position.x.toDouble(), position.y.toDouble(), position.z.toDouble())
        matrices.mulPose(billboardRotation)
        val entry = matrices.last()
        val smokeFrame = (progress * SMOKE_TEXTURES.size).toInt().coerceIn(0, SMOKE_TEXTURES.lastIndex)
        val buffer = consumers.getBuffer(RenderType.entityTranslucent(SMOKE_TEXTURES[smokeFrame]))
        val color = if (index % 4 == 0) EXPLOSION_WHITE_COLOR else SMOKE_COLOR
        texturedVertex(buffer, entry.pose(), entry, -size, -size, 0f, 0f, 1f, 15728880, alpha / 255.0, color)
        texturedVertex(buffer, entry.pose(), entry, size, -size, 0f, 1f, 1f, 15728880, alpha / 255.0, color)
        texturedVertex(buffer, entry.pose(), entry, size, size, 0f, 1f, 0f, 15728880, alpha / 255.0, color)
        texturedVertex(buffer, entry.pose(), entry, -size, size, 0f, 0f, 0f, 15728880, alpha / 255.0, color)
        matrices.popPose()
    }

    private companion object {
        val SMOKE_TEXTURES = Array(12) { frame -> resourceId("minecraft", "textures/particle/big_smoke_$frame.png") }
        const val EXPLOSION_TICK = WinCelebrationCinematicTimeline.EXPLOSION_START
        const val TABLE_SURFACE_HEIGHT = 0.005
        const val TNT_WORLD_SCALE = 0.8
        const val TNT_AIR_HEIGHT = 1.05
        const val TNT_MAX_PULSE = 0.08
        const val EXPLOSION_VISUAL_TICKS = 24.0
        const val SHARED_SMOKE_COUNT = 10
        const val SMOKE_MAX_DELAY_TICKS = 6.0
        const val SMOKE_MIN_LIFETIME_TICKS = 58.0
        const val SMOKE_LIFETIME_VARIANCE_TICKS = 12.0
        const val SMOKE_SHARED_SPREAD = 1.75
        const val SMOKE_WING_SPREAD = 1.05
        const val SMOKE_DEPTH_SCALE = 0.72
        const val SMOKE_MIN_RISE = 0.28
        const val SMOKE_RISE_VARIANCE = 0.72
        const val SMOKE_APPEAR_FRACTION = 0.12
        const val SMOKE_FADE_START_FRACTION = 0.42
        const val SMOKE_MAX_ALPHA = 190.0
        const val SMOKE_START_SIZE = 0.22
        const val SMOKE_GROWTH = 0.34
        const val SMOKE_SIZE_VARIANCE = 0.12
        const val EXPLOSION_RING_COUNT = 5
        const val EXPLOSION_RING_DELAY = 0.085
        const val EXPLOSION_RING_SEGMENTS = 24
        const val EXPLOSION_MAX_RADIUS = 1.75
        const val TNT_FLASH_COLOR = 0xFFF8F1
        const val SPARK_COLOR = 0xFFD45A
        const val EXPLOSION_WHITE_COLOR = 0xFFFDF5
        const val SMOKE_COLOR = 0xD8D8D8
    }
}
