package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.ShowcaseVisualLayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.BOB_HEIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.BOB_SPEED
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.ELYTRA_APPEAR_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.ELYTRA_FADE_END_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.ELYTRA_FADE_START_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.ELYTRA_OPEN_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.EQUIPMENT_FADE_END_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.easeOut
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.equipmentAppearance
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.equipmentVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.fadeScale
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.lerp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.smoothStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.tntFlashVisible
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.winningTileBobOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.winningTileTicksFromBottom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileItemRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileRenderAppearanceContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.cameraFacingRotation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.render
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setNormal
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setOverlay
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setUv
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.ShowcaseCardSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationCinematicTimeline
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistry
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.math.Axis
import net.minecraft.client.gui.Font
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.model.geom.ModelPart
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.block.BlockRenderDispatcher
import net.minecraft.client.renderer.entity.EntityRenderer
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.FastColor
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 繪製持久化役種 showcase：逐牌收束波紋、微幅抖動、鞘翅與懸浮煙火起飛、弧形展示翼及徽記光場。
 *
 * @param context Minecraft renderer factory 提供的 client context。
 * @property showcaseRegistry 解析各翼演出定義與標題資訊。
 * @property tileFaceRenderer 為展示牌面繪製共用標籤。
 * @property tileAppearanceResolver 依桌子目前公開規則解析牌組外觀。
 */
