package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.ColorScalingVertexConsumer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.SceneEntityTranslucency
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.WinCelebrationEffectGeometry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoPanelContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.PlayerInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.RoundInfoPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelContent
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.panel.TableStatusPanelRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.scaleKeepingNormals
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongBotModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongDiceModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongRulerModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.table.MahjongScoringStickModel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileEntityRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileFaceRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.tile.MahjongTileItemRenderer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.worldpanel.UprightPanelFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.LatestDiscardHighlightController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.MatchingTileHighlightController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.ModelViewMatrix
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.addVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.begin
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.buildOrThrow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.finishVertex
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.framePartialTick
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.setColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongStoolSeatEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.BuiltInMinecraftTileAppearances
import com.mojang.blaze3d.platform.Lighting
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferBuilder
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexFormat
import com.mojang.blaze3d.vertex.VertexSorting
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.model.TridentModel
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.AbstractClientPlayer
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.EntityRenderDispatcher
import net.minecraft.client.renderer.entity.LivingEntityRenderer
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemDisplayContext
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3d
import org.joml.Vector3f
import org.lwjgl.opengl.GL11
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * 在畫面上的一塊範圍內繪製 [GuideScene]：固定斜上方視角，依範圍大小等比例縮放並置中。
 *
 * - 場景指定關注範圍時只顯示該範圍，否則完整顯示整個場景。
 * - 方塊、角色、牌、局況與玩家資訊都交給遊戲自己的繪製器，以最亮的光照繪製。方向光從鏡頭前上方照來，朝向玩家的面最亮。
 * - 發光的牌畫上貼著輪廓的外框，顏色與遊戲的同種牌提示相同。
 * - 滑鼠指著標示了區塊的東西時，同一區塊的牌一起畫上白色外框。
 * - 場景前後各清一次深度，讓場景不被先前的介面擋住，之後繪製的介面也能蓋在場景上。
 * - 看得到牌面的牌與遊戲中相同，依玩家的設定印上角落標籤。
 * - 預覽實體不加入世界，換世界時重建，[close] 時釋放。
 *
 * @property tileFaces 印上牌面的角落標籤。
 * @property roundInfoPanel 繪製局況面板。
 * @property tableStatusPanel 繪製桌面局況面板。
 * @property playerInfoPanel 繪製玩家資訊面板。
 */
