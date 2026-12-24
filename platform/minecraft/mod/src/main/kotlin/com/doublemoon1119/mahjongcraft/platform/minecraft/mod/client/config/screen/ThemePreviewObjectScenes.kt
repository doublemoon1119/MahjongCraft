package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.stick.v0.MahjongScoringStickDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideScene
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneBox
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneFigure
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneProp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneView
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.table.MahjongDicePoint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerColor
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.ruler.MahjongRulerPosture
import com.doublemoon1119.mahjongcraft.platform.minecraft.stick.MahjongScoringStickDenomination
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.UNKNOWN_TILE_ASSET_KEY
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** 主題預覽中只擺一種實體的場景，都放大到大約一格以上，可以拖動旋轉。 */
internal object ThemePreviewObjectScenes {
    /** 觀看時的水平角度。 */
    private const val YAW = 20f

    /** 觀看平放的東西時由上往下看的角度。 */
    private const val HIGH_PITCH = 40f

    /** 觀看立著的東西時由上往下看的角度。 */
    private const val LOW_PITCH = 22f

    /** 觀看麻將牌時由上往下看的角度，看得到立著與平放的牌面。 */
    private const val TILE_PITCH = 34f

    /** 平放的牌與立著的牌相隔幾張牌高。 */
    private const val FRONT_ROW_DISTANCE = 1.35

    /** 平放的牌之間的距離是立著的牌的幾倍。 */
    private const val FRONT_ROW_SPACING = 1.25

    /** 麻將牌放大的倍率。 */
    private const val TILE_SCALE = 8.0

    /** 骰子放大的倍率。 */
    private const val DICE_SCALE = 8.0

    /** 點棒放大的倍率。 */
    private const val STICK_SCALE = 3.0

    /** 扇形內側相鄰兩件中心的距離是寬度的幾倍，大於 1 才不會重疊。 */
    private const val FAN_SPACING = 1.25

    /** 點棒扇形由第一支到最後一支張開的角度。 */
    private const val STICK_FAN_DEGREES = 80.0

    /** 牌尺扇形由第一支到最後一支張開的角度。 */
    private const val RULER_FAN_DEGREES = 150.0

    /** 半圈的角度。 */
    private const val HALF_TURN_DEGREES = 180.0

    /** 扇形正中央那一件由前往後伸直時的朝向。 */
    private const val FAN_CENTRE_YAW = -90.0

    /** 觀看整副牌時由上往下看的角度，牌面才夠清楚。 */
    private const val TILE_SET_PITCH = 55f

    /** 整副牌相鄰兩列中心的距離是牌高的幾倍。 */
    private const val TILE_SET_ROW_SPACING = 1.15

    /** 整副牌右側那一組由第幾張的位置開始。 */
    private const val TILE_SET_RIGHT_COLUMN = 5

    /** 單獨擺在左側、露出牌背的牌與最左邊那張牌相隔幾張牌寬。 */
    private const val TILE_SET_BACK_COLUMN = -1.6

    /** 機器人的牌面。 */
    private const val BOT_FACE = "east"

    /** 立著的牌，由左到右。 */
    private val STANDING_FACES = listOf("m1", "p5", "s1", "east", "red_dragon")

    /** 平放的牌，由左到右。最後一張牌面朝下，露出牌背。 */
    private val LYING_TILES = listOf(
        "s7" to MahjongTilePose.FACE_UP,
        "green_dragon" to MahjongTilePose.FACE_UP,
        "p1" to MahjongTilePose.FACE_DOWN,
    )

    /** 整副牌的每一列，由後到前。每一組記錄由第幾張的位置開始，以及由左到右的牌面。 */
    private val TILE_SET_ROWS: List<Map<Int, List<String>>> = listOf(
        mapOf(
            0 to listOf("flower_plum", "flower_orchid", "flower_chrysanthemum", "flower_bamboo"),
            TILE_SET_RIGHT_COLUMN to listOf("flower_spring", "flower_summer", "flower_autumn", "flower_winter"),
        ),
        mapOf(
            0 to listOf("east", "south", "west", "north"),
            TILE_SET_RIGHT_COLUMN to listOf("red_dragon", "green_dragon", "white_dragon", UNKNOWN_TILE_ASSET_KEY),
        ),
    ) + listOf("m", "p", "s").map { suit -> mapOf(0 to (1..9).map { "$suit$it" }) }

