package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import kotlin.math.hypot
import kotlin.uuid.Uuid

/**
 * 比較前後兩份整桌擺放，決定每張牌在這一步怎麼移動，以及這一步要多久。
 *
 * - 區域改變的牌依來源與目的區域選擇動作。
 * - 牌在不同玩家面前的走道之間移動時交給對方（[TileMotionKind.PASS]）。在自己的手牌與走道之間移動時從牌牆上方飛過去
 *   （[TileMotionKind.INTO_LANE]、[TileMotionKind.OUT_OF_LANE]）。
 * - 一步的時長依動作決定：交給其他玩家的牌依路線長度，其他動作依種類固定。
 * - 同一排內換位置的牌，能維持原本前後順序的最多一組牌平移，其餘越過其他牌的牌以弧線從上方越過。
 *   有好幾張一起越過時分層錯開高度與起飛時間，見 [crossingLayers]。
 * - 同一步的動作分成三段依序播放（[TileMotionPhase]）：先離開，再讓位，最後從牌牆摸進來或從走道放回手牌的牌落下。
 * - 移入副露或移出區的牌抬起後，其他牌就開始讓位，位置讓開時才落地，不會壓到還沒讓開的手牌。見 [PlannedTileMotion.roomReadyTick]。
 * - 同一段內的動作同時開始。
 */
object TableStepMotionPlanner {
    /** 接在手牌旁邊的區域。牌移進來時手牌可能要讓位。 */
    private val CLAIM_REGIONS = setOf(TileRegion.MELD, TileRegion.SET_ASIDE)

    /** 牌牆與保留區。兩者之間的移動屬於牌牆重排。 */
    private val WALL_REGIONS = setOf(TileRegion.WALL, TileRegion.RESERVED)

    /**
     * 規劃這一步每張牌的動作。
     *
     * @param previous 這一步開始時的擺放。呈現端還沒有任何擺放時為 null，所有牌視為首次出現。
     * @param next 這一步結束時的擺放。
     * @param excludedTileIds 由其他方式呈現的牌，例如依規則分階段重排的牌牆。不規劃動作。
     * @param dropsOnArrival 沒有先前位置的牌是否從目的地上方落下。只有桌上還沒有這張牌時才應落下，已在桌上的牌直接擺到新位置。
     * @return 位置或姿態有改變的牌的動作。
     */
    fun plan(
        previous: Map<Uuid, ArrangedTile>?,
        next: Map<Uuid, ArrangedTile>,
        excludedTileIds: Set<Uuid> = emptySet(),
        dropsOnArrival: (Uuid) -> Boolean = { false },
    ): List<PlannedTileMotion> {
        val sliding = previous?.let { slidingTileIds(it, next) }.orEmpty()
        val motions = next.values.mapNotNull { after ->
            if (after.tileId in excludedTileIds) return@mapNotNull null
            val before = previous?.get(after.tileId)
                ?: return@mapNotNull PlannedTileMotion(
                    tileId = after.tileId,
                    kind = if (dropsOnArrival(after.tileId)) TileMotionKind.DROP else TileMotionKind.PLACE,
                    fromRow = null,
                    toRow = after.row,
                    from = null,
                    to = after.placement,
                    fromPose = null,
                    toPose = after.pose,
                )
            val kind = kindOf(before, after, after.tileId in sliding) ?: return@mapNotNull null
            PlannedTileMotion(
                tileId = after.tileId,
                kind = kind,
                fromRow = before.row,
                toRow = after.row,
                from = before.placement,
                to = after.placement,
                fromPose = before.pose,
                toPose = after.pose,
                passingLane = if (kind == TileMotionKind.PASS) after.passingLane else null,
            )
        }
        val layers = motions.filter { it.kind == TileMotionKind.ARC }.groupBy { it.toRow }.values.flatMap { crossing ->
            crossingLayers(
                distances = crossing.associate { motion ->
                    val from = checkNotNull(motion.from)
                    motion.tileId to hypot(motion.to.x - from.x, motion.to.z - from.z)
                },
            ).entries
        }.associate { it.key to it.value }
        val topLayers = motions.filter { it.tileId in layers }.groupBy { it.toRow }.mapValues { (_, crossing) -> crossing.maxOf { layers.getValue(it.tileId) } }
        val layered = motions.map { motion ->
            val topLayer = topLayers[motion.toRow]?.takeIf { motion.kind == TileMotionKind.ARC || motion.kind == TileMotionKind.SLIDE } ?: 0
            motion.copy(crossingLayer = layers[motion.tileId] ?: 0, rowTopCrossingLayer = topLayer)
        }
        return landingWhenRoomIsReady(layered)
    }

