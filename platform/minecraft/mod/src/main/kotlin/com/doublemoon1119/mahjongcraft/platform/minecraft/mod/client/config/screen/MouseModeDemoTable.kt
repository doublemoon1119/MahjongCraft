package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUp
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUpRow
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraFraming
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.TableCameraView
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTableStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTileGlow
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScenes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideViewer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeZoomLimit
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusPages
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.status.TableStatusSeat
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.tilted
import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks
import kotlin.math.abs
import kotlin.math.min
import kotlin.uuid.Uuid

/**
 * 滑鼠模式的示範牌桌，用於 HUD 位置編輯器、主題預覽與「如何開始」。
 *
 * 鏡頭、手牌的大小與傾斜都和對局中的滑鼠模式使用相同的計算，因此看得出 HUD 在實際對局中會擋住什麼。
 *
 * @property round 牌桌上的局面，要與畫面上的按鈕對得上。
 */
internal class MouseModeDemoTable(private val round: MouseModeDemoRound) {
    /**
     * 依一份設定看到的牌桌。
     *
     * @property scene 要畫的場景，自己的手牌已經移到鏡頭前面。
     * @property shot 鏡頭。
     * @property hand 自己的手牌在畫面的哪裡。
     */
    data class View(val scene: GuideScene, val shot: CameraShot, val hand: HandCloseUp)

    /** 牌桌上固定不變的東西。第一次使用時才建立。 */
    private val table: GuideScene by lazy(LazyThreadSafetyMode.NONE) { createTable() }

    /** 上一次計算的條件與結果。條件不變時沿用。 */
    private var computed: Triple<MouseModeConfig, Double, View>? = null

    /**
     * 以玩家的設定看著牌桌。
     *
     * @param config 滑鼠模式的個人設定。
     * @param aspect 畫面寬度除以高度。
     * @return 看到的牌桌。
     */
    fun view(config: MouseModeConfig, aspect: Double): View {
        computed?.let { (usedConfig, usedAspect, view) -> if (usedConfig == config && usedAspect == aspect) return view }
        return createView(config, aspect).also { computed = Triple(config, aspect, it) }
    }

    /** 計算鏡頭與手牌的位置，並組成場景。 */
    private fun createView(config: MouseModeConfig, aspect: Double): View {
        val ownHand = table.tiles.filter { it.region == GuideSceneRegion.OWN_HAND }
        val seat = MouseModeSeat(
            tableId = Uuid.NIL,
            seatIndex = VIEWER_SIDE,
            centerX = TABLE_CENTER,
            tabletopY = ownHand.first().y,
            centerZ = TABLE_CENTER,
            yaw = VIEWER_YAW,
        )
        val size = ClientHandTileLayoutController.HandSize.of(standing = ownHand.size, melds = 0, size = MahjongTileSize.BASE)
        val maximumZoom = MouseModeZoomLimit.of(
            aspect = aspect,
            pitchDegrees = config.pitchDegrees.toDouble(),
            tiltDegrees = config.handTilt.degrees.toDouble(),
            handWidth = size.width,
            tileSize = size.tileSize,
        )
        val shot = shot(seat, config, aspect, zoom = min(config.zoomPercent / PERCENT, maximumZoom))
        val (footX, footZ) = seat.handCenterAt(seat.handShift(ownHand.map { it.x to it.z }) ?: 0.0)
        val hand = HandCloseUp.of(
            shot = shot,
            normalShot = shot(seat, config, aspect, zoom = 1.0),
            row = HandCloseUpRow(
                foot = DiceAnimationVector(footX, seat.tabletopY, footZ),
                seatYaw = seat.yaw,
                tiltDegrees = config.handTilt.degrees.toDouble(),
                width = size.width,
                standingReach = size.standingReach,
                drawnReach = size.drawnReach,
                rightReach = size.rightReach,
                tileSize = size.tileSize,
            ),
            baseline = seat.handBaseline,
            obstacles = emptyList(),
            aspect = aspect,
        )
        val tiles = table.tiles.filter { config.wallEnabled || it.region != GuideSceneRegion.WALL }.map { tile ->
            if (tile.region != GuideSceneRegion.OWN_HAND) return@map tile
            val shown = TileDisplayTransform(DiceAnimationVector(tile.x, tile.y, tile.z), tile.yaw, tile.pose.rotationDegrees).tilted(config.handTilt.degrees.toFloat())
            tile.copy(x = tile.x + hand.offset.x, y = tile.y + hand.offset.y, z = tile.z + hand.offset.z, poseDegrees = shown.poseDegrees)
        }
        return View(scene = table.copy(blocks = table.blocks + ground(shot, aspect), tiles = tiles), shot = shot, hand = hand)
    }