    /** 牌面朝下擺在左側的牌，由後到前：標準牌與透明牌的牌背不同。 */
    private val TILE_SET_BACKS = listOf("m1", "transparent_m1")

    /**
     * 五張立著的牌，前面平放三張。
     *
     * @return 場景。
     */
    fun tiles(): GuideScene {
        val size = MahjongTileSize.BASE
        val step = (size.width + size.padding) * TILE_SCALE
        val frontZ = size.height * TILE_SCALE * FRONT_ROW_DISTANCE
        val tiles = centred(STANDING_FACES.size).zip(STANDING_FACES) { offset, face -> tile(face, MahjongTilePose.STANDING, offset * step, z = 0.0) } +
            centred(LYING_TILES.size).zip(LYING_TILES) { offset, (face, pose) -> tile(face, pose, offset * step * FRONT_ROW_SPACING, frontZ) }
        val halfWidth = step * STANDING_FACES.size / 2
        return scene(TILE_PITCH).copy(
            tiles = tiles,
            frame = GuideSceneBox(
                minX = -halfWidth,
                minY = 0.0,
                minZ = -size.depth * TILE_SCALE / 2,
                maxX = halfWidth,
                maxY = size.height * TILE_SCALE,
                maxZ = frontZ + size.height * TILE_SCALE / 2,
            ),
        )
    }

    /**
     * 牌面朝上的整副牌：花牌、字牌、萬子、筒子與索子各一列，字牌後面補上未知牌，左側另外擺兩張露出牌背的牌。
     *
     * @return 場景。
     */
    fun tileSet(): GuideScene {
        val size = MahjongTileSize.BASE
        val step = (size.width + size.padding) * TILE_SCALE
        val rowStep = size.height * TILE_SCALE * TILE_SET_ROW_SPACING
        val faces = TILE_SET_ROWS.flatMapIndexed { row, groups ->
            groups.flatMap { (start, faces) ->
                faces.mapIndexed { index, face -> tile(face, MahjongTilePose.FACE_UP, (start + index) * step, row * rowStep) }
            }
        }
        val backs = TILE_SET_BACKS.mapIndexed { index, face -> tile(face, MahjongTilePose.FACE_DOWN, TILE_SET_BACK_COLUMN * step, (index + 1) * rowStep) }
        return scene(TILE_SET_PITCH).copy(tiles = faces + backs)
    }

    /**
     * 三顆點數不同的骰子。
     *
     * @return 場景。
     */
    fun dice(): GuideScene = scene(HIGH_PITCH).copy(
        props = listOf(
            GuideSceneProp.Dice(MahjongDicePoint.ONE, x = -0.8, y = 0.0, z = 0.5, yaw = 20f, scale = DICE_SCALE),
            GuideSceneProp.Dice(MahjongDicePoint.FIVE, x = 0.8, y = 0.0, z = 0.6, yaw = -15f, scale = DICE_SCALE),
            GuideSceneProp.Dice(MahjongDicePoint.SIX, x = 0.1, y = 0.0, z = -0.8, yaw = 35f, scale = DICE_SCALE),
        ),
    )

    /**
     * 每種面額各一支點棒，排成扇形，面額由左到右變大。
     *
     * @return 場景。
     */
    fun scoringSticks(): GuideScene {
        val denominations = MahjongScoringStickDenomination.entries
        val places = fan(
            count = denominations.size,
            length = MahjongScoringStickDimensions.STICK_WIDTH * STICK_SCALE,
            width = MahjongScoringStickDimensions.STICK_DEPTH * STICK_SCALE,
            degrees = STICK_FAN_DEGREES,
        )
        return fanScene(
            props = places.zip(denominations) { place, denomination ->
                GuideSceneProp.ScoringStick(denomination, x = place.x, y = 0.0, z = place.z, yaw = place.yaw, scale = STICK_SCALE)
            },
        )
    }

