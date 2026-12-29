package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.ShowcaseVisualLayer
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.showcase.v0.WinCelebrationShowcaseDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.UnlitImageRenderType
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseFlightPath.flightPose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseFlightPath.flightPosition
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseFlightPath.seededUnit
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseQuads.texturedThinQuad
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseQuads.thinQuad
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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.winningTileBobOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.winningTileTicksFromBottom
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.EXPLOSION_IMPACT_FRACTION
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.FLIGHT_START_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.FUSE_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.IGNITION_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.LIFT_HEIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.RETURN_DURATION_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.SHOWCASE_HEIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TITLE_TEXT_START_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TNT_APPROACH_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TNT_HANDOFF_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TNT_PLACEMENT_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_PLACEMENT_FORWARD
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_PLACEMENT_SIDE_OFFSET
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_REJOIN_START_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_RETREAT_END_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_TILE_HEIGHT_OFFSET
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileItemRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.TileRenderAppearanceContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.state.ClientTileAppearanceResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.cameraFacingRotation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.render
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setLight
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
import net.minecraft.client.renderer.LightTexture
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
    private val tnt = ShowcaseTntRenderer(blockRenderManager)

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
            metrics = FORMATION_METRICS.scaledForTiles(entity.tileScale),
            wingCardGroups = entity.wings.map { wing -> wing.cards.map { it.group } },
        )
        val cardLayouts = buildCardLayouts(formation)
        tnt.render(entity, formation, elapsed, billboardRotation, matrices, vertexConsumers, light)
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
            renderShowcaseCenter(entity, formation, elapsed, fadeStart, duration, billboardRotation, matrices, vertexConsumers)
        }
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
        val scale = (fadeScale * entranceBounce * entity.tileScale).toFloat()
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
        // 牌連同鞘翅與手上的物品一起依桌上的牌縮放，起飛前後大小一致。
        val tileScale = entity.tileScale.toFloat()
        matrices.scale(tileScale, tileScale, tileScale)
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
        val buffer = consumers.getBuffer(UnlitImageRenderType.get(texture))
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
     */
    private fun renderTitleText(
        definition: WinCelebrationShowcaseDefinition,
        elapsed: Double,
        fade: Double,
        localCenterX: Double,
        billboardRotation: Quaternionf,
        matrices: PoseStack,
        consumers: MultiBufferSource,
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
            LightTexture.FULL_BRIGHT,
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
     * 一張牌在最終編隊中的定位與歸位時間。
     *
     * @property targetX 編隊中的水平目標位置。
     * @property returnStart 開始歸位動畫的 tick。
     */
    private data class CardLayout(val targetX: Double, val returnStart: Double)

    private companion object {
        val ELYTRA_TEXTURE = resourceId("minecraft", "textures/entity/elytra.png")
        val GLOW_TEXTURE = resourceId("mahjongcraft", "textures/showcase/glow.png")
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
        const val FIREWORK_USE_START_TICK = WinCelebrationCinematicTimeline.LAUNCH_START
        const val DEPARTURE_TURN_START_TICK = 60.0
        const val DEPARTURE_TURN_DURATION_TICKS = 20.0
        const val FIREWORK_FLAME_END_TICK = 56.0
        const val FLIGHT_END_TICK = 260.0
        const val SHOWCASE_START_TICK = WinCelebrationCinematicTimeline.SHOWCASE_START
        const val ORBIT_BUILDUP_TICK = WinCelebrationCinematicTimeline.ORBIT_BUILDUP_START
        const val TOOL_SWAP_TICK = WinCelebrationCinematicTimeline.TOOL_SWAP_START
        const val TITLE_REVEAL_TICK = WinCelebrationCinematicTimeline.TITLE_REVEAL_START
        const val TITLE_REVEAL_START_TICK = TITLE_REVEAL_TICK
        const val TITLE_TEXT_FADE_TICKS = 8.0
        const val FORMATION_RETURN_TICK = WinCelebrationCinematicTimeline.FORMATION_RETURN_START
        const val FLINT_FADE_TICK = 252.0
        const val WINNING_RETURN_TICK = 260.0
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
        const val TNT_HELD_APPEAR_TICKS = 6.0
        const val FLINT_APPEAR_TICKS = 6.0
        const val FLINT_REACH_SIDE = 0.50
        const val FLINT_REACH_FORWARD = 0.34
        const val EXPLOSION_POSE_RECOVERY_FRACTION = 0.20
        const val BILLBOARD_TRANSITION_START = 0.72
        const val DISPLAY_CARD_SPACING = 0.19
        const val CARD_GROUP_GAP_RATIO = 0.35
        const val DISPLAY_CARD_SCALE = 1.5
        const val WINNING_TILE_SCALE = DISPLAY_CARD_SCALE
        const val WINNING_TILE_GAP = 0.13
        const val WINNING_TILE_PITCH_SPEED = 0.075
        const val WINNING_TILE_PITCH_DEGREES = 2.5
        const val CARD_ENTRANCE_TICKS = 14.0
        const val CARD_ENTRANCE_DROP = 0.18
        const val CARD_ENTRANCE_BOUNCE = 0.05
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
    }
}
