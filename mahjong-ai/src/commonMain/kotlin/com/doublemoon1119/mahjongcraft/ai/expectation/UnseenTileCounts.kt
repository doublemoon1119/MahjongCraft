package com.doublemoon1119.mahjongcraft.ai.expectation

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayerSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.logic.table.heldTiles
import com.doublemoon1119.mahjongcraft.logic.table.internal.visibleTilesOutsideDrawPool
import kotlin.uuid.Uuid

/**
 * 評估者眼中每種牌還沒看到的張數。
 *
 * 牌面一律以規則的 [MahjongRuleModule.createTileInterpretationPolicy] 正規化。日麻的赤五基本牌面就是普通五，算同一種。
 * 同一種牌若有價值不同的牌值（例如日麻的赤五與普通五），另外記錄每一種牌值的未見張數，
 * 讓和牌價值可以依實際摸到或打出的牌面分別計算。
 *
 * @property kinds 規則牌山中存在的每種正規化牌面，依規則牌序排列。
 * @property facesByKind 每種正規化牌面在牌山中出現的完整牌值。
 * @property faceCounts 每一種完整牌值的未見張數。
 */
internal class UnseenTileCounts private constructor(
    val kinds: List<Tile>,
    private val facesByKind: Map<Tile, List<TileValue>>,
    private val faceCounts: Map<TileValue, Int>,
) {
    /** 所有未見牌的總張數。 */
    val total: Int = faceCounts.values.sum()

    /**
     * 正規化牌面 [kind] 的未見張數。
     *
     * @param kind 規則正規化後的牌面。
     * @return 該種牌所有實際牌面的未見張數總和。
     */
    operator fun get(kind: Tile): Int = facesByKind[kind].orEmpty().sumOf { faceCounts[it] ?: 0 }

    /**
     * 正規化牌面 [kind] 的每一種完整牌值，以及各自的未見張數。未見張數為 0 的牌面不列出。
     *
     * @param kind 規則正規化後的牌面。
     * @return 實際牌面與其未見張數的配對清單。
     */
    fun faces(kind: Tile): List<Pair<TileValue, Int>> = facesByKind[kind].orEmpty()
        .map { face -> face to (faceCounts[face] ?: 0) }
        .filter { (_, count) -> count > 0 }

    /**
     * 假設摸進一張實際牌面為 [face] 的牌之後的未見張數。該牌面張數最低為 0。
     *
     * @param face 假設摸進的實際牌面。
     * @return 其餘未見牌的張數快照。
     */
    fun without(face: TileValue): UnseenTileCounts = UnseenTileCounts(
        kinds = kinds,
        facesByKind = facesByKind,
        faceCounts = faceCounts + (face to ((faceCounts[face] ?: 0) - 1).coerceAtLeast(0)),
    )

    /** [UnseenTileCounts] 的建立方式。 */
    companion object {
        /**
         * 由 [selfId] 的視角計算未見張數。
         *
         * [countsVisibleTiles] 為 `true` 時扣除快照中看得到的每一張牌（見 [TableStateSnapshot.visibleTilesOutsideDrawPool]）。為 `false`
         * 時只扣除自己手上的牌（見 [MahjongPlayerSnapshot.heldTiles]）。看到的牌面不在規則的牌山組成中時，改從它的
         * 正規化牌面扣除。
         *
         * @param snapshot 供統計可見牌的桌況快照。
         * @param selfId 評估者的玩家識別碼。
         * @param module 本局使用的規則模組，用於取得牌山組成與牌面正規化方式。
         * @param countsVisibleTiles 是否扣除快照中所有可見牌。否則只扣除評估者手牌。
         * @return 依上述視角計算的未見牌分布。
         */
        fun from(
            snapshot: TableStateSnapshot,
            selfId: Uuid,
            module: MahjongRuleModule<*>,
            countsVisibleTiles: Boolean,
        ): UnseenTileCounts {
            val interpretation = module.createTileInterpretationPolicy()
            val composition = module.createWallFactory(snapshot.players.size).composition().entries()
                .groupBy { interpretation.valueOf(it.value) }
                .mapValues { (_, entries) -> entries.sumOf { it.count } }
            val seenTiles = if (countsVisibleTiles) snapshot.visibleTilesOutsideDrawPool(interpretation) else snapshot.players.first { it.id == selfId }.heldTiles(interpretation)
            val seen = seenTiles.map { it.toValue() }
                .groupingBy { face -> if (face in composition) face else face.copy(tile = interpretation.canonicalize(face.tile)) }
                .eachCount()

            val facesByKind = composition.keys.groupBy { interpretation.canonicalize(it.tile) }
            return UnseenTileCounts(
                kinds = facesByKind.keys.sortedWith(module.tileOrder),
                facesByKind = facesByKind,
                faceCounts = facesByKind.values.fold(emptyMap()) { counts, faces -> counts + unseenFaces(faces, composition, seen) },
            )
        }

        /**
         * 同一種牌 [faces] 各自的未見張數。
         *
         * 某個牌面看到的張數超過它在牌山中的張數時，超出的部分改從同一種牌的其他牌面扣除，使這種牌的未見總數
         * 等於牌山張數減去看到的張數。
         *
         * @param faces 同一種正規化牌的實際牌面。
         * @param composition 各實際牌面在牌山中的總張數。
         * @param seen 各實際牌面已被看見的張數。
         * @return 各實際牌面的非負未見張數。
         */
        private fun unseenFaces(
            faces: List<TileValue>,
            composition: Map<TileValue, Int>,
            seen: Map<TileValue, Int>,
        ): Map<TileValue, Int> {
            val remaining = faces.associateWith { face -> composition.getValue(face) - (seen[face] ?: 0) }
            var overflow = remaining.values.sumOf { (-it).coerceAtLeast(0) }
            return remaining.mapValues { (_, count) ->
                val available = count.coerceAtLeast(0)
                val deducted = minOf(available, overflow)
                overflow -= deducted
                available - deducted
            }
        }
    }
}
