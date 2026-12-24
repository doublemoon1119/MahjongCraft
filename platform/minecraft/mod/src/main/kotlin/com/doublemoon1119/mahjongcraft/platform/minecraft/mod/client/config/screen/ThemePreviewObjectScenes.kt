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

    /** 相鄰點棒中心的距離是點棒寬度的幾倍。 */
    private const val STICK_SPACING = 1.8

    /** 相鄰牌尺中心的距離是牌尺寬度的幾倍。 */
    private const val RULER_SPACING = 2.4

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

    /** 平放的牌尺顏色，由前到後。最後方另外豎著一支無色的牌尺。 */
    private val RULER_COLORS = listOf(MahjongRulerColor.CLEAR, MahjongRulerColor.RED, MahjongRulerColor.YELLOW, MahjongRulerColor.GREEN, MahjongRulerColor.BLUE)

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
     * 每種面額各一支點棒，面額小的在前。
     *
     * @return 場景。
     */
    fun scoringSticks(): GuideScene {
        val denominations = MahjongScoringStickDenomination.entries
        val step = MahjongScoringStickDimensions.STICK_DEPTH * STICK_SCALE * STICK_SPACING
        return scene(HIGH_PITCH).copy(
            props = centred(denominations.size).zip(denominations) { offset, denomination ->
                GuideSceneProp.ScoringStick(denomination, x = 0.0, y = 0.0, z = -offset * step, yaw = 0f, scale = STICK_SCALE)
            },
        )
    }

    /**
     * 幾種顏色的牌尺平放，後方豎著一支。
     *
     * @return 場景。
     */
    fun rulers(): GuideScene {
        val step = MahjongRulerDimensions.BROAD_SIDE * RULER_SPACING
        val offsets = centred(RULER_COLORS.size + 1)
        return scene(HIGH_PITCH).copy(
            props = offsets.zip(RULER_COLORS) { offset, color ->
                GuideSceneProp.Ruler(color, MahjongRulerPosture.FLAT, x = 0.0, y = 0.0, z = -offset * step, yaw = 0f)
            } + GuideSceneProp.Ruler(MahjongRulerColor.CLEAR, MahjongRulerPosture.UPRIGHT, x = 0.0, y = 0.0, z = -offsets.last() * step, yaw = 0f),
        )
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
}