internal class GuideSceneRenderer(
    private val tileFaces: MahjongTileFaceRenderer,
    private val roundInfoPanel: RoundInfoPanelRenderer,
    private val tableStatusPanel: TableStatusPanelRenderer,
    private val playerInfoPanel: PlayerInfoPanelRenderer,
) : AutoCloseable {
    /** 胡牌特效的畫法。第一次畫特效時才建立。 */
    private var winEffectGeometry: WinCelebrationEffectGeometry? = null

    /** 讓坐著的生物騎乘的凳子座位，與遊戲中坐凳子時相同。不在世界中，也不是生物，不影響乘客的朝向。 */
    private var seatEntity: Entity? = null

    /** 上一次繪製時滑鼠指著、離鏡頭最近的牌的 [GuideSceneTile.key]。沒有指著牌時為 null。 */
    var hoveredTileKey: Int? = null
        private set

    /**
     * 在指定範圍內繪製場景，並回傳滑鼠指著的區塊。
     *
     * @param context GUI 繪製上下文。
     * @param scene 要繪製的場景。
     * @param left 範圍左界。
     * @param top 範圍上界。
     * @param width 範圍寬度。
     * @param height 範圍高度。
     * @param mouseX 滑鼠水平位置。
     * @param mouseY 滑鼠垂直位置。
     * @param yawOffset 玩家拖曳轉動的水平角度，加在場景視角上。只有可轉動的場景使用。
     * @param zoom 在放得下整個範圍的大小上再放大的倍數。
     * @param panX 放大後場景中心往右移動的像素。
     * @param panY 放大後場景中心往下移動的像素。
     * @return 滑鼠指著、離鏡頭最近的東西所屬的區塊與它在畫面上的範圍。沒有指著任何區塊時為 null。
     */
    fun render(
        context: GuiCanvas,
        scene: GuideScene,
        left: Int,
        top: Int,
        width: Int,
        height: Int,
        mouseX: Int,
        mouseY: Int,
        yawOffset: Float = 0f,
        zoom: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f,
    ): GuideSceneHover? {
        if (width <= 0 || height <= 0 || scene.blocks.isEmpty() && scene.figures.isEmpty() && scene.tiles.isEmpty() && scene.props.isEmpty()) return null
        val client = Minecraft.getInstance()
        val yaw = scene.view.yawDegrees + if (scene.rotatable) yawOffset else 0f
        val rotation = rotation(scene.view.pitchDegrees, yaw)
        val bounds = if (scene.rotatable) rotatableBounds(scene, rotation) else projectedBounds(scene, rotation)
        val scale = min(width / bounds.width, height / bounds.height) * FILL_RATIO * zoom
        val centerX = left + width / 2.0 + panX
        val centerY = top + height / 2.0 + panY
        val clip = if (scene.focus == null) {
            ScreenRect(left, top, left + width, top + height)
        } else {
            // 指定關注範圍的場景只顯示該範圍，範圍外的桌腳等不出現。
            val halfWidth = bounds.width * scale / 2.0
            val halfHeight = bounds.height * scale / 2.0
            ScreenRect(
                left = maxOf(left, floor(centerX - halfWidth).toInt()),
                top = maxOf(top, floor(centerY - halfHeight).toInt()),
                right = minOf(left + width, ceil(centerX + halfWidth).toInt()),
                bottom = minOf(top + height, ceil(centerY + halfHeight).toInt()),
            )
        }
        context.graphics.flush()
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        context.enableScissor(clip.left, clip.top, clip.right, clip.bottom)
        val matrices = context.graphics.pose()
        matrices.pushPose()
        try {
            matrices.translate(centerX, centerY, SCENE_Z)
            // 上下翻轉只套用在位置；法線只受視角旋轉影響，光線因此可以直接以鏡頭的方向指定。
            matrices.scaleKeepingNormals(scale, -scale, scale)
            matrices.translate(-bounds.centerX.toDouble(), -bounds.centerY.toDouble(), 0.0)
            matrices.mulPose(Quaternionf().setFromNormalized(rotation))
            val sceneToScreen = Matrix4f(matrices.last().pose())
            val hovered = if (clip.contains(mouseX, mouseY)) hoveredRegion(scene, sceneToScreen, scale, mouseX, mouseY) else null
            hoveredTileKey = if (clip.contains(mouseX, mouseY)) hoveredTile(scene, sceneToScreen, mouseX, mouseY) else null
            drawContents(client, scene, rotation, sceneToScreen, context)
            val time = glowTime(client)
            val outlined = scene.tiles.mapNotNull { tile ->
                val color = if (hovered != null && tile.region == hovered.region) HOVER_COLOR else glowColor(tile, time)
                color?.let { tile to it }
            }
            renderOutlines(client, outlined, context) { GLOW_PIXELS / scale }
            return hovered
        } finally {
            matrices.popPose()
            context.disableScissor()
            Lighting.setupFor3DItems()
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        }
    }

    /**
     * 以對局中的鏡頭看著場景，畫滿整個畫面或指定的範圍。鏡頭有遠近感，與遊戲世界中看到的相同。
     *
     * @param context GUI 繪製上下文。
     * @param scene 要繪製的場景。場景自己的視角不使用。
     * @param shot 鏡頭在場景座標中的位置、方向與視野。
     * @param area 畫在畫面的哪個範圍，超出範圍的部分不會裁掉。預設為整個畫面。
     * @param pointer 滑鼠的水平與垂直位置，用來更新 [hoveredTileKey]。不需要時為 null。
     */
    fun render(
        context: GuiCanvas,
        scene: GuideScene,
        shot: CameraShot,
        area: ScreenRectangle = ScreenRectangle(0, 0, context.guiWidth(), context.guiHeight()),
        pointer: Pair<Int, Int>? = null,
    ) {
        hoveredTileKey = pointer?.let { (mouseX, mouseY) -> tileAt(scene, shot, area, mouseX.toDouble(), mouseY.toDouble())?.first }
        val client = Minecraft.getInstance()
        val rotation = rotation(shot.pose.pitch.toFloat(), shot.pose.yaw.toFloat() + HALF_TURN_DEGREES)
        val projection = Matrix4f(RenderSystem.getProjectionMatrix())
        val sorting = RenderSystem.getVertexSorting()
        val screenAspect = client.window.width.coerceAtLeast(1).toFloat() / client.window.height.coerceAtLeast(1)
        val widthShare = area.width().toFloat() / context.guiWidth()
        val heightShare = area.height().toFloat() / context.guiHeight()
        // 先把整個畫面縮小並移到指定的範圍，再套用鏡頭的遠近感。
        val placement = Matrix4f()
            .translation((area.left() + area.right()).toFloat() / context.guiWidth() - 1f, 1f - (area.top() + area.bottom()).toFloat() / context.guiHeight(), 0f)
            .scale(widthShare, heightShare, 1f)
        context.graphics.flush()
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        val matrices = context.graphics.pose()
        matrices.pushPose()
        ModelViewMatrix.push()
        try {
            ModelViewMatrix.setIdentity()
            ModelViewMatrix.apply()
            RenderSystem.setProjectionMatrix(
                placement.mul(Matrix4f().setPerspective(Math.toRadians(shot.fovDegrees).toFloat(), screenAspect * widthShare / heightShare, NEAR_DISTANCE, FAR_DISTANCE)),
                VertexSorting.DISTANCE_TO_ORIGIN,
            )
            matrices.setIdentity()
            matrices.mulPose(Quaternionf().setFromNormalized(rotation))
            matrices.translate(-shot.pose.x, -shot.pose.y, -shot.pose.z)
            drawContents(client, scene, rotation, Matrix4f(matrices.last().pose()), context)
            val time = glowTime(client)
            // 離鏡頭越遠的東西越小，外框依距離換算才會一樣粗。
            val pixelSize = 2 * tan(Math.toRadians(shot.fovDegrees) / 2) / area.height().coerceAtLeast(1)
            renderOutlines(client, scene.tiles.mapNotNull { tile -> glowColor(tile, time)?.let { tile to it } }, context) { tile ->
                val distance = Vector3d(tile.x - shot.pose.x, tile.y - shot.pose.y, tile.z - shot.pose.z).length()
                (GLOW_PIXELS * pixelSize * distance).toFloat()
            }
        } finally {
            matrices.popPose()
            ModelViewMatrix.pop()
            ModelViewMatrix.apply()
            RenderSystem.setProjectionMatrix(projection, sorting)
            Lighting.setupFor3DItems()
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX)
        }
    }

    /**
     * 透過對局中的鏡頭看到、在畫面上的一點、離鏡頭最近且有 [GuideSceneTile.key] 的牌。
     *
     * @param scene 場景。
     * @param shot 鏡頭。
     * @param area 場景畫在畫面的哪個範圍。
     * @param x 水平位置。
     * @param y 垂直位置。
     * @return 牌的識別值與它在畫面上的範圍。那裡沒有這樣的牌時為 null。
     */
    private fun tileAt(scene: GuideScene, shot: CameraShot, area: ScreenRectangle, x: Double, y: Double): Pair<Int, ProjectedBox>? = scene.tiles
        .mapNotNull { tile -> tile.key?.let { key -> projectBox(shot, area, tileModelMatrix(Matrix4f(), tile), tileModelMin(), tileModelMax())?.let { key to it } } }
        .filter { (_, box) -> box.contains(x, y) }
        .maxByOrNull { (_, box) -> box.depth }

    /**
     * 計算長方體八個角透過對局中的鏡頭看到的外接矩形與深度。
     *
     * @param shot 鏡頭。
     * @param area 場景畫在畫面的哪個範圍。
     * @param matrix 長方體座標換算成場景座標的矩陣。
     * @param min 長方體的最小角。
     * @param max 長方體的最大角。
     * @return 畫面上的外接矩形，深度越大越靠近鏡頭。有一部分在鏡頭後方時為 null。
     */
    private fun projectBox(shot: CameraShot, area: ScreenRectangle, matrix: Matrix4f, min: Vector3f, max: Vector3f): ProjectedBox? {
        val aspect = area.width().toDouble() / area.height().coerceAtLeast(1)
        val points = listOf(min.x, max.x).flatMap { x -> listOf(min.y, max.y).flatMap { y -> listOf(min.z, max.z).map { z -> matrix.transformPosition(Vector3f(x, y, z)) } } }
        val positions = points.map { shot.screenPosition(it.x.toDouble(), it.y.toDouble(), it.z.toDouble(), aspect) ?: return null }
        return ProjectedBox(
            minX = (area.left() + (positions.minOf { it.first } + 1) / 2 * area.width()).toFloat(),
            minY = (area.top() + (1 - positions.maxOf { it.second }) / 2 * area.height()).toFloat(),
            maxX = (area.left() + (positions.maxOf { it.first } + 1) / 2 * area.width()).toFloat(),
            maxY = (area.top() + (1 - positions.minOf { it.second }) / 2 * area.height()).toFloat(),
            depth = -points.map { shot.depthOf(it.x.toDouble(), it.y.toDouble(), it.z.toDouble()) }.average().toFloat(),
        )
    }

    /**
     * 外框變色所用的時間。
     *
     * @param client 用戶端。
     * @return 以 tick 為單位的時間。
     */
    private fun glowTime(client: Minecraft): Double = (client.level?.gameTime ?: 0L) + client.framePartialTick.toDouble()

    /**
     * 一張牌外框發光的顏色。
     *
     * @param tile 場景中的牌。
     * @param time 以 tick 為單位的時間。
     * @return 顏色。不發光時為 null。
     */
    private fun glowColor(tile: GuideSceneTile, time: Double): Int? = when (tile.glow) {
        GuideSceneTileGlow.TARGET -> MatchingTileHighlightController.targetColor(time)
        GuideSceneTileGlow.MATCHING -> MatchingTileHighlightController.otherMatchColor(time)
        GuideSceneTileGlow.LATEST_DISCARD -> LatestDiscardHighlightController.HIGHLIGHT_COLOR
        null -> null
    }

    /**
     * 依序畫出場景中的方塊、角色、牌、用品、面板與特效。
     *
     * @param client 用戶端。
     * @param scene 場景。
     * @param rotation 場景視角。
     * @param sceneToScreen 場景座標換算成鏡頭或畫面座標的矩陣，Z 越大越靠近鏡頭。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     */
    private fun drawContents(
        client: Minecraft,
        scene: GuideScene,
        rotation: Matrix4f,
        sceneToScreen: Matrix4f,
        context: GuiCanvas,
    ) {
        val matrices = context.graphics.pose()
        RenderSystem.setShaderLights(
            Vector3f(-SIDE_LIGHT, UP_LIGHT, FRONT_LIGHT).normalize(),
            Vector3f(SIDE_LIGHT, UP_LIGHT, FRONT_LIGHT).normalize(),
        )
        RenderSystem.enableDepthTest()
        val consumers = client.renderBuffers().bufferSource()
        try {
            scene.blocks.forEach { block ->
                matrices.pushPose()
                matrices.translate(block.position.x.toDouble(), block.position.y.toDouble(), block.position.z.toDouble())
                client.blockRenderer.renderSingleBlock(block.state, matrices, consumers, FULL_LIGHT, OverlayTexture.NO_OVERLAY)
                matrices.popPose()
            }
            if (scene.tileProjections.isNotEmpty()) {
                // 先把桌面畫進畫面，半透明的圖案才透得出桌面，之後畫的透明牌也才透得出圖案。
                consumers.endBatch()
                renderTileProjections(scene.tileProjections, context, consumers)
                consumers.endBatch()
            }
            renderFigures(scene.figures.filter { it.alpha >= 1f }, context, consumers)
            renderEntities(client, scene.entities.filter { it.alpha >= 1f }, context, consumers)
            val tiles = GuideSceneTileDrawOrder.split(scene.tiles, sceneToScreen, ::isTranslucent)
            tiles.opaque.forEach { tile -> renderTile(tile, context, consumers) }
            scene.props.filter { it !is GuideSceneProp.Ruler }.forEach { prop -> renderProp(prop, context, consumers) }
            // 方塊等使用固定緩衝，最後才一起畫；先畫完它們，面板底色才不會被之後畫上的方塊蓋掉。
            consumers.endBatch()
            renderInfo(scene, rotation, context, consumers)
            // 半透明的牌與人物最後畫：不透明的東西先全部畫進畫面，半透明的部分才透得出它後面的東西。
            consumers.endBatch()
            tiles.translucentFarToNear.forEach { tile -> renderTile(tile, context, consumers) }
            // 牌尺是半透明的，由遠到近畫，近的牌尺才透得出後面的牌尺。
            scene.props.filterIsInstance<GuideSceneProp.Ruler>()
                .sortedBy { sceneToScreen.transformPosition(Vector3f(it.x.toFloat(), it.y.toFloat(), it.z.toFloat())).z }
                .forEach { ruler ->
                    renderProp(ruler, context, consumers)
                    consumers.endBatch()
                }
            consumers.endBatch()
            renderFigures(scene.figures.filter { it.alpha < 1f }, context, consumers)
            renderEntities(client, scene.entities.filter { it.alpha < 1f }, context, consumers)
            renderWinEffects(client, scene.winEffects, context, consumers)
        } finally {
            consumers.endBatch()
        }
    }

    /**
     * 找出滑鼠指著的東西：比較每個標示了區塊的東西在畫面上的範圍，取離鏡頭最近的一個。
     *
     * @param scene 場景。
     * @param sceneToScreen 場景座標換算成畫面座標的矩陣。
     * @param scale 每格方塊在畫面上的像素數。
     * @param mouseX 滑鼠水平位置。
     * @param mouseY 滑鼠垂直位置。
     * @return 滑鼠指著的東西所屬的區塊與它在畫面上的範圍。沒有時為 null。
     */
    private fun hoveredRegion(scene: GuideScene, sceneToScreen: Matrix4f, scale: Float, mouseX: Int, mouseY: Int): GuideSceneHover? {
        val candidates = buildList {
            scene.tiles.forEach { tile ->
                val region = tile.region ?: return@forEach
                add(region to projectBox(tileModelMatrix(sceneToScreen, tile), tileModelMin(), tileModelMax()))
            }
            scene.figures.forEach { figure ->
                val region = figure.region ?: return@forEach
                val (min, max) = figureBox(figure)
                add(region to projectBox(sceneToScreen, min, max))
            }
            scene.roundInfo?.let { info ->
                val center = sceneToScreen.transformPosition(Vector3f(info.x.toFloat(), info.y.toFloat(), info.z.toFloat()))
                val halfWidth = ROUND_INFO_HALF_WIDTH * scale
                val halfHeight = ROUND_INFO_HALF_HEIGHT * scale
                add(GuideSceneRegion.ROUND_INFO to ProjectedBox(center.x - halfWidth, center.y - halfHeight, center.x + halfWidth, center.y + halfHeight, center.z))
            }
            scene.playerInfo?.let { info ->
                playerPanelBoxes(info).forEach { (min, max) -> add(GuideSceneRegion.PLAYER_INFO to projectBox(sceneToScreen, min, max)) }
            }
        }
        return candidates
            .filter { (_, box) -> box.contains(mouseX.toDouble(), mouseY.toDouble()) }
            .maxByOrNull { (_, box) -> box.depth }
            ?.let { (region, box) ->
                GuideSceneHover(
                    region = region,
                    left = floor(box.minX).toInt(),
                    top = floor(box.minY).toInt(),
                    right = ceil(box.maxX).toInt(),
                    bottom = ceil(box.maxY).toInt(),
                )
            }
    }

    /**
     * 找出滑鼠指著、離鏡頭最近且有 [GuideSceneTile.key] 的牌。
     *
     * @param scene 場景。
     * @param sceneToScreen 場景座標換算成畫面座標的矩陣。
     * @param mouseX 滑鼠水平位置。
     * @param mouseY 滑鼠垂直位置。
     * @return 牌的識別值。沒有指著這樣的牌時為 null。
     */
    private fun hoveredTile(scene: GuideScene, sceneToScreen: Matrix4f, mouseX: Int, mouseY: Int): Int? = scene.tiles
        .mapNotNull { tile -> tile.key?.let { key -> key to projectBox(tileModelMatrix(sceneToScreen, tile), tileModelMin(), tileModelMax()) } }
        .filter { (_, box) -> box.contains(mouseX.toDouble(), mouseY.toDouble()) }
        .maxByOrNull { (_, box) -> box.depth }
        ?.first

    /**
     * 玩家資訊面板在場景座標中的大略範圍，與遊戲中面板的位置相同。
     *
     * @param info 玩家資訊。
     * @return 各座位面板的最小角與最大角。
     */
    private fun playerPanelBoxes(info: GuideScenePlayerInfo): List<Pair<Vector3f, Vector3f>> {
        val centerX = info.x.toFloat()
        val centerZ = info.z.toFloat()
        val y = (info.y + PLAYER_PANEL_HEIGHT).toFloat()
        return listOf(
            Pair(Vector3f(centerX - PLAYER_PANEL_HALF_WIDTH, y - PLAYER_PANEL_HALF_HEIGHT, centerZ - PLAYER_PANEL_DISTANCE), Vector3f(centerX + PLAYER_PANEL_HALF_WIDTH, y + PLAYER_PANEL_HALF_HEIGHT, centerZ - PLAYER_PANEL_DISTANCE)),
            Pair(Vector3f(centerX - PLAYER_PANEL_HALF_WIDTH, y - PLAYER_PANEL_HALF_HEIGHT, centerZ + PLAYER_PANEL_DISTANCE), Vector3f(centerX + PLAYER_PANEL_HALF_WIDTH, y + PLAYER_PANEL_HALF_HEIGHT, centerZ + PLAYER_PANEL_DISTANCE)),
            Pair(Vector3f(centerX - PLAYER_PANEL_DISTANCE, y - PLAYER_PANEL_HALF_HEIGHT, centerZ - PLAYER_PANEL_HALF_WIDTH), Vector3f(centerX - PLAYER_PANEL_DISTANCE, y + PLAYER_PANEL_HALF_HEIGHT, centerZ + PLAYER_PANEL_HALF_WIDTH)),
            Pair(Vector3f(centerX + PLAYER_PANEL_DISTANCE, y - PLAYER_PANEL_HALF_HEIGHT, centerZ - PLAYER_PANEL_HALF_WIDTH), Vector3f(centerX + PLAYER_PANEL_DISTANCE, y + PLAYER_PANEL_HALF_HEIGHT, centerZ + PLAYER_PANEL_HALF_WIDTH)),
        )
    }

    /**
     * 一個人物在場景中的範圍。
     *
     * @param figure 人物。
     * @return 範圍的最小角與最大角。
     */
    private fun figureBox(figure: GuideSceneFigure): Pair<Vector3f, Vector3f> = Pair(
        first = Vector3f((figure.x - FIGURE_HALF_WIDTH).toFloat(), figure.y.toFloat(), (figure.z - FIGURE_HALF_WIDTH).toFloat()),
        second = Vector3f((figure.x + FIGURE_HALF_WIDTH).toFloat(), (figure.y + FIGURE_HEIGHT).toFloat(), (figure.z + FIGURE_HALF_WIDTH).toFloat()),
    )

    /**
     * 依序繪製麻將機器人。
     *
     * @param figures 要繪製的角色。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 頂點緩衝。
     */
    private fun renderFigures(
        figures: List<GuideSceneFigure>,
        context: GuiCanvas,
        consumers: MultiBufferSource,
    ) {
        val matrices = context.graphics.pose()
        figures.forEach { figure ->
            if (figure.alpha <= 0f) return@forEach
            matrices.pushPose()
            matrices.translate(figure.x, figure.y, figure.z)
            MahjongBotModel.render(
                faceAssetKey = figure.faceAssetKey,
                yaw = figure.yaw,
                matrices = matrices,
                vertexConsumers = consumers,
                light = FULL_LIGHT,
                seated = figure.seated,
                swingProgress = figure.swingProgress,
                alpha = figure.alpha,
            )
            matrices.popPose()
        }
    }

    /**
     * 繪製骰子、點棒或牌尺。
     *
     * @param prop 要繪製的用品。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 頂點緩衝。
     */
    private fun renderProp(prop: GuideSceneProp, context: GuiCanvas, consumers: MultiBufferSource) {
        val matrices = context.graphics.pose()
        val scale = prop.scale.toFloat()
        matrices.pushPose()
        matrices.translate(prop.x, prop.y, prop.z)
        matrices.scale(scale, scale, scale)
        when (prop) {
            is GuideSceneProp.Dice -> MahjongDiceModel.render(
                point = prop.point,
                yaw = prop.yaw,
                rotation = null,
                matrices = matrices,
                vertexConsumers = consumers,
                light = FULL_LIGHT,
            )
            is GuideSceneProp.ScoringStick -> MahjongScoringStickModel.render(
                denomination = prop.denomination,
                yaw = prop.yaw,
                matrices = matrices,
                vertexConsumers = consumers,
                light = FULL_LIGHT,
            )
            is GuideSceneProp.Ruler -> MahjongRulerModel.render(
                color = prop.color,
                posture = prop.posture,
                yaw = prop.yaw,
                matrices = matrices,
                vertexConsumers = consumers,
                light = FULL_LIGHT,
            )
        }
        matrices.popPose()
    }

    /**
     * 畫出浮在桌上的局況與玩家資訊，內容與遊戲中相同。局況會轉向鏡頭。
     *
     * @param scene 場景。
     * @param rotation 場景視角。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 頂點緩衝。
     */
    private fun renderInfo(
        scene: GuideScene,
        rotation: Matrix4f,
        context: GuiCanvas,
        consumers: MultiBufferSource,
    ) {
        val matrices = context.graphics.pose()
        scene.tableStatus?.let { status ->
            val towardViewer = Matrix4f(rotation).invert().transformDirection(Vector3f(0f, 0f, 1f))
            val content = TableStatusPanelContent(
                seats = status.seats,
                dealerSeat = status.dealerSeat,
                tableFacing = MahjongTableFacing.NORTH,
                page = status.page,
                remainingCount = status.remainingCount,
                viewerYaw = TableStatusPanelRenderer.viewerYaw(towardViewer.x.toDouble(), towardViewer.z.toDouble()),
                turnOpacity = { seat -> if (seat == status.turnSeat) 1f else 0f },
            )
            matrices.pushPose()
            matrices.translate(status.x, status.y, status.z)
            tableStatusPanel.render(content = content, matrices = matrices, consumers = consumers)
            matrices.popPose()
        }
        scene.roundInfo?.let { info ->
            // 抵銷場景視角得出正對畫面的轉向，直立的面板據此選擇畫哪一面，文字不會左右相反。
            val facingScreen = Quaternionf().setFromNormalized(rotation).conjugate().rotateY(Math.PI.toFloat())
            val front = Vector3f(0f, 0f, 1f).rotateY(-Math.toRadians(info.yaw.toDouble()).toFloat())
            matrices.pushPose()
            matrices.translate(info.x, info.y, info.z)
            roundInfoPanel.render(
                lines = info.lines,
                offlinePaused = false,
                facing = UprightPanelFacing.rotation(facingScreen, toCamera = front),
                matrices = matrices,
                consumers = consumers,
            )
            matrices.popPose()
        }
        scene.playerInfo?.let { info ->
            val content = PlayerInfoPanelContent(
                players = info.players,
                dealerPlayerId = info.dealerPlayerId,
                tableFacing = MahjongTableFacing.NORTH,
                historyMatchId = info.historyMatchId,
                readiness = info.readiness,
            )
            matrices.pushPose()
            matrices.translate(info.x, info.y, info.z)
            playerInfoPanel.render(content = content, matrices = matrices, consumers = consumers) { it in info.shownSeats }
            matrices.popPose()
        }
    }

    /**
     * 在胡牌張的位置畫出胡牌特效，與半透明的東西一起最後畫，不擋住後面的牌。
     *
     * @param client 目前客戶端。
     * @param effects 要畫的特效。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 頂點緩衝。
     */
    private fun renderWinEffects(
        client: Minecraft,
        effects: List<GuideSceneWinEffect>,
        context: GuiCanvas,
        consumers: MultiBufferSource,
    ) {
        if (effects.isEmpty()) return
        val geometry = winEffectGeometry
            ?: WinCelebrationEffectGeometry(TridentModel(client.entityModels.bakeLayer(ModelLayers.TRIDENT))).also { winEffectGeometry = it }
        val matrices = context.graphics.pose()
        effects.forEach { effect ->
            matrices.pushPose()
            matrices.translate(effect.x, effect.y, effect.z)
            geometry.render(
                elapsedTicks = effect.elapsedTicks,
                seed = effect.seed,
                matrices = matrices,
                vertexConsumers = consumers,
                light = FULL_LIGHT,
            )
            matrices.popPose()
        }
    }

    /**
     * 畫出平放在桌面上的牌面圖案。
     *
     * @param projections 要畫的圖案。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 頂點緩衝。
     */
    private fun renderTileProjections(projections: List<GuideSceneTileProjection>, context: GuiCanvas, consumers: MultiBufferSource) {
        val matrices = context.graphics.pose()
        projections.forEach { tile ->
            val center = tile.projection.center
            matrices.pushPose()
            matrices.translate(center.x, center.y, center.z)
            tileFaces.renderTableProjection(
                assetKey = tile.assetKey,
                projection = tile.projection,
                size = tile.size,
                matrices = matrices,
                consumers = consumers,
            )
            matrices.popPose()
        }
    }

    /**
     * 這張牌是否以半透明方式繪製。看不到牌面的牌以未知牌畫出，不是半透明。
     *
     * @param tile 場景中的牌。
     * @return 半透明時為 true。
     */
    private fun isTranslucent(tile: GuideSceneTile): Boolean = tile.assetKey?.let { assetKey ->
        MahjongTileItemRenderer.isTranslucent(appearanceId = BuiltInMinecraftTileAppearances.DEFAULT.id, assetKey = assetKey)
    } == true

    /**
     * 以對局中相同的擺法與姿態繪製一張牌。
     *
     * @param tile 要繪製的牌。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 頂點緩衝。
     */
    private fun renderTile(tile: GuideSceneTile, context: GuiCanvas, consumers: MultiBufferSource) {
        val matrices = context.graphics.pose()
        matrices.pushPose()
        matrices.translate(tile.x, tile.y, tile.z)
        matrices.scale(tile.scale.toFloat(), tile.scale.toFloat(), tile.scale.toFloat())
        // 往前進方向的傾斜繞牌底、以世界水平軸旋轉，在朝向之前套用，與對局中的牌相同。
        if (tile.lean.degrees != 0.0f) {
            matrices.mulPose(Quaternionf().rotateAxis(Math.toRadians(tile.lean.degrees.toDouble()).toFloat(), tile.lean.axisX.toFloat(), tile.lean.axisY.toFloat(), tile.lean.axisZ.toFloat()))
        }
        matrices.mulPose(Axis.YP.rotationDegrees(-tile.yaw + HALF_TURN_DEGREES))
        val poseDegrees = tile.poseDegrees ?: tile.pose.rotationDegrees
        matrices.mulPose(Axis.XP.rotationDegrees(poseDegrees))
        val (offsetX, offsetY, offsetZ) = poseOffset(tile)
        matrices.translate(offsetX, offsetY, offsetZ)
        val tileConsumers = if (tile.dimmed) MultiBufferSource { ColorScalingVertexConsumer(delegate = consumers.getBuffer(it), brightness = DIMMED_BRIGHTNESS) } else consumers
        val overlay = if (tile.reddened) REDDENED_OVERLAY else OverlayTexture.NO_OVERLAY
        val assetKey = tile.assetKey
        if (assetKey == null) {
            MahjongTileItemRenderer.renderUnknownWithAppearance(
                appearanceId = BuiltInMinecraftTileAppearances.DEFAULT.id,
                mode = ItemDisplayContext.HEAD,
                matrices = matrices,
                vertexConsumers = tileConsumers,
                light = FULL_LIGHT,
                overlay = overlay,
            )
        } else {
            MahjongTileItemRenderer.renderWithAppearance(
                appearanceId = BuiltInMinecraftTileAppearances.DEFAULT.id,
                assetKey = assetKey,
                mode = ItemDisplayContext.HEAD,
                matrices = matrices,
                vertexConsumers = tileConsumers,
                light = FULL_LIGHT,
                overlay = overlay,
            )
            tileFaces.renderModelLabels(assetKey, matrices, tileConsumers, FULL_LIGHT)
        }
        matrices.popPose()
    }

    /**
     * 讓牌繞牌底翻轉所需的補償位移，在翻轉之後套用。
     *
     * @param tile 場景中的牌。
     * @return 補償位移。
     */
    private fun poseOffset(tile: GuideSceneTile): Triple<Double, Double, Double> = tile.poseDegrees
        ?.let(MahjongTileEntityRenderer::displayPoseOriginOffset)
        ?: MahjongTileEntityRenderer.poseOriginOffset(tile.pose.rotationDegrees)

    /**
     * 為牌畫上貼著輪廓的外框：先畫一個比牌大一圈的單色長方體，再把牌畫回上面，只留下周圍一圈。
     * 外框與遊戲中的發光一樣不被其他東西擋住。
     *
     * @param client 目前客戶端。
     * @param outlined 要畫外框的牌與外框的 RGB 顏色。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param expansionOf 每張牌的外框往外擴的距離，以場景座標（方塊）為單位。
     */
    private fun renderOutlines(
        client: Minecraft,
        outlined: List<Pair<GuideSceneTile, Int>>,
        context: GuiCanvas,
        expansionOf: (GuideSceneTile) -> Float,
    ) {
        if (outlined.isEmpty()) return
        val sceneMatrix = context.graphics.pose().last().pose()
        RenderSystem.disableDepthTest()
        RenderSystem.disableCull()
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        val buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
        outlined.forEach { (tile, color) ->
            val grow = Vector3f(expansionOf(tile))
            addBox(
                buffer = buffer,
                matrix = tileModelMatrix(sceneMatrix, tile),
                min = tileModelMin().sub(grow),
                max = tileModelMax().add(grow),
                color = color,
            )
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow())
        RenderSystem.enableCull()
        RenderSystem.enableDepthTest()
        val consumers = client.renderBuffers().bufferSource()
        outlined.forEach { (tile, _) -> renderTile(tile, context, consumers) }
        consumers.endBatch()
    }

    /**
     * 牌模型座標換算成畫面座標的矩陣：與繪製牌時相同的位置、朝向、姿態與姿態補償。
     *
     * @param sceneMatrix 場景座標換算成畫面座標的矩陣。
     * @param tile 場景中的牌。
     * @return 以牌的幾何中心為原點的矩陣。
     */
    private fun tileModelMatrix(sceneMatrix: Matrix4f, tile: GuideSceneTile): Matrix4f {
        val (offsetX, offsetY, offsetZ) = poseOffset(tile)
        return Matrix4f(sceneMatrix)
            .translate(tile.x.toFloat(), tile.y.toFloat(), tile.z.toFloat())
            .scale(tile.scale.toFloat())
            .rotateY(Math.toRadians((-tile.yaw + HALF_TURN_DEGREES).toDouble()).toFloat())
            .rotateX(Math.toRadians((tile.poseDegrees ?: tile.pose.rotationDegrees).toDouble()).toFloat())
            .translate(offsetX.toFloat(), offsetY.toFloat(), offsetZ.toFloat())
    }

    /** 以牌的幾何中心為原點時，牌的最小角。 */
    private fun tileModelMin(): Vector3f = Vector3f(
        -(MahjongTileSize.BASE.width / 2.0).toFloat(),
        -(MahjongTileSize.BASE.height / 2.0).toFloat(),
        -(MahjongTileSize.BASE.depth / 2.0).toFloat(),
    )

    /** 以牌的幾何中心為原點時，牌的最大角。 */
    private fun tileModelMax(): Vector3f = Vector3f(
        (MahjongTileSize.BASE.width / 2.0).toFloat(),
        (MahjongTileSize.BASE.height / 2.0).toFloat(),
        (MahjongTileSize.BASE.depth / 2.0).toFloat(),
    )

    /**
     * 計算長方體八個角在畫面上的外接矩形與深度。
     *
     * @param matrix 長方體座標換算成畫面座標的矩陣。
     * @param min 最小角。
     * @param max 最大角。
     * @return 畫面上的外接矩形。深度越大越靠近鏡頭。
     */
    private fun projectBox(matrix: Matrix4f, min: Vector3f, max: Vector3f): ProjectedBox {
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var depth = 0f
        for (x in floatArrayOf(min.x, max.x)) {
            for (y in floatArrayOf(min.y, max.y)) {
                for (z in floatArrayOf(min.z, max.z)) {
                    val point = matrix.transformPosition(Vector3f(x, y, z))
                    minX = min(minX, point.x)
                    maxX = max(maxX, point.x)
                    minY = min(minY, point.y)
                    maxY = max(maxY, point.y)
                    depth += point.z / BOX_CORNERS
                }
            }
        }
        return ProjectedBox(minX, minY, maxX, maxY, depth)
    }

    /**
     * 加入一個單色長方體的六個面。
     *
     * @param buffer 以四邊形、位置加顏色格式開始的緩衝。
     * @param matrix 長方體座標換算成畫面座標的矩陣。
     * @param min 長方體的最小角。
     * @param max 長方體的最大角。
     * @param color RGB 顏色。
     */
    private fun addBox(buffer: BufferBuilder, matrix: Matrix4f, min: Vector3f, max: Vector3f, color: Int) {
        val red = color shr RED_SHIFT and CHANNEL_MASK
        val green = color shr GREEN_SHIFT and CHANNEL_MASK
        val blue = color and CHANNEL_MASK
        val faces = listOf(
            listOf(Vector3f(min.x, min.y, max.z), Vector3f(max.x, min.y, max.z), Vector3f(max.x, max.y, max.z), Vector3f(min.x, max.y, max.z)),
            listOf(Vector3f(min.x, min.y, min.z), Vector3f(min.x, max.y, min.z), Vector3f(max.x, max.y, min.z), Vector3f(max.x, min.y, min.z)),
            listOf(Vector3f(min.x, min.y, min.z), Vector3f(min.x, min.y, max.z), Vector3f(min.x, max.y, max.z), Vector3f(min.x, max.y, min.z)),
            listOf(Vector3f(max.x, min.y, min.z), Vector3f(max.x, max.y, min.z), Vector3f(max.x, max.y, max.z), Vector3f(max.x, min.y, max.z)),
            listOf(Vector3f(min.x, max.y, min.z), Vector3f(min.x, max.y, max.z), Vector3f(max.x, max.y, max.z), Vector3f(max.x, max.y, min.z)),
            listOf(Vector3f(min.x, min.y, min.z), Vector3f(max.x, min.y, min.z), Vector3f(max.x, min.y, max.z), Vector3f(min.x, min.y, max.z)),
        )
        faces.flatten().forEach { corner ->
            buffer.addVertex(matrix, corner.x, corner.y, corner.z).setColor(red, green, blue, CHANNEL_MASK).finishVertex()
        }
    }

    /**
     * 用原版繪製器畫出實體。坐姿的實體在繪製期間騎在不在世界中的座位上。
     *
     * 原版依實體與鏡頭的距離決定是否畫名牌。實體不在世界中，繪製前放到遠離鏡頭的位置，名牌就不會出現。
     *
     * @param client 目前客戶端。
     * @param entities 要畫的生物。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 繪製用的頂點緩衝。
     */
    private fun renderEntities(
        client: Minecraft,
        entities: List<GuideSceneEntity>,
        context: GuiCanvas,
        consumers: MultiBufferSource,
    ) {
        if (entities.isEmpty()) return
        val world = client.level ?: return
        val dispatcher = client.entityRenderDispatcher
        val seat = seatEntity(world)
        dispatcher.setRenderShadow(false)
        try {
            entities.forEach { figure ->
                if (!canDraw(figure, dispatcher)) return@forEach
                val draw = { renderEntity(figure, seat, dispatcher, context, consumers) }
                val guard = figure.guard
                if (guard == null) draw() else guard.run(draw)
            }
        } finally {
            dispatcher.setRenderShadow(true)
        }
    }

    /**
     * 判斷一個實體這一幀要不要畫：不透明度為 0 時不畫。半透明時只有原版生物繪製器畫的生物能畫，其他不畫。
     *
     * @param figure 要畫的實體與不透明度。
     * @param dispatcher 原版實體繪製器。
     * @return 要畫時為 true。
     */
    private fun canDraw(figure: GuideSceneEntity, dispatcher: EntityRenderDispatcher): Boolean = when {
        figure.alpha <= 0f -> false
        figure.alpha >= 1f -> true
        else -> figure.entity is LivingEntity && dispatcher.getRenderer(figure.entity) is LivingEntityRenderer<*, *>
    }

    /**
     * 畫出一個實體，畫完後離開座位，不影響同一個實體在其他畫面的繪製。
     *
     * @param figure 要畫的實體與位置。
     * @param seat 坐姿使用的座位。
     * @param dispatcher 原版實體繪製器。
     * @param context GUI 繪製上下文，矩陣已套用場景視角。
     * @param consumers 繪製用的頂點緩衝。
     */
    private fun renderEntity(
        figure: GuideSceneEntity,
        seat: Entity,
        dispatcher: EntityRenderDispatcher,
        context: GuiCanvas,
        consumers: MultiBufferSource,
    ) {
        val entity = figure.entity
        entity.stopRiding()
        if (figure.seated) entity.startRiding(seat, true)
        try {
            entity.setPos(0.0, DETACHED_Y, 0.0)
            // 披風角度取決於披風位置落後實體位置多少；場景實體不跑遊戲刻，對齊後披風像靜止的玩家一樣自然垂下。
            if (entity is AbstractClientPlayer) alignCloak(entity)
            if (entity is LivingEntity) {
                entity.yBodyRot = figure.yaw
                entity.yBodyRotO = figure.yaw
                entity.yHeadRot = figure.yaw
                entity.yHeadRotO = figure.yaw
                entity.swingingArm = InteractionHand.MAIN_HAND
                entity.attackAnim = figure.swingProgress
                entity.oAttackAnim = figure.swingProgress
            }
            entity.setYRot(figure.yaw)
            entity.yRotO = figure.yaw
            entity.setXRot(0f)
            entity.xRotO = 0f
            val render = { dispatcher.render(entity, figure.x, figure.y, figure.z, figure.yaw, 1f, context.graphics.pose(), consumers, FULL_LIGHT) }
            if (figure.alpha < 1f) SceneEntityTranslucency.render(figure.alpha, render) else render()
        } finally {
            entity.stopRiding()
            if (entity is LivingEntity) {
                entity.attackAnim = 0f
                entity.oAttackAnim = 0f
            }
        }
    }

    /**
     * 把披風位置與前一刻位置都對齊到玩家目前的位置，並清除走路晃動，讓披風照原版靜止時的角度垂下。
     *
     * @param player 場景中的玩家模型。
     */
    private fun alignCloak(player: AbstractClientPlayer) {
        player.xCloak = player.x
        player.yCloak = player.y
        player.zCloak = player.z
        player.xCloakO = player.x
        player.yCloakO = player.y
        player.zCloakO = player.z
        player.xo = player.x
        player.yo = player.y
        player.zo = player.z
        player.bob = 0f
        player.oBob = 0f
    }

    /**
     * 取得屬於 [world] 的座位實體。世界改變時重建。
     *
     * @param world 目前客戶端世界。
     * @return 不在世界中的座位實體。
     */
    private fun seatEntity(world: ClientLevel): Entity {
        seatEntity?.takeIf { it.level() === world }?.let { return it }
        seatEntity?.discard()
        return MahjongStoolSeatEntity(type = ModEntities.mahjongStoolSeat, world = world).also { seatEntity = it }
    }

    /** 釋放預覽實體。 */
    override fun close() {
        seatEntity?.discard()
        seatEntity = null
    }

    /**
     * 建立先水平旋轉、再往下俯視的視角旋轉。
     *
     * @param pitchDegrees 俯視角度。
     * @param yawDegrees 水平旋轉角度。
     * @return 視角旋轉矩陣。
     */
    private fun rotation(pitchDegrees: Float, yawDegrees: Float): Matrix4f = Matrix4f()
        .rotateX(Math.toRadians(pitchDegrees.toDouble()).toFloat())
        .rotateY(Math.toRadians(yawDegrees.toDouble()).toFloat())

    /**
     * 計算可轉動場景的範圍：以場景中心為轉軸，取各個水平角度都放得下的大小，轉動時場景不會忽大忽小，
     * 中心也固定在畫面同一點。
     *
     * @param scene 可轉動的場景。
     * @param rotation 目前的視角旋轉。
     * @return 置中於轉軸、各角度都放得下的範圍。
     */
    private fun rotatableBounds(scene: GuideScene, rotation: Matrix4f): ProjectedBounds {
        val unrotated = projectedBounds(scene, Matrix4f())
        val pivot = Vector3f(unrotated.centerX, (unrotated.minY + unrotated.maxY) / 2f, sceneCenterZ(scene))
        var halfWidth = 0f
        var halfHeight = 0f
        for (step in 0 until ROTATION_SAMPLES) {
            val sample = rotation(scene.view.pitchDegrees, step * FULL_TURN_DEGREES / ROTATION_SAMPLES)
            val bounds = projectedBounds(scene, sample)
            val center = sample.transformPosition(Vector3f(pivot))
            halfWidth = max(halfWidth, max(center.x - bounds.minX, bounds.maxX - center.x))
            halfHeight = max(halfHeight, max(center.y - bounds.minY, bounds.maxY - center.y))
        }
        val center = rotation.transformPosition(Vector3f(pivot))
        return ProjectedBounds(minX = center.x - halfWidth, maxX = center.x + halfWidth, minY = center.y - halfHeight, maxY = center.y + halfHeight)
    }

    /**
     * 場景在 Z 方向的中心：有顯示或框住的範圍時取該範圍，否則取所有方塊、角色與牌。
     *
     * @param scene 場景。
     * @return Z 方向範圍的中點。
     */
    private fun sceneCenterZ(scene: GuideScene): Float {
        (scene.focus ?: scene.frame)?.let { return ((it.minZ + it.maxZ) / 2.0).toFloat() }
        val zs = scene.blocks.flatMap { listOf(it.position.z.toDouble(), it.position.z + 1.0) } +
            scene.figures.map { it.z } +
            scene.tiles.map { it.z } +
            scene.props.map { it.z }
        return ((zs.min() + zs.max()) / 2.0).toFloat()
    }

    /**
     * 計算場景旋轉後在畫面平面上的範圍。
     *
     * @param scene 場景。
     * @param rotation 場景視角。
     * @return 旋轉後的範圍，Y 朝上。
     */
    private fun projectedBounds(scene: GuideScene, rotation: Matrix4f): ProjectedBounds {
        var minX = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        /** 將一個場景點納入範圍。 */
        fun include(x: Double, y: Double, z: Double) {
            val point = rotation.transformPosition(Vector3f(x.toFloat(), y.toFloat(), z.toFloat()))
            minX = min(minX, point.x)
            maxX = max(maxX, point.x)
            minY = min(minY, point.y)
            maxY = max(maxY, point.y)
        }

        /** 將一個長方體的八個角納入範圍。 */
        fun includeBox(minCorner: Vector3f, maxCorner: Vector3f) {
            for (x in floatArrayOf(minCorner.x, maxCorner.x)) {
                for (y in floatArrayOf(minCorner.y, maxCorner.y)) {
                    for (z in floatArrayOf(minCorner.z, maxCorner.z)) include(x.toDouble(), y.toDouble(), z.toDouble())
                }
            }
        }
        val focus = scene.focus ?: scene.frame
        if (focus != null) {
            includeBox(
                minCorner = Vector3f(focus.minX.toFloat(), focus.minY.toFloat(), focus.minZ.toFloat()),
                maxCorner = Vector3f(focus.maxX.toFloat(), focus.maxY.toFloat(), focus.maxZ.toFloat()),
            )
            return ProjectedBounds(minX = minX, maxX = maxX, minY = minY, maxY = maxY)
        }
        scene.tiles.forEach { tile ->
            val tileReach = (MahjongTileSize.BASE.height * tile.scale).toFloat()
            val center = Vector3f(tile.x.toFloat(), tile.y.toFloat(), tile.z.toFloat())
            includeBox(Vector3f(center).sub(tileReach, 0f, tileReach), Vector3f(center).add(tileReach, tileReach, tileReach))
        }
        scene.blocks.forEach { block ->
            val corner = Vector3f(block.position.x.toFloat(), block.position.y.toFloat(), block.position.z.toFloat())
            includeBox(corner, Vector3f(corner).add(1f, 1f, 1f))
        }
        scene.figures.forEach { figure ->
            val (min, max) = figureBox(figure)
            includeBox(min, max)
        }
        scene.props.forEach { prop ->
            val radius = (prop.radius * prop.scale).toFloat()
            val center = Vector3f(prop.x.toFloat(), prop.y.toFloat(), prop.z.toFloat())
            includeBox(Vector3f(center).sub(radius, 0f, radius), Vector3f(center).add(radius, (prop.height * prop.scale).toFloat(), radius))
        }
        scene.roundInfo?.let { info ->
            val center = Vector3f(info.x.toFloat(), info.y.toFloat(), info.z.toFloat())
            includeBox(Vector3f(center).sub(ROUND_INFO_HALF_WIDTH, ROUND_INFO_HALF_HEIGHT, ROUND_INFO_HALF_WIDTH), Vector3f(center).add(ROUND_INFO_HALF_WIDTH, ROUND_INFO_HALF_HEIGHT, ROUND_INFO_HALF_WIDTH))
        }
        scene.playerInfo?.let { info -> playerPanelBoxes(info).forEach { (min, max) -> includeBox(min, max) } }
        return ProjectedBounds(minX = minX, maxX = maxX, minY = minY, maxY = maxY)
    }

    /**
     * 旋轉後的場景範圍。
     *
     * @property minX 最左側。
     * @property maxX 最右側。
     * @property minY 最下方。
     * @property maxY 最上方。
     */
    private data class ProjectedBounds(val minX: Float, val maxX: Float, val minY: Float, val maxY: Float) {
        /** 寬度，至少一格避免除以零。 */
        val width: Float = (maxX - minX).coerceAtLeast(1f)

        /** 高度，至少一格避免除以零。 */
        val height: Float = (maxY - minY).coerceAtLeast(1f)

        /** 水平中心。 */
        val centerX: Float = (minX + maxX) / 2f

        /** 垂直中心。 */
        val centerY: Float = (minY + maxY) / 2f
    }

    /**
     * 一樣東西在畫面上的外接矩形與深度。
     *
     * @property minX 左界。
     * @property minY 上界。
     * @property maxX 右界。
     * @property maxY 下界。
     * @property depth 深度，越大越靠近鏡頭。
     */
    private data class ProjectedBox(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float, val depth: Float) {
        /**
         * 指定位置是否在矩形內。
         *
         * @param x 水平位置。
         * @param y 垂直位置。
         * @return 在矩形內時為 true。
         */
        fun contains(x: Double, y: Double): Boolean = x >= minX && x <= maxX && y >= minY && y <= maxY
    }

    /**
     * 畫面上的矩形範圍。
     *
     * @property left 左界。
     * @property top 上界。
     * @property right 右界。
     * @property bottom 下界。
     */
    private data class ScreenRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        /**
         * 指定位置是否在範圍內。
         *
         * @param x 水平位置。
         * @param y 垂直位置。
         * @return 在範圍內時為 true。
         */
        fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom
    }

    /** 視角、尺寸與顏色。 */
    private companion object {
        /** 有遠近感的鏡頭至少看得到多近的東西。 */
        const val NEAR_DISTANCE: Float = 0.05f

        /** 有遠近感的鏡頭最遠看得到哪裡。 */
        const val FAR_DISTANCE: Float = 64f

        /** 場景佔可用範圍的比例，四周留一點空白。 */
        const val FILL_RATIO: Float = 0.92f

        /** 場景在 GUI 深度上的位置。前後已清除深度，只需落在投影範圍內。 */
        const val SCENE_Z: Double = 200.0

        /** 最亮的方塊與天空光照。 */
        const val FULL_LIGHT: Int = LightTexture.FULL_BRIGHT

        /** 調暗的牌相對原本的亮度。 */
        const val DIMMED_BRIGHTNESS: Float = 0.7f

        /** 染紅的牌的覆蓋色，與對局中旁觀時標示的牌相同。 */
        val REDDENED_OVERLAY: Int = OverlayTexture.pack(0, OverlayTexture.RED_OVERLAY_V)

        /** 繪製實體前放置的高度，遠離鏡頭，名牌不會出現。 */
        const val DETACHED_Y: Double = -10_000.0

        /** 計算範圍時，角色的半寬。 */
        const val FIGURE_HALF_WIDTH: Double = 0.45

        /** 計算範圍時，角色的高度。 */
        const val FIGURE_HEIGHT: Double = 1.4

        /** 局況面板在場景座標中的大略半寬。 */
        const val ROUND_INFO_HALF_WIDTH: Float = 0.9f

        /** 局況面板在場景座標中的大略半高。 */
        const val ROUND_INFO_HALF_HEIGHT: Float = 0.3f

        /** 玩家資訊面板離桌子中心的距離，與遊戲中相同。 */
        const val PLAYER_PANEL_DISTANCE: Float = 3.1f

        /** 玩家資訊面板中心離桌子底部的高度，與遊戲中相同。 */
        const val PLAYER_PANEL_HEIGHT: Double = 2.7

        /** 玩家資訊面板在場景座標中的大略半寬。 */
        const val PLAYER_PANEL_HALF_WIDTH: Float = 0.9f

        /** 玩家資訊面板在場景座標中的大略半高。 */
        const val PLAYER_PANEL_HALF_HEIGHT: Float = 0.35f

        /** 長方體的角數。 */
        const val BOX_CORNERS: Float = 8f

        /** 牌的擺放朝向與模型正面相差半圈，與對局中的牌相同。 */
        const val HALF_TURN_DEGREES: Float = 180f

        /** 計算可轉動場景的大小時取樣的水平角度數。 */
        const val ROTATION_SAMPLES: Int = 24

        /** 一整圈的角度。 */
        const val FULL_TURN_DEGREES: Float = 360f

        /** 外框的粗細，以 GUI 像素為單位。 */
        const val GLOW_PIXELS: Float = 1f

        /** 滑鼠指著的區塊的外框顏色。 */
        const val HOVER_COLOR: Int = 0xFFFFFF

        /** 方向光左右偏開的分量。 */
        const val SIDE_LIGHT: Float = 0.2f

        /** 方向光從上方照來的分量。 */
        const val UP_LIGHT: Float = 0.6f

        /** 方向光從鏡頭照向場景的分量。 */
        const val FRONT_LIGHT: Float = 1f

        /** 紅色通道的位移。 */
        const val RED_SHIFT: Int = 16

        /** 綠色通道的位移。 */
        const val GREEN_SHIFT: Int = 8

        /** 單一顏色通道的遮罩，也是不透明的 alpha。 */
        const val CHANNEL_MASK: Int = 0xFF
    }
}
