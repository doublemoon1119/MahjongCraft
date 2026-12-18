package com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * 依規則決定的桌面牌位配置。距離以 block 為單位，相對於通用的標準擺法。
 *
 * 桌子的大小所有規則共用。牌可以依 [tileScale] 縮小，其餘欄位調整牌在桌上的位置。
 *
 * @property wallInset 牌牆整體往桌心移動的距離，以標準大小的牌計算，實際距離跟著 [tileScale] 縮放。`0` 為標準位置。
 * @property wallStagger 四面牌牆錯開的方向。墩數太少、碰不到桌角的一面不錯開，也不套用 [wallCornerOverhang]，在桌邊左右置中。
 * @property wallCornerOverhang 每面牌牆在標準錯開之外，再往 [wallStagger] 那一端移動的距離，以標準大小的牌計算，實際距離跟著
 * [tileScale] 縮放。四面同向移動，轉角處由一面牌牆超出、相鄰牌牆的端點頂在它的側邊，形成風車形。`0` 為標準錯開。
 * @property wallYaw 每面牌牆繞自己的中心斜擺的角度（度）。[wallStagger] 錯開的那一端轉向坐在這一側的玩家，四面同向斜擺時
 * 不需要 [wallCornerOverhang] 也能形成風車形。`0` 為與桌邊平行。
 * - 必須是 360/256 度的整數倍：實體朝向以一圈 256 等分同步給客戶端，不在這個刻度上的角度到了客戶端會被四捨五入，牌就排不成
 *   一直線。例如 8.4375 度是 6 格。
 * - 範圍是 0 到 [MAX_WALL_YAW] 度。
 * 手牌與副露仍與桌邊平行，只沿自己的列移動讓開牌牆。
 * @property meldArea 副露擺放的區域。移出手牌的牌（例如花牌）接在副露後面。
 * @property claimedTileSideways 副露中被鳴的牌是否依來源方向橫放。`false` 時全部直立。
 * @property addedKan 加槓補上的牌的擺法。[TableAddedKanPlacement.BESIDE_CLAIMED_TILE] 需要 [claimedTileSideways]，
 * 且副露放在桌角。
 * @property discardArea 牌河的擺法。
 * @property highlightsLatestDiscard 是否讓最後打出、仍留在牌河的那張牌外框持續發光，方便在牌河裡找到它。玩家可以在
 * 自己的顯示設定關掉，但規則沒開時無法打開。
 * @property tileScale 桌上的牌相對 [MahjongTileSize.BASE] 的縮放倍率，範圍是 [MIN_TILE_SCALE] 到 `1.0`。
 * - 牌與牌之間的距離跟著縮放，牌牆（含 [wallInset] 與 [wallCornerOverhang]）、牌河與桌心的中央區域也以桌心為中心一起縮小。
 * - 牌與桌緣、桌角之間的距離不縮放。
 * - 拿在手上的牌與介面上的牌不受影響。
 */
data class TableTileLayoutProfile(
    val wallInset: Double = 0.0,
    val wallStagger: TableWallStagger = TableWallStagger.RIGHT,
    val wallCornerOverhang: Double = 0.0,
    val wallYaw: Double = 0.0,
    val meldArea: TableMeldArea = TableMeldArea.CORNER,
    val claimedTileSideways: Boolean = true,
    val addedKan: TableAddedKanPlacement = TableAddedKanPlacement.BESIDE_CLAIMED_TILE,
    val discardArea: TableDiscardArea = TableDiscardArea.ROWS,
    val highlightsLatestDiscard: Boolean = false,
    val tileScale: Double = 1.0,
) {
    init {
        require(tileScale.isFinite() && tileScale in MIN_TILE_SCALE..1.0) { "Tile scale must be between $MIN_TILE_SCALE and 1: $tileScale" }
        require(wallInset.isFinite() && wallInset >= 0.0) { "Wall inset must be a non-negative finite distance: $wallInset" }
        require(wallCornerOverhang.isFinite() && wallCornerOverhang >= 0.0) {
            "Wall corner overhang must be a non-negative finite distance: $wallCornerOverhang"
        }
        require(wallYaw.isFinite() && wallYaw in 0.0..MAX_WALL_YAW) { "Wall yaw must be between 0 and $MAX_WALL_YAW degrees: $wallYaw" }
        val yawSteps = wallYaw / WALL_YAW_STEP
        require(abs(yawSteps - yawSteps.roundToLong()) < WALL_YAW_STEP_TOLERANCE) {
            val lower = floor(yawSteps) * WALL_YAW_STEP
            "Wall yaw must be a multiple of 360/256 degrees, the step entity yaw is sent to clients in: $wallYaw " +
                "(nearest valid angles: $lower and ${lower + WALL_YAW_STEP})"
        }
        require(addedKan != TableAddedKanPlacement.BESIDE_CLAIMED_TILE || claimedTileSideways) {
            "An added kan can sit beside the claimed tile only when claimed tiles lie sideways"
        }
        require(meldArea == TableMeldArea.CORNER || addedKan == TableAddedKanPlacement.IN_ROW) {
            "Melds between the wall and the hand lay an added kan in the row"
        }
    }

    /** 這個配置下桌上一張牌的尺寸。 */
    val tileSize: MahjongTileSize = MahjongTileSize.BASE.scaled(tileScale)

    /** 標準配置。 */
    companion object {
        /** 所有欄位都是標準擺法的配置。沒有登記配置的規則使用它。 */
        val STANDARD: TableTileLayoutProfile = TableTileLayoutProfile()

        /** 牌牆斜擺角度的刻度：實體朝向同步給客戶端時一圈分成 256 格。 */
        const val WALL_YAW_STEP: Double = 360.0 / 256.0

        /** 牌最小的縮放倍率。再小的話，筒子、條子的數目坐著已經難以分辨，手牌也不好點。 */
        const val MIN_TILE_SCALE: Double = 0.6

        /** 牌牆斜擺的最大角度。 */
        const val MAX_WALL_YAW: Double = 45.0

        /** 判斷角度是否在刻度上的誤差，以格數表示。 */
        private const val WALL_YAW_STEP_TOLERANCE = 1e-9
    }
}