class WinCelebrationShowcaseEntityRenderer(
    context: EntityRendererProvider.Context,
    private val showcaseRegistry: WinCelebrationShowcaseRegistry,
    private val tileFaceRenderer: MahjongTileFaceRenderer,
    private val tileAppearanceResolver: ClientTileAppearanceResolver,
) : EntityRenderer<WinCelebrationShowcaseEntity>(context) {
    private val itemRenderer = context.itemRenderer
    private val blockRenderManager: BlockRenderDispatcher = context.blockRenderDispatcher
    private val textRenderer = context.font
    private val elytraRoot: ModelPart = context.bakeLayer(ModelLayers.ELYTRA)
    private val leftWing: ModelPart = elytraRoot.getChild("left_wing")
    private val rightWing: ModelPart = elytraRoot.getChild("right_wing")
    private val fireworkStack = ItemStack(Items.FIREWORK_ROCKET)
    private val tntStack = ItemStack(Items.TNT)
    private val flintAndSteelStack = ItemStack(Items.FLINT_AND_STEEL)

    override fun render(
        entity: WinCelebrationShowcaseEntity,
        yaw: Float,
        tickDelta: Float,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
    ) {
        if (!entity.displayConfirmed) return
        super.render(entity, yaw, tickDelta, matrices, vertexConsumers, light)
        val elapsed = entity.elapsedTicks(tickDelta)
        val duration = (entity.endGameTime - entity.startGameTime).toDouble()
        if (duration <= 0.0 || elapsed !in 0.0..<duration) return
        val appearance = TileRenderAppearanceContext(tileAppearanceResolver.resolve(entity.managedTableId))
        val fadeStart = duration - WinCelebrationShowcaseEntity.FADE_OUT_TICKS
        val billboardRotation = entityRenderDispatcher.cameraFacingRotation()
        val formation = ShowcaseFormationLayout(
            wingCardOrders = entity.wings.map { wing -> wing.cards.map { it.order } },
            includesWinningTile = entity.winningTileSnapshot != null,
            metrics = FORMATION_METRICS,
            wingCardGroups = entity.wings.map { wing -> wing.cards.map { it.group } },
        )
        val cardLayouts = buildCardLayouts(formation)
        renderTntCinematic(entity, formation, elapsed, billboardRotation, matrices, vertexConsumers, light)
        entity.wings.forEachIndexed { wingIndex, wing ->
            wing.cards.forEach { card ->
                val layout = cardLayouts[ShowcaseCardSlot.Hand(wingIndex, card.order)] ?: return@forEach
                renderCard(
                    entity = entity,
                    card = card,
                    wingIndex = wingIndex,
                    elapsed = elapsed,
                    fadeStart = fadeStart,
                    billboardRotation = billboardRotation,
                    matrices = matrices,
                    vertexConsumers = vertexConsumers,
                    light = light,
                    localTargetX = layout.targetX,
                    returnStart = layout.returnStart,
                    appearance = appearance,
                )
            }
        }
        renderWinningTile(entity, formation, cardLayouts, elapsed, fadeStart, billboardRotation, matrices, vertexConsumers, light, appearance)
        if (elapsed >= TITLE_REVEAL_START_TICK) {
            renderShowcaseCenter(entity, formation, elapsed, fadeStart, duration, billboardRotation, matrices, vertexConsumers, light)
        }
    }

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
    private fun renderTntCinematic(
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

    /**
     * 在共享舞台中央繪製權威和牌快照。缺少快照時於起飛後只繪製一張本地視覺代理。
     *
     * @param entity 提供和牌快照、時間與世界資訊的 showcase entity。
     * @param formation 最終牌組版面。
     * @param cardLayouts 各牌位的目標位置與歸位時間。
     * @param elapsed 演出已經過的 tick。
     * @param fadeStart 開始整體淡出的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供牌面及接觸波紋頂點緩衝。
     * @param light 世界光照值。
     * @param appearance 本次展示使用的公開牌組外觀。
     */
    private fun renderWinningTile(
        entity: WinCelebrationShowcaseEntity,
        formation: ShowcaseFormationLayout,
        cardLayouts: Map<ShowcaseCardSlot, CardLayout>,
        elapsed: Double,
        fadeStart: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
        appearance: TileRenderAppearanceContext,
    ) {
        entity.winningTileSnapshot?.let { winningTile ->
            // 有和牌張時，編隊的歸位順序必定包含它。
            val layout = cardLayouts.getValue(ShowcaseCardSlot.WinningTile)
            renderCard(
                entity = entity,
                card = ShowcaseCardSnapshot(
                    wingIndex = WINNING_TILE_WING_INDEX,
                    order = WINNING_TILE_ORDER,
                    assetKey = winningTile.assetKey,
                    startOffsetX = winningTile.startOffsetX,
                    startOffsetY = winningTile.startOffsetY,
                    startOffsetZ = winningTile.startOffsetZ,
                    startYaw = winningTile.startYaw,
                ),
                wingIndex = 0,
                elapsed = elapsed,
                fadeStart = fadeStart,
                billboardRotation = billboardRotation,
                matrices = matrices,
                vertexConsumers = consumers,
                light = light,
                localTargetX = layout.targetX,
                returnStart = layout.returnStart,
                winningTile = true,
                appearance = appearance,
            )
            return
        }
        if (elapsed < FLIGHT_END_TICK) return
        val fadeScale = if (elapsed < fadeStart) WINNING_TILE_SCALE else WINNING_TILE_SCALE * (1.0 - smoothStep((elapsed - fadeStart) / WinCelebrationShowcaseEntity.FADE_OUT_TICKS)).coerceAtLeast(0.0)
        matrices.pushPose()
        val localX = formation.winningTileX
        val offset = Vector3f(localX.toFloat(), 0.0f, 0.0f).rotate(billboardRotation)
        val fade = fadeScale(elapsed, fadeStart)
        val entranceProgress = ((elapsed - FLIGHT_END_TICK) / CARD_ENTRANCE_TICKS).coerceIn(0.0, 1.0)
        val entranceEase = easeOut(entranceProgress)
        val bob = if (entranceProgress >= 1.0) winningTileBobOffset(elapsed, fade) else 0.0
        if (entranceProgress >= 1.0) {
            renderWinningTileContactRipples(elapsed, fade, offset, matrices, consumers)
        }
        matrices.translate(
            offset.x.toDouble(),
            SHOWCASE_HEIGHT + WINNING_TILE_HEIGHT_OFFSET - (1.0 - entranceEase) * CARD_ENTRANCE_DROP + bob,
            offset.z.toDouble(),
        )
        matrices.mulPose(billboardRotation)
        matrices.translate(0.0, 0.0, WINNING_TILE_FORWARD_OFFSET)
        matrices.mulPose(Axis.YP.rotationDegrees((360.0 * easeOut(entranceEase)).toFloat()))
        if (entranceProgress >= 1.0) {
            matrices.mulPose(Axis.XP.rotationDegrees((sin((elapsed - FLIGHT_END_TICK - CARD_ENTRANCE_TICKS) * WINNING_TILE_PITCH_SPEED) * WINNING_TILE_PITCH_DEGREES).toFloat()))
        }
        val entranceBounce = 1.0 + sin(entranceProgress * PI) * CARD_ENTRANCE_BOUNCE
        val scale = (fadeScale * entranceBounce).toFloat()
        matrices.scale(scale, scale, scale)
        renderTile(
            assetKey = entity.winningTileAssetKey,
            backAppearanceId = null,
            appearance = appearance,
            mode = ItemDisplayContext.HEAD,
            light = light,
            matrices = matrices,
            consumers = consumers,
        )
        tileFaceRenderer.renderModelLabels(entity.winningTileAssetKey, matrices, consumers, light)
        matrices.popPose()
    }

    /**
     * 依固定演出時間軸定位並繪製單張手牌或和牌視覺牌。
     *
     * @param entity 提供演出 seed 與世界資訊的 showcase entity。
     * @param card 要繪製的卡片快照。
     * @param wingIndex 所屬翼索引。合成和牌張使用保留值。
     * @param elapsed 演出已經過的 tick。
     * @param fadeStart 開始淡出的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param vertexConsumers 提供牌面與特效頂點緩衝。
     * @param light 世界光照值。
     * @param localTargetX 編隊中的局部目標 X 座標。
     * @param returnStart 此牌開始歸位的 tick。
     * @param winningTile 此牌是否為和牌張。
     * @param appearance 本次展示使用的公開牌組外觀。
     */
    private fun renderCard(
        entity: WinCelebrationShowcaseEntity,
        card: ShowcaseCardSnapshot,
        wingIndex: Int,
        elapsed: Double,
        fadeStart: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        vertexConsumers: MultiBufferSource,
        light: Int,
        localTargetX: Double,
        returnStart: Double,
        winningTile: Boolean = false,
        appearance: TileRenderAppearanceContext,
    ) {
        val startX = card.startOffsetX
        val startY = card.startOffsetY
        val startZ = card.startOffsetZ
        val returnProgress = smoothStep(((elapsed - returnStart) / RETURN_DURATION_TICKS).coerceIn(0.0, 1.0))
        val seededPhase = seededUnit(entity.animationSeed, wingIndex * 97 + card.order * 13) * PI * 2.0
        val entranceStart = returnStart
        val entranceProgress = ((elapsed - entranceStart) / CARD_ENTRANCE_TICKS).coerceIn(0.0, 1.0)
        val entranceEase = easeOut(entranceProgress)

        val lift = easeOut(((elapsed - ARMING_START_TICK) / (LIFT_END_TICK - ARMING_START_TICK)).coerceIn(0.0, 1.0)) * LIFT_HEIGHT
        var x = startX
        var y = startY + lift
        var z = startZ
        if (elapsed >= FLIGHT_START_TICK) {
            val pose = flightPose(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed, billboardRotation, winningTile)
            x = pose.position.x.toDouble()
            y = pose.position.y.toDouble()
            z = pose.position.z.toDouble()
            if (elapsed < returnStart + RETURN_DURATION_TICKS) renderFlightTrail(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed, billboardRotation, matrices, vertexConsumers, light, winningTile)
        }
        val fade = fadeScale(elapsed, fadeStart)
        if (returnProgress >= 1.0) {
            val bob = if (entranceProgress >= 1.0) {
                if (winningTile) winningTileBobOffset(elapsed, fade) else sin((elapsed - SHOWCASE_START_TICK) * BOB_SPEED + seededPhase) * BOB_HEIGHT * fade
            } else {
                0.0
            }
            y = SHOWCASE_HEIGHT + if (winningTile) WINNING_TILE_HEIGHT_OFFSET else 0.0
            y += -(1.0 - entranceEase) * CARD_ENTRANCE_DROP + bob
        }

        if (winningTile && returnProgress >= 1.0) {
            val offset = Vector3f(localTargetX.toFloat(), 0.0f, 0.0f).rotate(billboardRotation)
            renderWinningTileContactRipples(elapsed, fade, offset, matrices, vertexConsumers)
        }

        if (elapsed in RIPPLE_START_TICK..<RIPPLE_END_TICK) {
            matrices.pushPose()
            matrices.translate(x, TABLE_RIPPLE_HEIGHT, z)
            renderExpandingRipples(elapsed, matrices, vertexConsumers)
            matrices.popPose()
        }
        matrices.pushPose()
        matrices.translate(x, y, z)
        val poseRotation = when {
            elapsed >= returnStart -> {
                val pose = flightPose(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed.coerceAtMost(returnStart + RETURN_DURATION_TICKS - 0.01), billboardRotation, winningTile)
                val impactRecovery = smoothStep(((returnProgress - EXPLOSION_IMPACT_FRACTION) / EXPLOSION_POSE_RECOVERY_FRACTION).coerceIn(0.0, 1.0))
                val arrival = smoothStep(((returnProgress - BILLBOARD_TRANSITION_START) / (1.0 - BILLBOARD_TRANSITION_START)).coerceIn(0.0, 1.0))
                blastFacingRotation(pose.position)
                    .slerp(flightRotation(pose.velocity), impactRecovery.toFloat())
                    .slerp(Quaternionf(billboardRotation), arrival.toFloat())
            }
            winningTile && elapsed in TNT_PLACEMENT_TICK..<WINNING_REJOIN_START_TICK -> Quaternionf(billboardRotation)
            winningTile && elapsed in WINNING_REJOIN_START_TICK..<WINNING_RETREAT_END_TICK -> {
                val progress = smoothStep((elapsed - WINNING_REJOIN_START_TICK) / (WINNING_RETREAT_END_TICK - WINNING_REJOIN_START_TICK)).toFloat()
                val pose = flightPose(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed, billboardRotation, true)
                Quaternionf(billboardRotation).slerp(flightRotation(pose.velocity), progress)
            }
            elapsed < STAND_START_TICK -> faceUpRotation(card.startYaw)
            elapsed < STAND_END_TICK -> {
                val progress = smoothStep((elapsed - STAND_START_TICK) / (STAND_END_TICK - STAND_START_TICK)).toFloat()
                faceUpRotation(card.startYaw).slerp(standingRotation(card.standYaw), progress)
            }
            elapsed < FLIGHT_START_TICK -> standingRotation(card.standYaw)
            else -> {
                val flightElapsed = elapsed.coerceIn(FLIGHT_START_TICK, FLIGHT_END_TICK - 0.01)
                val pose = flightPose(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, flightElapsed, billboardRotation, winningTile)
                val pathRotation = flightRotation(pose.velocity)
                val turnProgress = smoothStep(((elapsed - DEPARTURE_TURN_START_TICK) / DEPARTURE_TURN_DURATION_TICKS).coerceIn(0.0, 1.0))
                standingRotation(card.standYaw).slerp(
                    pathRotation,
                    turnProgress.toFloat(),
                )
            }
        }
        matrices.mulPose(poseRotation)
        if (elapsed >= returnStart) {
            matrices.mulPose(Axis.YP.rotationDegrees((360.0 * returnProgress).toFloat()))
        }
        if (winningTile && entranceProgress >= 1.0) {
            matrices.mulPose(Axis.XP.rotationDegrees((sin((elapsed - FLIGHT_END_TICK - CARD_ENTRANCE_TICKS) * WINNING_TILE_PITCH_SPEED) * WINNING_TILE_PITCH_DEGREES).toFloat()))
            matrices.translate(0.0, 0.0, WINNING_TILE_FORWARD_OFFSET)
        }
        if (elapsed >= returnStart) {
            val arrival = returnProgress
            val entranceBounce = 1.0 + sin(entranceProgress * PI) * CARD_ENTRANCE_BOUNCE
            val targetScale = if (winningTile) WINNING_TILE_SCALE else DISPLAY_CARD_SCALE
            val displayScale = (lerp(1.0, targetScale, arrival) * entranceBounce * fade).toFloat()
            matrices.scale(displayScale, displayScale, displayScale)
        }
        val recoil = if (elapsed in FIREWORK_USE_START_TICK..<FLIGHT_START_TICK) {
            sin((elapsed - FIREWORK_USE_START_TICK) / (FLIGHT_START_TICK - FIREWORK_USE_START_TICK) * PI) * RECOIL_DISTANCE
        } else {
            0.0
        }
        matrices.translate(0.0, 0.0, recoil)
        matrices.mulPose(Axis.XP.rotationDegrees((-recoil * 80.0).toFloat()))
        if (elapsed in SHAKE_START_TICK..<SHAKE_END_TICK) {
            val envelope = sin((elapsed - SHAKE_START_TICK) / (SHAKE_END_TICK - SHAKE_START_TICK) * PI)
            val phase = (elapsed - SHAKE_START_TICK) * SHAKE_OSCILLATIONS * PI * 2.0 / (SHAKE_END_TICK - SHAKE_START_TICK) + seededPhase
            matrices.mulPose(Axis.XP.rotationDegrees((sin(phase) * SHAKE_PITCH_DEGREES * envelope).toFloat()))
            matrices.mulPose(Axis.ZP.rotationDegrees((sin(phase * SHAKE_SECONDARY_FREQUENCY_RATIO + PI / 3.0) * SHAKE_SECONDARY_TILT_DEGREES * envelope).toFloat()))
        }
        if (card.backAppearanceId != null) {
            // 繞牌自身的縱軸翻面：平躺時牌背朝上，站起來後牌背朝向觀眾。
            matrices.pushPose()
            matrices.mulPose(Axis.YP.rotationDegrees(180.0f))
            renderTile(card.assetKey, card.backAppearanceId, appearance, ItemDisplayContext.HEAD, light, matrices, vertexConsumers)
            matrices.popPose()
        } else {
            renderTile(card.assetKey, null, appearance, ItemDisplayContext.HEAD, light, matrices, vertexConsumers)
            tileFaceRenderer.renderModelLabels(card.assetKey, matrices, vertexConsumers, light)
        }
        if (elapsed in ELYTRA_APPEAR_TICK..<ELYTRA_FADE_END_TICK) {
            renderElytra(elapsed, matrices, vertexConsumers, light)
        }
        if (elapsed in FIREWORK_APPEAR_TICK..<EQUIPMENT_FADE_END_TICK) {
            renderHeldFirework(elapsed, card.order, matrices, vertexConsumers, light, entity)
            if (winningTile) renderWinningTileHeldItem(elapsed, matrices, vertexConsumers, light, entity)
        }
        if (elapsed in FIREWORK_USE_START_TICK..<FIREWORK_FLAME_END_TICK) {
            renderIgnition(elapsed, matrices, vertexConsumers)
        }
        matrices.popPose()
    }

    /**
     * 繪製貼在牌背的原版鞘翅，並依時間軸調整展開。抵達且完成 billboard 後才收攏、縮小並淡出。
     *
     * @param elapsed 演出已經過的 tick。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供鞘翅頂點緩衝。
     * @param light 世界光照值。
     */
    private fun renderElytra(elapsed: Double, matrices: PoseStack, consumers: MultiBufferSource, light: Int) {
        val open = when {
            elapsed < ELYTRA_OPEN_TICK -> 0.0
            elapsed < FIREWORK_USE_START_TICK -> smoothStep((elapsed - ELYTRA_OPEN_TICK) / (FIREWORK_USE_START_TICK - ELYTRA_OPEN_TICK))
            elapsed < ELYTRA_FADE_START_TICK -> 1.0
            else -> 1.0 - smoothStep((elapsed - ELYTRA_FADE_START_TICK) / (ELYTRA_FADE_END_TICK - ELYTRA_FADE_START_TICK))
        }
        leftWing.yRot = (0.08 * (1.0 - open)).toFloat()
        rightWing.yRot = -leftWing.yRot
        leftWing.zRot = (-0.10 - open * 0.58).toFloat()
        rightWing.zRot = -leftWing.zRot
        leftWing.xRot = (0.52 * (1.0 - open) + ELYTRA_FLIGHT_PITCH * open).toFloat()
        rightWing.xRot = leftWing.xRot
        val visibility = equipmentVisibility(elapsed)
        val appearance = equipmentAppearance(elapsed)
        val scale = visibility * lerp(EQUIPMENT_APPEAR_START_SCALE, 1.0, appearance)
        matrices.pushPose()
        matrices.translate(0.0, ELYTRA_ROOT_Y, ELYTRA_BACK_Z)
        matrices.mulPose(Axis.ZP.rotationDegrees(180.0f))
        matrices.scale((ELYTRA_SCALE * scale).toFloat(), (ELYTRA_SCALE * scale).toFloat(), (ELYTRA_SCALE * scale).toFloat())
        val buffer = consumers.getBuffer(RenderType.entityTranslucent(ELYTRA_TEXTURE))
        elytraRoot.render(matrices, buffer, light, OverlayTexture.NO_OVERLAY, FastColor.ARGB32.color((appearance * visibility * 255).roundToInt().coerceIn(0, 255), 255, 255, 255))
        matrices.popPose()
    }

    /**
     * 繪製卡片手持的煙火，以左手握持點為樞紐快速擺動，不以前後平移模仿使用動作。
     *
     * @param elapsed 演出已經過的 tick。
     * @param order 卡片的穩定順序索引。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供物品模型頂點緩衝。
     * @param light 世界光照值。
     * @param entity 提供手持高度變化 seed 與世界資訊。
     */
    private fun renderHeldFirework(
        elapsed: Double,
        order: Int,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
        entity: WinCelebrationShowcaseEntity,
    ) {
        val heightOffset = seededUnit(entity.animationSeed, order * 31) * 0.025
        val useProgress = ((elapsed - FIREWORK_USE_START_TICK) / (FIREWORK_SETTLE_END_TICK - FIREWORK_USE_START_TICK)).coerceIn(0.0, 1.0)
        val armSwing = if (elapsed in FIREWORK_USE_START_TICK..<FIREWORK_SETTLE_END_TICK) sin(sqrt(useProgress) * PI) else 0.0
        val visibility = equipmentVisibility(elapsed)
        val appearance = equipmentAppearance(elapsed)
        val scale = visibility * lerp(EQUIPMENT_APPEAR_START_SCALE, 1.0, appearance)
        matrices.pushPose()
        matrices.translate(LEFT_HAND_X, RIGHT_HAND_Y + heightOffset, RIGHT_HAND_Z)
        matrices.translate(0.0, -FIREWORK_GRIP_OFFSET, 0.0)
        matrices.mulPose(Axis.ZP.rotationDegrees((armSwing * FIREWORK_SWING_ROLL).toFloat()))
        matrices.mulPose(Axis.XP.rotationDegrees((armSwing * FIREWORK_SWING_PITCH).toFloat()))
        matrices.translate(0.0, FIREWORK_GRIP_OFFSET, 0.0)
        matrices.mulPose(Axis.XP.rotationDegrees(FIREWORK_HOLD_PITCH.toFloat()))
        matrices.scale((FIREWORK_ITEM_SCALE * scale).toFloat(), (FIREWORK_ITEM_SCALE * scale).toFloat(), (FIREWORK_ITEM_SCALE * scale).toFloat())
        itemRenderer.renderStatic(fireworkStack, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, matrices, consumers, entity.level(), order + 4000)
        matrices.popPose()
    }

    /**
     * 繪製和牌張依序拿取 TNT、完成放置交接，再改拿打火石點燃的手持物品。
     *
     * @param elapsed 演出已經過的 tick。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供物品模型頂點緩衝。
     * @param light 世界光照值。
     * @param entity 提供世界資訊的 showcase entity。
     */
    private fun renderWinningTileHeldItem(
        elapsed: Double,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
        entity: WinCelebrationShowcaseEntity,
    ) {
        if (elapsed !in TNT_APPROACH_TICK..<WINNING_RETURN_TICK) return
        val holdingTnt = elapsed < TOOL_SWAP_TICK
        val appearance = if (holdingTnt) {
            smoothStep(((elapsed - TNT_APPROACH_TICK) / TNT_HELD_APPEAR_TICKS).coerceIn(0.0, 1.0)) *
                (1.0 - smoothStep(((elapsed - TNT_PLACEMENT_TICK) / TNT_HANDOFF_TICKS).coerceIn(0.0, 1.0)))
        } else {
            smoothStep(((elapsed - TOOL_SWAP_TICK) / FLINT_APPEAR_TICKS).coerceIn(0.0, 1.0)) *
                (1.0 - smoothStep(((elapsed - FLINT_FADE_TICK) / (WINNING_RETURN_TICK - FLINT_FADE_TICK)).coerceIn(0.0, 1.0)))
        }
        if (appearance <= 0.001) return
        val useProgress = ((elapsed - IGNITION_TICK) / (FUSE_TICK - IGNITION_TICK)).coerceIn(0.0, 1.0)
        val swing = if (elapsed in IGNITION_TICK..<FUSE_TICK) sin(useProgress * PI) else 0.0
        val placement = if (holdingTnt) smoothStep(((elapsed - TNT_PLACEMENT_TICK) / TNT_HANDOFF_TICKS).coerceIn(0.0, 1.0)) else 0.0
        matrices.pushPose()
        matrices.translate(
            RIGHT_HAND_X + placement * (WINNING_PLACEMENT_SIDE_OFFSET - RIGHT_HAND_X) + swing * FLINT_REACH_SIDE,
            RIGHT_HAND_Y - placement * 0.05 + swing * 0.025,
            RIGHT_HAND_Z - placement * WINNING_PLACEMENT_FORWARD - swing * FLINT_REACH_FORWARD,
        )
        matrices.mulPose(Axis.ZP.rotationDegrees((-18.0 - swing * 62.0).toFloat()))
        matrices.mulPose(Axis.XP.rotationDegrees((-22.0 - placement * 28.0).toFloat()))
        val itemScale = (if (holdingTnt) HELD_TNT_SCALE else FLINT_ITEM_SCALE) * appearance
        matrices.scale(itemScale.toFloat(), itemScale.toFloat(), itemScale.toFloat())
        itemRenderer.renderStatic(if (holdingTnt) tntStack else flintAndSteelStack, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY, matrices, consumers, entity.level(), 6100)
        matrices.popPose()
    }

    /**
     * 依時間展開牌張起飛時逐環向外擴散的水平波紋。最後一環在牌完成轉正時淡出。
     *
     * @param elapsed 演出已經過的 tick。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供波紋頂點緩衝。
     */
    private fun renderExpandingRipples(elapsed: Double, matrices: PoseStack, consumers: MultiBufferSource) {
        repeat(RIPPLE_COUNT) { ring ->
            val age = elapsed - RIPPLE_START_TICK - ring * RIPPLE_DELAY_TICKS
            val local = (age / RIPPLE_DURATION_TICKS).coerceIn(0.0, 1.0)
            if (local <= 0.0 || local >= 1.0) return@repeat
            val radius = lerp(RIPPLE_START_RADIUS, RIPPLE_END_RADIUS, smoothStep(local))
            val alpha = (sin(local * PI) * 150.0).toInt()
            val buffer = consumers.getBuffer(RenderType.lightning())
            val matrix = matrices.last().pose()
            repeat(RIPPLE_SEGMENTS) { index ->
                val a = index * PI * 2.0 / RIPPLE_SEGMENTS
                val b = (index + 1) * PI * 2.0 / RIPPLE_SEGMENTS
                thinQuad(
                    buffer = buffer,
                    matrix = matrix,
                    ax = cos(a) * radius,
                    ay = RIPPLE_Y_OFFSET,
                    az = sin(a) * radius,
                    bx = cos(b) * radius,
                    by = RIPPLE_Y_OFFSET,
                    bz = sin(b) * radius,
                    width = 0.003,
                    alpha = alpha,
                )
            }
        }
    }

    /**
     * 由絕對時間與 seed 重建飛行位置，讓重載後的亂序飛行與拖尾仍保持一致。
     *
     * @param entity 提供演出 seed 的 showcase entity。
     * @param card 牌張的起始快照。
     * @param wingIndex 所屬翼索引。
     * @param startX 起始 X 座標。
     * @param startY 起始 Y 座標。
     * @param startZ 起始 Z 座標。
     * @param localTargetX 最終編隊目標 X 座標。
     * @param returnStart 開始歸位的 tick。
     * @param elapsed 要取樣的位置時間。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param winningTile 此牌是否為和牌張。
     * @return 該時間點的位置及飛行切線方向。
     */
    private fun flightPose(
        entity: WinCelebrationShowcaseEntity,
        card: ShowcaseCardSnapshot,
        wingIndex: Int,
        startX: Double,
        startY: Double,
        startZ: Double,
        localTargetX: Double,
        returnStart: Double,
        elapsed: Double,
        billboardRotation: Quaternionf,
        winningTile: Boolean,
    ): FlightPose {
        val now = flightPosition(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed, billboardRotation, winningTile)
        val next = flightPosition(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed + 0.2, billboardRotation, winningTile)
        val velocity = Vector3f(next).sub(now)
        if (velocity.lengthSquared() < 0.000001f) velocity.set(0.0f, 0.0f, 1.0f)
        return FlightPose(now, velocity.normalize())
    }

    /**
     * 由演出 seed 與時間重建牌張在起飛、環繞、爆炸及歸位階段的位置。
     *
     * @param entity 提供演出 seed 的 showcase entity。
     * @param card 牌張的起始快照。
     * @param wingIndex 所屬翼索引。
     * @param startX 起始 X 座標。
     * @param startY 起始 Y 座標。
     * @param startZ 起始 Z 座標。
     * @param localTargetX 最終編隊目標 X 座標。
     * @param returnStart 開始歸位的 tick。
     * @param elapsed 要取樣的位置時間。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param winningTile 此牌是否為和牌張。
     * @return 指定時間的世界座標位置。
     */
    private fun flightPosition(
        entity: WinCelebrationShowcaseEntity,
        card: ShowcaseCardSnapshot,
        wingIndex: Int,
        startX: Double,
        startY: Double,
        startZ: Double,
        localTargetX: Double,
        returnStart: Double,
        elapsed: Double,
        billboardRotation: Quaternionf,
        winningTile: Boolean,
    ): Vector3f {
        val target = horizontalRelative(localTargetX, SHOWCASE_HEIGHT + if (winningTile) WINNING_TILE_HEIGHT_OFFSET else 0.0, 0.0, billboardRotation)
        val seedA = seededUnit(entity.animationSeed, wingIndex * 211 + card.order * 71)
        val seedB = seededUnit(entity.animationSeed, wingIndex * 263 + card.order * 89)
        val start = Vector3f(startX.toFloat(), (startY + LIFT_HEIGHT).toFloat(), startZ.toFloat())
        val orbit = orbitPosition(entity, wingIndex, card.order, elapsed, billboardRotation, winningTile)
        val departure = initialDepartureDirection(startX, startZ, card.standYaw)
        if (elapsed < BOOST_END_TICK) {
            val progress = ((elapsed - FLIGHT_START_TICK) / (BOOST_END_TICK - FLIGHT_START_TICK)).coerceIn(0.0, 1.0)
            val fastStart = progress * (2.0 - BOOST_DECELERATION * progress) / (2.0 - BOOST_DECELERATION)
            return Vector3f(start)
                .add(Vector3f(departure).mul((fastStart * BOOST_DISTANCE).toFloat()))
                .add(0.0f, (fastStart * BOOST_RISE).toFloat(), 0.0f)
        }
        if (elapsed < ORBIT_ENTRY_END_TICK) {
            val progress = ((elapsed - BOOST_END_TICK) / (ORBIT_ENTRY_END_TICK - BOOST_END_TICK)).coerceIn(0.0, 1.0)
            val duration = ORBIT_ENTRY_END_TICK - BOOST_END_TICK
            val boostEnd = Vector3f(start).add(Vector3f(departure).mul(BOOST_DISTANCE.toFloat())).add(0.0f, BOOST_RISE.toFloat(), 0.0f)
            val orbitEntry = orbitPosition(entity, wingIndex, card.order, ORBIT_ENTRY_END_TICK, billboardRotation, winningTile)
            val orbitNext = orbitPosition(entity, wingIndex, card.order, ORBIT_ENTRY_END_TICK + 0.2, billboardRotation, winningTile)
            val startTangent = Vector3f(departure).mul((BOOST_END_FORWARD_VELOCITY * duration).toFloat())
                .add(0.0f, (BOOST_END_RISE_VELOCITY * duration).toFloat(), 0.0f)
            val endTangent = Vector3f(orbitNext).sub(orbitEntry).mul((duration / 0.2).toFloat())
            val curved = hermite(boostEnd, orbitEntry, startTangent, endTangent, progress)
            val envelope = sin(progress * PI)
            val right = horizontalRelative(1.0, 0.0, 0.0, billboardRotation)
            val forward = horizontalRelative(0.0, 0.0, 1.0, billboardRotation)
            val turningEnvelope = smoothStep((progress * 1.35).coerceIn(0.0, 1.0)) * envelope * envelope
            return curved.add(right.mul((sin(progress * PI * (1.2 + seedA * 0.5) + seedB * PI) * turningEnvelope * (0.20 + seedA * 0.22)).toFloat()))
                .add(forward.mul((cos(progress * PI * (1.1 + seedB * 0.35)) * turningEnvelope * 0.18).toFloat()))
                .add(0.0f, (turningEnvelope * (0.16 + seedB * 0.18)).toFloat(), 0.0f)
        }
        if (winningTile && elapsed in TNT_APPROACH_TICK..<WINNING_RETREAT_END_TICK) {
            val placementPose = horizontalRelative(-WINNING_PLACEMENT_SIDE_OFFSET, WINNING_PLACEMENT_HEIGHT, WINNING_PLACEMENT_FORWARD, billboardRotation)
            if (elapsed < TNT_PLACEMENT_TICK) {
                val approach = smoothStep(((elapsed - TNT_APPROACH_TICK) / (TNT_PLACEMENT_TICK - TNT_APPROACH_TICK)).coerceIn(0.0, 1.0))
                val approachOrigin = orbitPosition(entity, wingIndex, card.order, TNT_APPROACH_TICK, billboardRotation, true)
                return Vector3f(approachOrigin).lerp(placementPose, approach.toFloat()).add(0.0f, (sin(approach * PI) * 0.12).toFloat(), 0.0f)
            }
            if (elapsed < FUSE_TICK) return Vector3f(placementPose).add(0.0f, (sin(elapsed * 0.35) * 0.008).toFloat(), 0.0f)
            val recoilPose = horizontalRelative(-WINNING_PLACEMENT_SIDE_OFFSET, WINNING_PLACEMENT_HEIGHT + WINNING_RECOIL_RISE, WINNING_PLACEMENT_FORWARD + WINNING_RECOIL_DISTANCE, billboardRotation)
            if (elapsed < WINNING_REJOIN_START_TICK) {
                val recoil = easeOut(((elapsed - FUSE_TICK) / (WINNING_REJOIN_START_TICK - FUSE_TICK)).coerceIn(0.0, 1.0))
                return Vector3f(placementPose).lerp(recoilPose, recoil.toFloat())
            }
            val rejoin = ((elapsed - WINNING_REJOIN_START_TICK) / (WINNING_RETREAT_END_TICK - WINNING_REJOIN_START_TICK)).coerceIn(0.0, 1.0)
            val duration = WINNING_RETREAT_END_TICK - WINNING_REJOIN_START_TICK
            val orbitEntry = orbitPosition(entity, wingIndex, card.order, WINNING_RETREAT_END_TICK, billboardRotation, true)
            val orbitNext = orbitPosition(entity, wingIndex, card.order, WINNING_RETREAT_END_TICK + 0.2, billboardRotation, true)
            val endTangent = Vector3f(orbitNext).sub(orbitEntry).mul((duration / 0.2).toFloat())
            val curved = hermite(recoilPose, orbitEntry, Vector3f(), endTangent, rejoin)
            return curved.add(0.0f, (sin(rejoin * PI) * sin(rejoin * PI) * WINNING_REJOIN_ARC).toFloat(), 0.0f)
        }
        if (elapsed < returnStart) return orbit
        val returnProgress = smoothStep(((elapsed - returnStart) / RETURN_DURATION_TICKS).coerceIn(0.0, 1.0))
        val returnOrigin = orbitPosition(entity, wingIndex, card.order, returnStart, billboardRotation, winningTile)
        val radial = Vector3f(returnOrigin.x, 0.0f, returnOrigin.z)
        if (radial.lengthSquared() < 0.000001f) radial.set((seedA - 0.5).toFloat(), 0.0f, (seedB - 0.5).toFloat())
        radial.normalize()
        val blastDistance = EXPLOSION_CARD_PUSH_MIN + seedB * EXPLOSION_CARD_PUSH_VARIANCE
        val blastPoint = Vector3f(returnOrigin).add(Vector3f(radial).mul(blastDistance.toFloat())).add(0.0f, ((seedA - 0.35) * EXPLOSION_IMPACT_HEIGHT_VARIANCE).toFloat(), 0.0f)
        if (returnProgress < EXPLOSION_IMPACT_FRACTION) {
            val impact = easeOut(returnProgress / EXPLOSION_IMPACT_FRACTION)
            return Vector3f(returnOrigin).lerp(blastPoint, impact.toFloat())
        }
        val travel = smoothStep(((returnProgress - EXPLOSION_IMPACT_FRACTION) / (1.0 - EXPLOSION_IMPACT_FRACTION)).coerceIn(0.0, 1.0))
        val result = Vector3f(blastPoint).lerp(target, travel.toFloat())
        val arc = sin(travel * PI) * (EXPLOSION_CARD_ARC_MIN + seedA * EXPLOSION_CARD_ARC_VARIANCE)
        return result.add(0.0f, arc.toFloat(), 0.0f)
    }

    /**
     * 為指定牌張計算由 seed 決定的環繞軌道位置。
     *
     * @param entity 提供演出 seed 的 showcase entity。
     * @param wingIndex 所屬翼索引。
     * @param order 牌張在翼中的順序。
     * @param elapsed 演出已經過的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param winningTile 此牌是否為和牌張。
     * @return 該時間點的世界座標位置。
     */
    private fun orbitPosition(entity: WinCelebrationShowcaseEntity, wingIndex: Int, order: Int, elapsed: Double, billboardRotation: Quaternionf, winningTile: Boolean): Vector3f {
        val salt = wingIndex * 67 + order * 19 + if (winningTile) 701 else 0
        val wingCount = entity.wings.size.coerceAtLeast(1)
        val directionOffset = (seededUnit(entity.animationSeed, wingIndex * 137 + 29) * 3.0).toInt()
        val counterClockwise = if (winningTile) {
            (wingIndex + directionOffset) % 2 == 0
        } else {
            (order + wingIndex + directionOffset) % 3 == 0
        }
        val direction = if (counterClockwise) -1.0 else 1.0
        val phase = elapsed * ORBIT_SPEED * direction + seededUnit(entity.animationSeed, salt) * PI * 2.0 + wingIndex * PI * 2.0 / wingCount
        val directionLane = if (counterClockwise) 1.0 else 0.0
        val radius = 0.88 + wingIndex * 0.16 + directionLane * 0.13 + seededUnit(entity.animationSeed, salt + 11) * 0.22
        val heightLane = (order + wingIndex) % 3
        val height = 1.26 + wingIndex * 0.12 + directionLane * 0.09 + heightLane * 0.055 + sin(phase * 1.7) * 0.13
        val flattening = if (counterClockwise) 0.68 else 0.60
        return horizontalRelative(cos(phase) * radius, height, sin(phase) * radius * flattening, billboardRotation)
    }

    /**
     * 將面板局部水平座標依 camera billboard 的水平朝向轉成世界方向，保留指定高度且不受抬頭傾斜影響。
     *
     * @param localX 面板局部右方位移。
     * @param y 世界垂直座標。
     * @param localZ 面板局部前方位移。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @return 對應的世界座標向量。
     */
    private fun horizontalRelative(localX: Double, y: Double, localZ: Double, billboardRotation: Quaternionf): Vector3f {
        val right = Vector3f(1.0f, 0.0f, 0.0f).rotate(billboardRotation).setComponent(1, 0.0f)
        val forward = Vector3f(0.0f, 0.0f, 1.0f).rotate(billboardRotation).setComponent(1, 0.0f)
        if (right.lengthSquared() < 0.000001f) right.set(1.0f, 0.0f, 0.0f) else right.normalize()
        if (forward.lengthSquared() < 0.000001f) forward.set(0.0f, 0.0f, 1.0f) else forward.normalize()
        return right.mul(localX.toFloat()).add(forward.mul(localZ.toFloat())).add(0.0f, y.toFloat(), 0.0f)
    }

    /**
     * 每幀為所有牌位建立共用的最終 X 座標與錯開歸位時間，供目標位置及歸位起點共用。
     *
     * @param formation 最終編隊版面與歸位順序。
     * @return 以牌位為鍵的目標位置及歸位時間。
     */
    private fun buildCardLayouts(formation: ShowcaseFormationLayout): Map<ShowcaseCardSlot, CardLayout> = formation.returnOrder.withIndex().associate { (rank, slot) ->
        slot to CardLayout(formation.targetX(slot), WinCelebrationCinematicTimeline.returnStartTick(rank, formation.returnOrder.size))
    }

    /**
     * 取得使牌張長軸沿路徑切線、牌面平面與飛行方向平行的旋轉。
     *
     * @param velocity 飛行方向向量。
     * @return 將模型上方向旋至飛行方向的旋轉。
     */
    private fun flightRotation(velocity: Vector3f): Quaternionf = Quaternionf().rotationTo(Vector3f(0.0f, 1.0f, 0.0f), Vector3f(velocity).normalize())

    /**
     * 取得爆炸初段使牌背朝爆心、牌面朝外並以直立姿態被推出的旋轉。
     *
     * @param position 牌張相對爆心的位置。
     * @return 將模型正面轉向外側的旋轉。
     */
    private fun blastFacingRotation(position: Vector3f): Quaternionf {
        val outward = Vector3f(position.x, 0.0f, position.z)
        if (outward.lengthSquared() < 0.000001f) outward.set(0.0f, 0.0f, 1.0f) else outward.normalize()
        return Quaternionf().rotationTo(Vector3f(0.0f, 0.0f, 1.0f), outward.negate())
    }

    /**
     * 計算牌張離開桌心的起始方向。通常沿桌心至自身的放射方向，位置退化時以原始 yaw 備援。
     *
     * @param startX 牌張起始 X 座標。
     * @param startZ 牌張起始 Z 座標。
     * @param startYaw 牌張起始 yaw 角度。
     * @return 正規化的水平離桌方向。
     */
    private fun initialDepartureDirection(startX: Double, startZ: Double, startYaw: Float): Vector3f {
        val direction = Vector3f(startX.toFloat(), 0.0f, startZ.toFloat())
        if (direction.lengthSquared() < 0.000001f) {
            val yaw = Math.toRadians(startYaw.toDouble())
            direction.set(-sin(yaw).toFloat(), 0.0f, cos(yaw).toFloat())
        }
        return direction.normalize()
    }

    /**
     * 將站立姿態旋轉為平躺且牌面朝上的姿態。
     *
     * @param yaw 牌張原始 yaw 角度。
     * @return 平躺牌面朝上的模型旋轉。
     */
    private fun faceUpRotation(yaw: Float): Quaternionf = standingRotation(yaw).rotateX(Math.toRadians(90.0).toFloat())

    /**
     * 建立牌張站立並朝向觀眾的水平旋轉。
     *
     * @param yaw 牌張原始 yaw 角度。
     * @return 站立姿態的模型旋轉。
     */
    private fun standingRotation(yaw: Float): Quaternionf = Quaternionf().rotateY(Math.toRadians((-yaw + 180.0f).toDouble()).toFloat())

    /**
     * 取數個過去位置構成彎曲的短尾跡。核心靠近牌最亮，尾端逐步淡出。
     *
     * @param entity 提供演出 seed 的 showcase entity。
     * @param card 牌張起始快照。
     * @param wingIndex 所屬翼索引。
     * @param startX 起始 X 座標。
     * @param startY 起始 Y 座標。
     * @param startZ 起始 Z 座標。
     * @param localTargetX 編隊目標 X 座標。
     * @param returnStart 開始歸位的 tick。
     * @param elapsed 演出已經過的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供拖尾貼圖頂點緩衝。
     * @param light 世界光照值。
     * @param winningTile 此牌是否為和牌張。
     */
    private fun renderFlightTrail(
        entity: WinCelebrationShowcaseEntity,
        card: ShowcaseCardSnapshot,
        wingIndex: Int,
        startX: Double,
        startY: Double,
        startZ: Double,
        localTargetX: Double,
        returnStart: Double,
        elapsed: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
        winningTile: Boolean,
    ) {
        val buffer = consumers.getBuffer(RenderType.entityTranslucent(GLOW_TEXTURE))
        val entry = matrices.last()
        var previous = flightPosition(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed, billboardRotation, winningTile)
        val segmentCount = when {
            entity.wings.size >= 3 -> 3
            elapsed in ORBIT_BUILDUP_TICK..<FORMATION_RETURN_TICK -> 4
            else -> TRAIL_SEGMENTS
        }
        repeat(segmentCount) { index ->
            val sampleElapsed = elapsed - (index + 1) * TRAIL_SAMPLE_TICKS
            if (sampleElapsed < FLIGHT_START_TICK) return@repeat
            val point = flightPosition(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, sampleElapsed, billboardRotation, winningTile)
            val strength = 1.0 - index.toDouble() / segmentCount
            val color = if (winningTile) WINNING_TILE_TRAIL_COLOR else CARD_TRAIL_COLOR
            texturedThinQuad(buffer, entry.pose(), entry, previous, point, 0.004 + strength * 0.009, (strength * 175).toInt(), light, color)
            previous = point
        }
    }

    /**
     * 沿兩點之間繪製帶有貼圖座標與光照的窄四邊形。
     *
     * @param buffer 接收頂點的 consumer。
     * @param matrix 頂點位置矩陣。
     * @param normal 轉換頂點法線的姿勢。
     * @param start 線段起點。
     * @param end 線段終點。
     * @param width 四邊形半寬。
     * @param alpha 頂點透明度。
     * @param light 頂點光照值。
     * @param color RGB 顏色。
     */
    private fun texturedThinQuad(buffer: VertexConsumer, matrix: Matrix4f, normal: PoseStack.Pose, start: Vector3f, end: Vector3f, width: Double, alpha: Int, light: Int, color: Int) {
        val dx = end.x - start.x
        val dz = end.z - start.z
        val length = sqrt((dx * dx + dz * dz).toDouble()).coerceAtLeast(0.0001)
        val ox = (-dz / length * width).toFloat()
        val oz = (dx / length * width).toFloat()
        fun vertex(point: Vector3f, sideX: Float, sideZ: Float, u: Float, v: Float) {
            buffer.addVertex(matrix, point.x + sideX, point.y, point.z + sideZ)
                .setColor(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, alpha.coerceIn(0, 255))
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(normal, 0.0f, 1.0f, 0.0f)
                .finishVertex()
        }
        vertex(start, -ox, -oz, 0.0f, 1.0f)
        vertex(start, ox, oz, 1.0f, 1.0f)
        vertex(end, ox, oz, 1.0f, 0.0f)
        vertex(end, -ox, -oz, 0.0f, 0.0f)
    }

    /**
     * 繪製煙火推出後短暫出現的白黃色點火十字。
     *
     * @param elapsed 演出已經過的 tick。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供火花頂點緩衝。
     */
    private fun renderIgnition(elapsed: Double, matrices: PoseStack, consumers: MultiBufferSource) {
        val progress = ((elapsed - FIREWORK_USE_START_TICK) / (FIREWORK_FLAME_END_TICK - FIREWORK_USE_START_TICK)).coerceIn(0.0, 1.0)
        val alpha = ((1.0 - progress) * 220.0).toInt()
        val length = 0.035 + progress * 0.11
        val matrix = matrices.last().pose()
        val buffer = consumers.getBuffer(RenderType.lightning())
        thinQuad(buffer, matrix, LEFT_HAND_X, RIGHT_HAND_Y, RIGHT_HAND_Z, LEFT_HAND_X, RIGHT_HAND_Y - length, RIGHT_HAND_Z, 0.012, alpha)
        thinQuad(buffer, matrix, LEFT_HAND_X - length / 2.0, RIGHT_HAND_Y - 0.03, RIGHT_HAND_Z, LEFT_HAND_X + length / 2.0, RIGHT_HAND_Y - 0.03, RIGHT_HAND_Z, 0.008, alpha)
    }

    /**
     * 繪製中央金紅色抵達光場、徽記 billboard、各翼標題圖片及本地化役名。
     *
     * @param entity 提供翼資料與演出 seed 的 showcase entity。
     * @param formation 提供各翼置中位置的最終編隊。
     * @param elapsed 演出已經過的 tick。
     * @param fadeStart 整體淡出開始 tick。
     * @param duration 演出總長度。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供光場及圖片頂點緩衝。
     * @param light 世界光照值。
     */
    private fun renderShowcaseCenter(
        entity: WinCelebrationShowcaseEntity,
        formation: ShowcaseFormationLayout,
        elapsed: Double,
        fadeStart: Double,
        duration: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        val definition = entity.wings.firstNotNullOfOrNull { showcaseRegistry.find(it.cueKey) }
        val fade = when {
            elapsed < fadeStart -> 1.0
            else -> 1.0 - ((elapsed - fadeStart) / (duration - fadeStart)).coerceIn(0.0, 1.0)
        }
        val buffer = consumers.getBuffer(RenderType.lightning())
        val matrix = matrices.last().pose()
        // 內建舞台不繪製中央 Halo；registry 仍保留該宣告值，讓 extension API 維持相容。
        if (definition != null && elapsed >= SHOWCASE_START_TICK && ShowcaseVisualLayer.SparkField in definition.layers) {
            repeat(18) { index ->
                val phase = elapsed * 0.035 + seededUnit(entity.animationSeed, index * 47) * PI * 2.0
                val radius = 0.45 + seededUnit(entity.animationSeed, index * 83) * 0.65
                val x = cos(phase + index) * radius
                val z = sin(phase + index) * radius
                val y = SHOWCASE_HEIGHT + ((elapsed * 0.025 + index * 0.173) % 0.75)
                thinQuad(buffer, matrix, x, y, z, x, y + 0.035, z, 0.006, (fade * 150).toInt(), definition.palette.accent)
            }
        }
        entity.wings.forEachIndexed { index, wing ->
            val wingDefinition = showcaseRegistry.find(wing.cueKey) ?: return@forEachIndexed
            renderTitleImage(
                definition = wingDefinition,
                elapsed = elapsed,
                fade = fade,
                localCenterX = formation.wingCenters[index],
                billboardRotation = billboardRotation,
                matrices = matrices,
                consumers = consumers,
            )
            renderTitleText(
                definition = wingDefinition,
                elapsed = elapsed,
                fade = fade,
                localCenterX = formation.wingCenters[index],
                billboardRotation = billboardRotation,
                matrices = matrices,
                consumers = consumers,
                light = light,
            )
        }
    }

    /**
     * 在指定翼上方繪製透明橫版書法役名圖片，並播放 reveal 縮放。
     *
     * @param definition 此翼的演出定義。
     * @param elapsed 演出已經過的 tick。
     * @param fade 整體顯示透明度。
     * @param localCenterX 此翼中心的面板局部 X 座標。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供標題貼圖頂點緩衝。
     */
    private fun renderTitleImage(
        definition: WinCelebrationShowcaseDefinition,
        elapsed: Double,
        fade: Double,
        localCenterX: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val texture = ResourceLocation.tryParse(definition.titleImageResourceId) ?: return
        matrices.pushPose()
        val offset = Vector3f(localCenterX.toFloat(), 0.0f, 0.0f).rotate(billboardRotation)
        val reveal = ((elapsed - TITLE_REVEAL_START_TICK) / (SHOWCASE_START_TICK - TITLE_REVEAL_START_TICK)).coerceIn(0.0, 1.0)
        val revealScale = when {
            reveal < 0.28 -> lerp(1.7, 0.9, smoothStep(reveal / 0.28))
            reveal < 0.62 -> lerp(0.9, 1.05, smoothStep((reveal - 0.28) / 0.34))
            else -> lerp(1.05, 1.0, smoothStep((reveal - 0.62) / 0.38))
        }
        matrices.translate(offset.x.toDouble(), SHOWCASE_HEIGHT + TITLE_IMAGE_HEIGHT + offset.y, offset.z.toDouble())
        matrices.mulPose(billboardRotation)
        matrices.scale((TITLE_IMAGE_SCALE * revealScale).toFloat(), (TITLE_IMAGE_SCALE * revealScale).toFloat(), (TITLE_IMAGE_SCALE * revealScale).toFloat())
        val entry = matrices.last()
        val buffer = consumers.getBuffer(WinCelebrationTitleRenderType.get(texture))
        val revealAlpha = fade * smoothStep((reveal / 0.22).coerceIn(0.0, 1.0))
        titleVertex(buffer, entry.pose(), -1f, -0.5f, 0f, 1f, 1f, revealAlpha)
        titleVertex(buffer, entry.pose(), 1f, -0.5f, 0f, 0f, 1f, revealAlpha)
        titleVertex(buffer, entry.pose(), 1f, 0.5f, 0f, 0f, 0f, revealAlpha)
        titleVertex(buffer, entry.pose(), -1f, 0.5f, 0f, 1f, 0f, revealAlpha)
        matrices.popPose()
    }

    /**
     * 在標題圖片下方繪製清楚、可本地化的小役名文字。
     *
     * @param definition 此翼的演出定義。
     * @param elapsed 演出已經過的 tick。
     * @param fade 整體顯示透明度。
     * @param localCenterX 此翼中心的面板局部 X 座標。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供文字頂點緩衝。
     * @param light 世界光照值。
     */
    private fun renderTitleText(
        definition: WinCelebrationShowcaseDefinition,
        elapsed: Double,
        fade: Double,
        localCenterX: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
        light: Int,
    ) {
        if (elapsed < TITLE_TEXT_START_TICK) return
        val reveal = smoothStep(((elapsed - TITLE_TEXT_START_TICK) / TITLE_TEXT_FADE_TICKS).coerceIn(0.0, 1.0))
        val label = Component.translatable(definition.titleTranslationKey)
        matrices.pushPose()
        val offset = Vector3f(localCenterX.toFloat(), 0.0f, 0.0f).rotate(billboardRotation)
        matrices.translate(offset.x.toDouble(), SHOWCASE_HEIGHT - TITLE_TEXT_DROP + offset.y, offset.z.toDouble())
        matrices.mulPose(billboardRotation)
        matrices.translate(0.0, 0.0, -0.006)
        matrices.scale(-TITLE_TEXT_SCALE, -TITLE_TEXT_SCALE, TITLE_TEXT_SCALE)
        textRenderer.drawInBatch(
            label,
            -textRenderer.width(label) / 2.0f,
            0.0f,
            ((fade * reveal * 255.0).toInt().coerceIn(0, 255) shl 24) or TITLE_TEXT_RGB,
            false,
            matrices.last().pose(),
            consumers,
            Font.DisplayMode.NORMAL,
            0,
            light,
        )
        matrices.popPose()
    }

    /**
     * 繪製展示牌：露出牌面時使用公開牌組外觀，蓋著時使用卡片指定的牌背外觀。蓋牌不會攜帶真實牌種。
     *
     * @param assetKey 可見牌面資產 key。蓋牌時不會讀取。
     * @param backAppearanceId 蓋著時的牌背外觀。露出牌面時為 null。
     * @param appearance 本次展示使用的公開牌組外觀。
     * @param mode Minecraft item 顯示模式。
     * @param light 世界光照值。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供牌面頂點緩衝。
     */
    private fun renderTile(
        assetKey: String,
        backAppearanceId: String?,
        appearance: TileRenderAppearanceContext,
        mode: ItemDisplayContext,
        light: Int,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        if (backAppearanceId != null) {
            MahjongTileItemRenderer.renderUnknownWithAppearance(
                appearanceId = backAppearanceId,
                mode = mode,
                matrices = matrices,
                vertexConsumers = consumers,
                light = light,
                overlay = OverlayTexture.NO_OVERLAY,
            )
        } else {
            MahjongTileItemRenderer.renderWithAppearance(
                appearanceId = appearance.appearanceId,
                assetKey = assetKey,
                mode = mode,
                matrices = matrices,
                vertexConsumers = consumers,
                light = light,
                overlay = OverlayTexture.NO_OVERLAY,
            )
        }
    }

    /** 繪製不使用單一材質。原版規定回傳值不可為空，因此回傳方塊材質圖集。 */
    override fun getTextureLocation(entity: WinCelebrationShowcaseEntity): ResourceLocation = InventoryMenu.BLOCK_ATLAS

    /**
     * 胡牌張每次接近晃動最低點時，在固定的空中水面生成兩圈短促波紋。
     *
     * @param elapsed 演出已經過的 tick。
     * @param fade 波紋透明度比例。
     * @param horizontalOffset 和牌張的水平世界偏移。
     * @param matrices 目前的模型矩陣。
     * @param consumers 提供波紋頂點緩衝。
     */
    private fun renderWinningTileContactRipples(
        elapsed: Double,
        fade: Double,
        horizontalOffset: Vector3f,
        matrices: PoseStack,
        consumers: MultiBufferSource,
    ) {
        val twoPi = PI * 2.0
        val ticksFromBottom = winningTileTicksFromBottom(elapsed)
        if (ticksFromBottom !in -WINNING_RIPPLE_LEAD_TICKS..WINNING_RIPPLE_FADE_TICKS) return
        val baseProgress = (ticksFromBottom + WINNING_RIPPLE_LEAD_TICKS) / (WINNING_RIPPLE_LEAD_TICKS + WINNING_RIPPLE_FADE_TICKS)
        val buffer = consumers.getBuffer(RenderType.lightning())
        matrices.pushPose()
        matrices.translate(
            horizontalOffset.x.toDouble(),
            SHOWCASE_HEIGHT + WINNING_TILE_HEIGHT_OFFSET - BOB_HEIGHT - WINNING_TILE_RENDER_HEIGHT / 2.0 - WINNING_RIPPLE_BOTTOM_GAP,
            horizontalOffset.z.toDouble(),
        )
        val matrix = matrices.last().pose()
        repeat(WINNING_RIPPLE_COUNT) { ring ->
            val progress = baseProgress - ring * WINNING_RIPPLE_DELAY_PROGRESS
            if (progress !in 0.0..1.0) return@repeat
            val radius = lerp(WINNING_RIPPLE_START_RADIUS, WINNING_RIPPLE_END_RADIUS, smoothStep(progress))
            val alpha = (sin(progress * PI) * WINNING_RIPPLE_ALPHA * fade).toInt()
            repeat(WINNING_RIPPLE_SEGMENTS) { index ->
                val a = index * twoPi / WINNING_RIPPLE_SEGMENTS
                val b = (index + 1) * twoPi / WINNING_RIPPLE_SEGMENTS
                thinQuad(
                    buffer = buffer,
                    matrix = matrix,
                    ax = cos(a) * radius,
                    ay = 0.0,
                    az = sin(a) * radius,
                    bx = cos(b) * radius,
                    by = 0.0,
                    bz = sin(b) * radius,
                    width = WINNING_RIPPLE_WIDTH,
                    alpha = alpha,
                    color = WINNING_RIPPLE_COLOR,
                )
            }
        }
        matrices.popPose()
    }

    /**
     * 在兩點之間繪製純色窄四邊形，並輸出正反兩面。
     *
     * @param buffer 接收頂點的 consumer。
     * @param matrix 頂點位置矩陣。
     * @param ax 起點 X 座標。
     * @param ay 起點 Y 座標。
     * @param az 起點 Z 座標。
     * @param bx 終點 X 座標。
     * @param by 終點 Y 座標。
     * @param bz 終點 Z 座標。
     * @param width 線段半寬。
     * @param alpha 頂點透明度。
     * @param color ARGB 顏色，預設為暖金色。
     */
    private fun thinQuad(buffer: VertexConsumer, matrix: Matrix4f, ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, width: Double, alpha: Int, color: Int = 0xFFFFDC64.toInt()) {
        val dx = bx - ax
        val dz = bz - az
        val length = kotlin.math.sqrt(dx * dx + dz * dz).coerceAtLeast(0.0001)
        val ox = -dz / length * width
        val oz = dx / length * width
        listOf(
            doubleArrayOf(ax - ox, ay, az - oz),
            doubleArrayOf(ax + ox, ay, az + oz),
            doubleArrayOf(bx + ox, by, bz + oz),
            doubleArrayOf(bx - ox, by, bz - oz),
            doubleArrayOf(bx - ox, by, bz - oz),
            doubleArrayOf(bx + ox, by, bz + oz),
            doubleArrayOf(ax + ox, ay, az + oz),
            doubleArrayOf(ax - ox, ay, az - oz),
        ).forEach { point ->
            buffer.addVertex(matrix, point[0].toFloat(), point[1].toFloat(), point[2].toFloat())
                .setColor(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, alpha.coerceIn(0, 255)).finishVertex()
        }
    }

    /**
     * 輸出帶 UV、法線與光照的單一貼圖頂點。
     *
     * @param buffer 接收頂點的 consumer。
     * @param matrix 頂點位置矩陣。
     * @param normal 轉換頂點法線的姿勢。
     * @param x 頂點 X 座標。
     * @param y 頂點 Y 座標。
     * @param z 頂點 Z 座標。
     * @param u 貼圖 U 座標。
     * @param v 貼圖 V 座標。
     * @param light 頂點光照值。
     * @param alpha 透明度比例。
     * @param color RGB 顏色，預設為白色。
     */
    private fun texturedVertex(buffer: VertexConsumer, matrix: Matrix4f, normal: PoseStack.Pose, x: Float, y: Float, z: Float, u: Float, v: Float, light: Int, alpha: Double, color: Int = 0xFFFFFF) {
        buffer.addVertex(matrix, x, y, z).setColor(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF, (alpha * 255).toInt()).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(normal, 0f, 0f, 1f).finishVertex()
    }

    /**
     * 輸出帶 full-bright 光照與透明度的標題圖片頂點。
     *
     * @param buffer 接收頂點的 consumer。
     * @param matrix 頂點位置矩陣。
     * @param x 頂點 X 座標。
     * @param y 頂點 Y 座標。
     * @param z 頂點 Z 座標。
     * @param u 貼圖 U 座標。
     * @param v 貼圖 V 座標。
     * @param alpha 透明度比例。
     */
    private fun titleVertex(buffer: VertexConsumer, matrix: Matrix4f, x: Float, y: Float, z: Float, u: Float, v: Float, alpha: Double) {
        buffer.addVertex(matrix, x, y, z).setColor(255, 255, 255, (alpha * 255).toInt()).setUv(u, v).setLight(FULL_BRIGHT_LIGHT).finishVertex()
    }

    /**
     * 飛行路徑在單一時刻的位置與前進方向。
     *
     * @property position 世界座標中的位置。
     * @property velocity 正規化後的飛行方向。
     */
    private data class FlightPose(val position: Vector3f, val velocity: Vector3f)

    /**
     * 一張牌在最終編隊中的定位與歸位時間。
     *
     * @property targetX 編隊中的水平目標位置。
     * @property returnStart 開始歸位動畫的 tick。
     */
    private data class CardLayout(val targetX: Double, val returnStart: Double)

    /**
     * 以端點與切線計算三次 Hermite 曲線位置。
     *
     * @param start 曲線起點。
     * @param end 曲線終點。
     * @param startTangent 起點切線向量。
     * @param endTangent 終點切線向量。
     * @param progress 曲線進度。
     * @return 曲線上的插值位置。
     */
    private fun hermite(start: Vector3f, end: Vector3f, startTangent: Vector3f, endTangent: Vector3f, progress: Double): Vector3f {
        val t = progress.toFloat()
        val t2 = t * t
        val t3 = t2 * t
        return Vector3f(start).mul(2f * t3 - 3f * t2 + 1f)
            .add(Vector3f(startTangent).mul(t3 - 2f * t2 + t))
            .add(Vector3f(end).mul(-2f * t3 + 3f * t2))
            .add(Vector3f(endTangent).mul(t3 - t2))
    }

    /**
     * 將 seed 與 salt 穩定映射到 0..1 的偽隨機數。
     *
     * @param seed 演出持久化 seed。
     * @param salt 該次取樣的整數偏移。
     * @return 介於 0 與 1 之間的穩定值。
     */
    private fun seededUnit(seed: Long, salt: Int): Double = (((seed xor (salt.toLong() * -7046029254386353131L)) ushr 11) and 0xFFFF).toDouble() / 65535.0

    private companion object {
        val ELYTRA_TEXTURE = resourceId("minecraft", "textures/entity/elytra.png")
        val GLOW_TEXTURE = resourceId("mahjongcraft", "textures/showcase/glow.png")
        val SMOKE_TEXTURES = Array(12) { frame -> resourceId("minecraft", "textures/particle/big_smoke_$frame.png") }
        const val FULL_BRIGHT_LIGHT = 15728880
        const val ARMING_START_TICK = 0.0
        const val LIFT_END_TICK = 7.0
        const val RIPPLE_START_TICK = 0.0
        const val RIPPLE_END_TICK = 24.0
        const val RIPPLE_DELAY_TICKS = 2.2
        const val RIPPLE_DURATION_TICKS = 11.0
        const val RIPPLE_COUNT = 7
        const val RIPPLE_START_RADIUS = 0.025
        const val RIPPLE_END_RADIUS = 0.14
        const val RIPPLE_SEGMENTS = 16
        const val TABLE_RIPPLE_HEIGHT = 0.005
        const val RIPPLE_Y_OFFSET = 0.0
        const val SHAKE_START_TICK = 0.0
        const val SHAKE_END_TICK = 24.0
        const val SHAKE_OSCILLATIONS = 12.0
        const val STAND_START_TICK = 17.0
        const val STAND_END_TICK = 24.0
        const val SHAKE_PITCH_DEGREES = 3.5
        const val SHAKE_SECONDARY_TILT_DEGREES = 2.5
        const val SHAKE_SECONDARY_FREQUENCY_RATIO = 1.17
        const val FIREWORK_APPEAR_TICK = 32.0
        const val FIREWORK_USE_START_TICK = 48.0
        const val FLIGHT_START_TICK = 52.0
        const val BOOST_END_TICK = 66.0
        const val BOOST_DISTANCE = 0.18
        const val BOOST_RISE = 0.54
        const val BOOST_DECELERATION = 0.8
        const val BOOST_END_FORWARD_VELOCITY = 0.004285714285714286
        const val BOOST_END_RISE_VELOCITY = 0.012857142857142857
        const val DEPARTURE_TURN_START_TICK = 60.0
        const val DEPARTURE_TURN_DURATION_TICKS = 20.0
        const val FIREWORK_FLAME_END_TICK = 56.0
        const val FLIGHT_END_TICK = 260.0
        const val SHOWCASE_START_TICK = 300.0
        const val ORBIT_BUILDUP_TICK = 80.0
        const val ORBIT_ENTRY_END_TICK = 124.0
        const val TNT_APPROACH_TICK = 124.0
        const val TNT_PLACEMENT_TICK = 148.0
        const val TOOL_SWAP_TICK = 158.0
        const val IGNITION_TICK = 166.0
        const val FUSE_TICK = 174.0
        const val EXPLOSION_TICK = 212.0
        const val TITLE_REVEAL_TICK = 276.0
        const val TITLE_REVEAL_START_TICK = TITLE_REVEAL_TICK
        const val TITLE_TEXT_START_TICK = 288.0
        const val TITLE_TEXT_FADE_TICKS = 8.0
        const val FORMATION_RETURN_TICK = 214.0
        const val FLINT_FADE_TICK = 252.0
        const val WINNING_RETURN_TICK = 260.0
        const val LIFT_HEIGHT = 0.08
        const val SHOWCASE_HEIGHT = 1.25
        const val RECOIL_DISTANCE = 0.025
        val RIGHT_HAND_X = MahjongTileEntity.TILE_WIDTH / 2.0 + 0.010
        val LEFT_HAND_X = -RIGHT_HAND_X
        val RIGHT_HAND_Y = -MahjongTileEntity.TILE_HEIGHT * 0.12
        val RIGHT_HAND_Z = -MahjongTileEntity.TILE_DEPTH / 2.0 - 0.003
        val ELYTRA_BACK_Z = MahjongTileEntity.TILE_DEPTH / 2.0 + 0.006
        const val ELYTRA_ROOT_Y = 0.048
        const val ELYTRA_SCALE = 0.14
        const val ELYTRA_FLIGHT_PITCH = 0.16
        const val FIREWORK_ITEM_SCALE = 0.28f
        const val FIREWORK_HOLD_PITCH = -35.0
        const val FIREWORK_SWING_PITCH = -10.0
        const val FIREWORK_SWING_ROLL = 48.0
        const val FIREWORK_GRIP_OFFSET = 0.085
        const val HELD_TNT_SCALE = 0.25
        const val FLINT_ITEM_SCALE = 0.28
        const val EQUIPMENT_APPEAR_START_SCALE = 0.2
        const val FIREWORK_SETTLE_END_TICK = 58.0
        const val RETURN_DURATION_TICKS = 40.0
        const val WINNING_REJOIN_START_TICK = 180.0
        const val WINNING_RETREAT_END_TICK = 204.0
        const val WINNING_RECOIL_DISTANCE = 0.18
        const val WINNING_RECOIL_RISE = 0.06
        const val WINNING_REJOIN_ARC = 0.14
        const val TNT_HELD_APPEAR_TICKS = 6.0
        const val TNT_HANDOFF_TICKS = 4.0
        const val FLINT_APPEAR_TICKS = 6.0
        const val WINNING_PLACEMENT_HEIGHT = 0.34
        const val WINNING_PLACEMENT_FORWARD = 0.40
        const val WINNING_PLACEMENT_SIDE_OFFSET = 0.58
        const val FLINT_REACH_SIDE = 0.50
        const val FLINT_REACH_FORWARD = 0.34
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
        const val EXPLOSION_CARD_PUSH_MIN = 0.42
        const val EXPLOSION_CARD_PUSH_VARIANCE = 0.48
        const val EXPLOSION_CARD_ARC_MIN = 0.30
        const val EXPLOSION_CARD_ARC_VARIANCE = 0.35
        const val EXPLOSION_IMPACT_HEIGHT_VARIANCE = 0.25
        const val EXPLOSION_IMPACT_FRACTION = 0.20
        const val EXPLOSION_POSE_RECOVERY_FRACTION = 0.20
        const val BILLBOARD_TRANSITION_START = 0.72
        const val ORBIT_SPEED = 0.065
        const val DISPLAY_CARD_SPACING = 0.19

        /** 手牌與各組副露之間額外空隙相對於卡片寬度的比例。 */
        const val CARD_GROUP_GAP_RATIO = 0.35
        const val DISPLAY_CARD_SCALE = 1.5
        const val WINNING_TILE_SCALE = DISPLAY_CARD_SCALE
        const val WINNING_TILE_GAP = 0.13
        const val WINNING_TILE_PITCH_SPEED = 0.075
        const val WINNING_TILE_PITCH_DEGREES = 2.5
        const val CARD_ENTRANCE_TICKS = 14.0
        const val CARD_ENTRANCE_DROP = 0.18
        const val CARD_ENTRANCE_BOUNCE = 0.05
        const val WINNING_TILE_HEIGHT_OFFSET = 0.04
        const val WINNING_TILE_FORWARD_OFFSET = 0.025
        const val WINNING_RIPPLE_LEAD_TICKS = 5.0
        const val WINNING_RIPPLE_FADE_TICKS = 4.0
        const val WINNING_RIPPLE_COUNT = 2
        const val WINNING_RIPPLE_DELAY_PROGRESS = 0.16
        const val WINNING_RIPPLE_START_RADIUS = 0.035
        const val WINNING_RIPPLE_END_RADIUS = 0.18
        const val WINNING_RIPPLE_SEGMENTS = 20
        const val WINNING_RIPPLE_WIDTH = 0.004
        const val WINNING_RIPPLE_ALPHA = 165.0
        const val WINNING_RIPPLE_COLOR = 0xFF8DDFFF.toInt()
        const val MULTI_WINNER_GROUP_GAP = 0.46
        const val TITLE_IMAGE_SCALE = 1.38f
        const val TITLE_IMAGE_HEIGHT = 0.65
        const val TITLE_QUAD_WIDTH = 2.0
        const val TITLE_TEXT_DROP = 0.38
        const val TITLE_TEXT_SCALE = 0.018f
        const val TITLE_TEXT_RGB = 0xFFF2D2
        val DISPLAY_CARD_RENDER_WIDTH = MahjongTileEntity.TILE_WIDTH * DISPLAY_CARD_SCALE
        val WINNING_TILE_RENDER_WIDTH = MahjongTileEntity.TILE_WIDTH * WINNING_TILE_SCALE
        val WINNING_TILE_RENDER_HEIGHT = MahjongTileEntity.TILE_HEIGHT * WINNING_TILE_SCALE
        val FORMATION_METRICS = ShowcaseFormationMetrics(
            cardSpacing = DISPLAY_CARD_SPACING,
            cardWidth = DISPLAY_CARD_RENDER_WIDTH,
            winningTileWidth = WINNING_TILE_RENDER_WIDTH,
            winningTileGap = WINNING_TILE_GAP,
            minimumWingWidth = TITLE_IMAGE_SCALE * TITLE_QUAD_WIDTH,
            wingGap = MULTI_WINNER_GROUP_GAP,
            groupGap = DISPLAY_CARD_RENDER_WIDTH * CARD_GROUP_GAP_RATIO,
        )
        const val WINNING_RIPPLE_BOTTOM_GAP = 0.008
        const val TRAIL_SEGMENTS = 7
        const val TRAIL_SAMPLE_TICKS = 1.6
        const val WINNING_TILE_WING_INDEX = 31
        const val WINNING_TILE_ORDER = 97
        const val CARD_TRAIL_COLOR = 0xFFD86A
        const val WINNING_TILE_TRAIL_COLOR = 0x6FEAFF
        const val TNT_FLASH_COLOR = 0xFFF8F1
        const val SPARK_COLOR = 0xFFD45A
        const val EXPLOSION_WHITE_COLOR = 0xFFFDF5
        const val SMOKE_COLOR = 0xD8D8D8
    }
}