    /**
     * 讓移入副露或移出區的牌等讓位的牌都讓開才落地。這一步沒有牌要讓位時不變。
     *
     * @param motions 同一步的動作。
     * @return 補上落地時間的動作。
     */
    private fun landingWhenRoomIsReady(motions: List<PlannedTileMotion>): List<PlannedTileMotion> {
        val makeRoom = motions.filter { phaseOf(it.kind) == TileMotionPhase.MAKE_ROOM }.maxOfOrNull { durationTicks(it) } ?: return motions
        val otherDepartures = motions.filter { phaseOf(it.kind) == TileMotionPhase.DEPART && !isClaim(it) }.maxOfOrNull { durationTicks(it) } ?: 0
        val roomReadyTick = maxOf(MahjongTileMotionTimings.CLAIM_LIFT_TICKS, otherDepartures) + makeRoom
        return motions.map { motion -> if (isClaim(motion)) motion.copy(roomReadyTick = roomReadyTick) else motion }
    }

    /**
     * 是否為移入副露或移出區的飛行。
     *
     * @param motion 規劃好的動作。
     * @return 是的話為 true。
     */
    private fun isClaim(motion: PlannedTileMotion): Boolean = motion.kind == TileMotionKind.FLIGHT && motion.toRow.region in CLAIM_REGIONS

    /**
     * 同一排一起越過其他牌的牌各自的層數。移動距離短的在下層，先起飛；距離長的在上層，飛得較高、較晚起飛。
     * 移動距離相同時依牌的識別碼排序，結果不受輸入順序影響。
     *
     * - 第幾層決定提起高度與起飛的時間，見 [MahjongTileMotionTimings.rowArcHeight] 與 [MahjongTileMotionTimings.ROW_ARC_STAGGER_TICKS]。
     * - 只有一張時在第 0 層，與沒有分層相同。
     *
     * @param distances 每張越過其他牌的牌的移動距離。單位只要彼此一致即可，例如格數或方塊距離。
     * @return 每張牌的層數，從 0 開始。
     */
    fun crossingLayers(distances: Map<Uuid, Double>): Map<Uuid, Int> = distances.entries
        .sortedWith(compareBy<Map.Entry<Uuid, Double>> { it.value }.thenBy { it.key.toString() })
        .withIndex()
        .associate { (layer, entry) -> entry.key to layer }

    /**
     * 一個動作播完需要的時間。交給其他玩家的牌依路線長度決定，移入副露或移出區的牌依讓位完成的時間決定，其他動作依種類固定。
     *
     * @param motion 規劃好的動作。
     * @return 動作時長（tick）。
     */
    fun durationTicks(motion: PlannedTileMotion): Int = when (motion.kind) {
        TileMotionKind.PLACE -> 0
        TileMotionKind.DROP -> MahjongTileMotionTimings.DRAW_DROP_DURATION_TICKS
        TileMotionKind.INTO_LANE, TileMotionKind.OUT_OF_LANE -> MahjongTileMotionTimings.LANE_FLIGHT_DURATION_TICKS
        TileMotionKind.DRAW ->
            MahjongTileMotionTimings.DRAW_LIFT_DURATION_TICKS + MahjongTileMotionTimings.DRAW_SNAP_GAP_TICKS +
                MahjongTileMotionTimings.DRAW_DROP_DURATION_TICKS
        TileMotionKind.FLIGHT -> if (motion.roomReadyTick > 0) motion.roomReadyTick else MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS
        TileMotionKind.SLIDE -> if (motion.rowTopCrossingLayer > 0) {
            MahjongTileMotionTimings.rowCrossingLowerStartTick(motion.rowTopCrossingLayer)
        } else {
            TileMotionAnimationSpec.DEFAULT_DURATION_TICKS
        }
        TileMotionKind.ARC -> if (motion.rowTopCrossingLayer > 0) {
            MahjongTileMotionTimings.rowCrossingEndTick(motion.rowTopCrossingLayer)
        } else {
            MahjongTileMotionTimings.ROW_ARC_DURATION_TICKS
        }
        TileMotionKind.TURN -> MahjongTileMotionTimings.WIN_LAYDOWN_DURATION_TICKS
        TileMotionKind.PASS -> PassingLanePath.segment(checkNotNull(motion.from), motion.to, checkNotNull(motion.passingLane)).durationTicks
    }

    /**
     * 動作屬於一步中的哪一段。
     *
     * @param kind 動作種類。
     * @return 播放的段落。
     */
    fun phaseOf(kind: TileMotionKind): TileMotionPhase = when (kind) {
        TileMotionKind.PLACE, TileMotionKind.FLIGHT, TileMotionKind.INTO_LANE, TileMotionKind.PASS -> TileMotionPhase.DEPART
        TileMotionKind.SLIDE, TileMotionKind.ARC, TileMotionKind.TURN -> TileMotionPhase.MAKE_ROOM
        TileMotionKind.DRAW, TileMotionKind.DROP, TileMotionKind.OUT_OF_LANE -> TileMotionPhase.ARRIVE
    }