    /**
     * 每種顏色各一支牌尺，排成扇形。
     *
     * @return 場景。
     */
    fun rulers(): GuideScene {
        val colors = MahjongRulerColor.entries
        val places = fan(
            count = colors.size,
            length = MahjongRulerDimensions.LENGTH,
            width = MahjongRulerDimensions.BROAD_SIDE,
            degrees = RULER_FAN_DEGREES,
        )
        return fanScene(places.zip(colors) { place, color -> GuideSceneProp.Ruler(color, MahjongRulerPosture.FLAT, x = place.x, y = 0.0, z = place.z, yaw = place.yaw) })
    }

    /**
     * 一位站著的麻將機器人。
     *
     * @return 場景。
     */
    fun bot(): GuideScene = scene(LOW_PITCH).copy(
        figures = listOf(GuideSceneFigure(faceAssetKey = BOT_FACE, x = 0.0, y = 0.0, z = 0.0, yaw = 0f, seated = false)),
    )

    /**
     * 正對扇形開口的場景。
     *
     * @param props 排成扇形的用品。
     * @return 場景。
     */
    private fun fanScene(props: List<GuideSceneProp>): GuideScene = scene(HIGH_PITCH).copy(
        props = props,
        view = GuideSceneView(yawDegrees = 0f, pitchDegrees = HIGH_PITCH),
    )

    /**
     * 把細長的東西排成往後張開的扇形。內側留下剛好不會重疊的距離。
     *
     * @param count 數量，至少兩件。
     * @param length 每一件的長度。
     * @param width 每一件的寬度。
     * @param degrees 由第一件到最後一件張開的角度。
     * @return 由左到右每一件的位置與朝向。
     */
    private fun fan(count: Int, length: Double, width: Double, degrees: Double): List<FanPlace> {
        val step = degrees / (count - 1)
        val innerRadius = width * FAN_SPACING / (2 * sin(radians(step / 2)))
        val radius = innerRadius + length / 2
        return centred(count).map { offset ->
            val angle = offset * step
            FanPlace(x = radius * sin(radians(angle)), z = -radius * cos(radians(angle)), yaw = (FAN_CENTRE_YAW + angle).toFloat())
        }
    }

    /**
     * 角度換算成弧度。
     *
     * @param degrees 角度。
     * @return 弧度。
     */
    private fun radians(degrees: Double): Double = degrees * PI / HALF_TURN_DEGREES

    /**
     * 還沒有放東西的場景。
     *
     * @param pitch 由上往下看的角度。
     * @return 場景。
     */
    private fun scene(pitch: Float): GuideScene = GuideScene(
        blocks = emptyList(),
        figures = emptyList(),
        tiles = emptyList(),
        view = GuideSceneView(yawDegrees = YAW, pitchDegrees = pitch),
        rotatable = true,
    )

    /**
     * 建立一張放大的牌。
     *
     * @param face 牌面資源鍵。
     * @param pose 擺法。
     * @param x 牌底中心的 X 座標。
     * @param z 牌底中心的 Z 座標。
     * @return 牌。
     */
    private fun tile(face: String, pose: MahjongTilePose, x: Double, z: Double): GuideSceneTile = GuideSceneTile(assetKey = face, x = x, y = 0.0, z = z, yaw = 0f, pose = pose, scale = TILE_SCALE)

    /**
     * 以 0 為中心、間隔 1 的位置。
     *
     * @param count 數量。
     * @return 由小到大的位置。
     */
    private fun centred(count: Int): List<Double> = List(count) { it - (count - 1) / 2.0 }

    /**
     * 扇形中的一個位置。
     *
     * @property x 中心的 X 座標。
     * @property z 中心的 Z 座標。
     * @property yaw 水平朝向。
     */
    private data class FanPlace(val x: Double, val z: Double, val yaw: Float)
}