    /** 以指定的倍率看著牌桌的鏡頭。 */
    private fun shot(seat: MouseModeSeat, config: MouseModeConfig, aspect: Double, zoom: Double): CameraShot = TableCameraFraming.of(
        view = TableCameraView(
            aspect = aspect,
            pitchDegrees = config.pitchDegrees.toDouble(),
            zoom = zoom,
        ),
    ).shot(seat.centerX, seat.tabletopY, seat.centerZ, seat.yaw)

    /** 鋪滿畫面的草地，只留下鏡頭看得到的方塊。 */
    private fun ground(shot: CameraShot, aspect: Double): List<GuideSceneBlock> = (-GROUND_RADIUS..GROUND_RADIUS).flatMap { x ->
        (-GROUND_RADIUS..GROUND_RADIUS).mapNotNull { z ->
            val (right, up) = shot.screenPosition(x + TABLE_CENTER, 0.0, z + TABLE_CENTER, aspect) ?: return@mapNotNull null
            if (abs(right) > GROUND_MARGIN || abs(up) > GROUND_MARGIN) return@mapNotNull null
            GuideSceneBlock(state = Blocks.GRASS_BLOCK.defaultBlockState(), position = BlockPos(x, -1, z))
        }
    }

    /** 擺好牌、三位對手與中央面板的牌桌。各家的資訊由 HUD 顯示，不畫浮在桌上的面板。 */
    private fun createTable(): GuideScene {
        val overview = GuideScenes.tableOverview(
            handFaces = round.hand,
            viewer = GuideViewer.current(),
            rivers = round.rivers,
            drawnTiles = MouseModeDemoRound.DRAWN_TILES,
        )
        val discard = overview.tiles.last { it.region == GuideSceneRegion.RIVER }
        // 牌牆最後一墩的上層翻開。
        val indicator = overview.tiles.filter { it.region == GuideSceneRegion.WALL }.let { wall -> wall.last { tile -> tile.y == wall.maxOf { it.y } } }
        val dealerSeat = overview.playerInfo?.players?.indexOfFirst { it.playerId == overview.playerInfo.dealerPlayerId } ?: 0
        val seats = overview.playerInfo?.players.orEmpty()
        val placement = MahjongTileTableLayout.tableStatusPlacement(0, 0, 0)
        val pages = TableStatusPages.of(overview.roundInfo?.lines.orEmpty(), hasObjects = false)
        return overview.copy(
            blocks = overview.blocks.filter { it.position.y >= 0 },
            tiles = overview.tiles.map { tile ->
                when {
                    tile === discard -> tile.copy(glow = GuideSceneTileGlow.LATEST_DISCARD)
                    tile === indicator -> tile.copy(assetKey = MouseModeDemoRound.INDICATOR, pose = MahjongTilePose.FACE_UP)
                    else -> tile
                }
            },
            roundInfo = null,
            playerInfo = null,
            tableStatus = GuideSceneTableStatus(
                seats = seats.map { player ->
                    TableStatusSeat(
                        seatWind = Wind.entries[(player.seatIndex - dealerSeat).mod(Wind.entries.size)],
                        score = player.score,
                        isFinished = false,
                    )
                },
                dealerSeat = dealerSeat,
                turnSeat = MouseModeDemoRound.DISCARDING_SEAT,
                page = pages.pageAt(0),
                remainingCount = pages.remainingCount,
                x = placement.x,
                y = placement.y,
                z = placement.z,
            ),
        )
    }

    private companion object {
        /** 桌子中心的水平座標，controller 位於原點方塊。 */
        const val TABLE_CENTER: Double = 0.5

        /** 坐在南側面向桌子的角度。 */
        const val VIEWER_YAW: Double = 180.0

        /** 鏡頭所在的座位只用來計算位置，座位編號不影響結果。 */
        const val VIEWER_SIDE: Int = 0

        /** 百分比換算成倍率。 */
        const val PERCENT: Double = 100.0

        /** 草地從桌子往外延伸的格數，縮到最小時也看不到邊緣。 */
        const val GROUND_RADIUS: Int = 24

        /** 方塊的中心離畫面中心多遠以內才畫，畫面邊緣為 1。 */
        const val GROUND_MARGIN: Double = 1.4
    }
}