    /**
     * 每一段相對這一步開始的時間：每一段在前一段最長的動作完成後開始。沒有動作的段落不佔時間。
     * 有牌要等讓位才落地時，讓位在它飛行途中開始，與落地同時完成。
     *
     * @param motions 同一步的動作。
     * @return 各段的開始時間（tick）。
     */
    fun phaseStartTicks(motions: List<PlannedTileMotion>): Map<TileMotionPhase, Int> {
        val longestByPhase = motions.groupBy { phaseOf(it.kind) }.mapValues { (_, inPhase) -> inPhase.maxOf { durationTicks(it) } }
        val departure = longestByPhase[TileMotionPhase.DEPART] ?: 0
        val makeRoom = longestByPhase[TileMotionPhase.MAKE_ROOM] ?: 0
        val roomReadyTick = motions.maxOfOrNull { it.roomReadyTick } ?: 0
        val makeRoomStart = if (roomReadyTick > 0) roomReadyTick - makeRoom else departure
        return mapOf(
            TileMotionPhase.DEPART to 0,
            TileMotionPhase.MAKE_ROOM to makeRoomStart,
            TileMotionPhase.ARRIVE to maxOf(departure, makeRoomStart + makeRoom),
        )
    }

    /**
     * 一份動作清單播完需要的時間：最後一段的開始時間加上其中最長的動作，見 [phaseStartTicks]。
     *
     * @param motions 同一步的動作。
     * @return 這一步的時長（tick）。沒有動作時為 0。
     */
    fun stepDurationTicks(motions: List<PlannedTileMotion>): Int = phaseStartTicks(motions).getValue(TileMotionPhase.ARRIVE) +
        (motions.filter { phaseOf(it.kind) == TileMotionPhase.ARRIVE }.maxOfOrNull { durationTicks(it) } ?: 0)

    /**
     * 決定一張已在桌上的牌的動作。
     *
     * @param before 這一步開始時的擺放。
     * @param after 這一步結束時的擺放。
     * @param slides 留在同一排時是否屬於維持前後順序的那一組。
     * @return 動作種類。位置與姿態都沒變時為 null。
     */
    private fun kindOf(before: ArrangedTile, after: ArrangedTile, slides: Boolean): TileMotionKind? {
        val from = before.row
        val to = after.row
        return when {
            from == to && before.placement == after.placement -> if (before.pose != after.pose) TileMotionKind.TURN else null
            from == to -> if (from.region in WALL_REGIONS || slides) TileMotionKind.SLIDE else TileMotionKind.ARC
            from.region in WALL_REGIONS && to.region in WALL_REGIONS -> TileMotionKind.SLIDE
            from.region in WALL_REGIONS -> TileMotionKind.DRAW
            before.passingLane != null && after.passingLane != null && from.ownerId != to.ownerId -> TileMotionKind.PASS
            before.passingLane == null && after.passingLane != null && from.ownerId == to.ownerId -> TileMotionKind.INTO_LANE
            before.passingLane != null && after.passingLane == null && from.ownerId == to.ownerId -> TileMotionKind.OUT_OF_LANE
            from.ownerId == to.ownerId && setOf(from.region, to.region) == setOf(TileRegion.HAND, TileRegion.DRAWN) -> TileMotionKind.ARC
            else -> TileMotionKind.FLIGHT
        }
    }

    /**
     * 每一排中能維持原本前後順序、一起平移的最多一組牌。
     *
     * @param previous 這一步開始時的擺放。
     * @param next 這一步結束時的擺放。
     * @return 平移的牌。
     */
    private fun slidingTileIds(previous: Map<Uuid, ArrangedTile>, next: Map<Uuid, ArrangedTile>): Set<Uuid> = next.values
        .filter { after -> previous[after.tileId]?.row == after.row }
        .groupBy { it.row }
        .values
        .flatMap { stayed ->
            val ordered = stayed.sortedBy { previous.getValue(it.tileId).orderInRow }
            longestIncreasingSubsequence(ordered.map { it.orderInRow }).map { ordered[it].tileId }
        }
        .toSet()

    /**
     * 最長的嚴格遞增子序列。
     *
     * @param values 依原本順序排列的新順序。
     * @return 子序列中各元素在 [values] 的位置。
     */
    internal fun longestIncreasingSubsequence(values: List<Int>): List<Int> {
        if (values.isEmpty()) return emptyList()
        val tails = mutableListOf<Int>()
        val previousIndex = IntArray(values.size) { -1 }
        values.forEachIndexed { index, value ->
            var low = 0
            var high = tails.size
            while (low < high) {
                val middle = (low + high) / 2
                if (values[tails[middle]] < value) low = middle + 1 else high = middle
            }
            if (low > 0) previousIndex[index] = tails[low - 1]
            if (low == tails.size) tails += index else tails[low] = index
        }
        val result = ArrayDeque<Int>()
        var cursor = tails.last()
        while (cursor >= 0) {
            result.addFirst(cursor)
            cursor = previousIndex[cursor]
        }
        return result.toList()
    }
}
