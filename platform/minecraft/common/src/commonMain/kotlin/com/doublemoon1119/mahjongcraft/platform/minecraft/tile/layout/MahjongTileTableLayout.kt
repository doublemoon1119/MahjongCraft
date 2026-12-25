package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacementOrientation
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableLayoutConstants
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatAnchor
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TableSeatOffset
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableMeldArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableWallStagger
import com.doublemoon1119.mahjongcraft.platform.minecraft.compatibility.RemoveIn
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.MahjongDiceTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingTableLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout.localDiscardVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout.localHandVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout.localWallVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout.rotateForFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileTableLayout.rotateForSide
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.PassingLane
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.shortestYawDeltaDegrees
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.uuid.Uuid

/** 局部水平向量。沿用 [MahjongTableSide]／[MahjongTableFacing] 兩段式旋轉合成，Y 軸不受水平旋轉影響。 */
private data class TileTableVector(val x: Double, val y: Double, val z: Double)

/**
 * 把 [TileWallPosition] 這種與 Minecraft 座標無關的抽象牌牆結構位置，轉換成真實世界座標。
 *
 * 兩段式旋轉合成與 [MahjongDiceTableLayout] 完全同一套慣例：先算出「以局部南側為基準」的向量，再依序旋轉到目標側面、旋轉到桌子世界朝向。
 * 牌牆的邏輯面由規則指定對應的桌邊，不依玩家人數或座位索引推算。
 */
object MahjongTileTableLayout {
    /**
     * 依 controller 座標、桌子世界朝向、莊家座位與牌牆總墩數，算出單一 [TileWallPosition] 的世界座標。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param sideLayout 規則指定並已解析的牌牆面與桌邊對應。
     * @param tileLayout 該規則的桌面牌位配置，決定牌牆往桌心的移動與風車形錯開。
     * @param sideStacks 這副牌牆每面的墩數（例如四人日麻每面 17 墩），用來將牌墩對稱置中於側面。
     * @param placement 牌牆格位、位移與牌張方向。
     * @return 對應格位的世界座標與 yaw。
     * [TileWallPlacement.offset] 使用牌張尺寸正規化的三軸位移。沿牌牆的小數位移會在相鄰兩個基本墩位
     * 間內插，跨過牆角時也沿環狀拓樸連續推進。這裡只投影最終端點，動畫行進路徑由呈現層另行處理。
     */
    fun wallPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        sideLayout: MahjongTileWallSideLayout,
        tileLayout: TableTileLayoutProfile,
        sideStacks: TileWallSideStacks,
        placement: TileWallPlacement,
    ): MahjongTileWallPlacement {
        require(sideStacks.sideCount == sideLayout.sideCount) {
            "The wall has ${sideStacks.sideCount} sides but the side layout places ${sideLayout.sideCount}"
        }
        val position = placement.position
        require(position.layer in 0..1) { "Layer ${position.layer} must be 0 or 1" }

        val baseCoordinate = sideStacks.circularIndex(position.side, position.stack)
        val targetCoordinate = baseCoordinate + placement.offset.alongWallStacks
        val lowerCoordinate = floor(targetCoordinate).toInt()
        val interpolation = targetCoordinate - lowerCoordinate
        val lower = baseWallPlacement(
            controllerX = controllerX,
            controllerY = controllerY,
            controllerZ = controllerZ,
            tableFacing = tableFacing,
            sideLayout = sideLayout,
            tileLayout = tileLayout,
            sideStacks = sideStacks,
            circularStack = lowerCoordinate,
            layer = position.layer,
        )
        val upper = baseWallPlacement(
            controllerX = controllerX,
            controllerY = controllerY,
            controllerZ = controllerZ,
            tableFacing = tableFacing,
            sideLayout = sideLayout,
            tileLayout = tileLayout,
            sideStacks = sideStacks,
            circularStack = lowerCoordinate + 1,
            layer = position.layer,
        )
        val centerX = controllerX + BLOCK_CENTER
        val centerZ = controllerZ + BLOCK_CENTER
        val interpolated = interpolateWallBoundary(lower, upper, interpolation, centerX, centerZ)
        val interpolatedX = interpolated.x
        val interpolatedY = interpolated.y
        val interpolatedZ = interpolated.z
        val towardCenterX = centerX - interpolatedX
        val towardCenterZ = centerZ - interpolatedZ
        val centerDistance = sqrt(towardCenterX * towardCenterX + towardCenterZ * towardCenterZ)
        require(centerDistance > 0.0 && centerDistance.isFinite()) { "Wall placement must have a finite direction toward the table center" }
        val size = tileLayout.tileSize
        val centerOffset = placement.offset.towardTableCenterTiles * size.height
        val layerOffset = placement.offset.upwardLayers * (size.depth + size.padding)
        return MahjongTileWallPlacement(
            x = interpolatedX + towardCenterX / centerDistance * centerOffset,
            y = interpolatedY + layerOffset,
            z = interpolatedZ + towardCenterZ / centerDistance * centerOffset,
            yaw = (interpolated.yaw + orientationYaw(placement.orientation))
                .mod(FULL_YAW_DEGREES),
        )
    }

    /**
     * 計算兩個基本墩位之間的位置。相對牆面沿外緣繞行，不穿過桌心。
     *
     * @param lower 起始墩位。
     * @param upper 下一個邏輯墩位。
     * @param progress 從起點至終點的距離比例。
     * @param centerX 桌心世界 X 座標。
     * @param centerZ 桌心世界 Z 座標。
     * @return 依實際距離內插的位置與朝向。
     */
    private fun interpolateWallBoundary(
        lower: MahjongTileWallPlacement,
        upper: MahjongTileWallPlacement,
        progress: Double,
        centerX: Double,
        centerZ: Double,
    ): MahjongTileWallPlacement {
        if (progress == 0.0) return lower
        val turn = shortestYawDeltaDegrees(lower.yaw, upper.yaw)
        if (abs(turn) != 180f && turn != -90f) {
            return MahjongTileWallPlacement(
                x = lower.x + (upper.x - lower.x) * progress,
                y = lower.y + (upper.y - lower.y) * progress,
                z = lower.z + (upper.z - lower.z) * progress,
                yaw = interpolateYaw(lower.yaw, upper.yaw, progress),
            )
        }
        val points = if (abs(turn) == 180f) {
            TileWallPerimeterPath.oppositeSidePath(lower, upper, centerX, centerZ)
        } else {
            val (cornerX, cornerZ) = TileWallPerimeterPath.adjacentSideCorner(lower, upper, centerX, centerZ)
            listOf(lower, lower.copy(x = cornerX, z = cornerZ, yaw = interpolateYaw(lower.yaw, upper.yaw, 0.5)), upper)
        }
        val lengths = points.zipWithNext { from, to -> hypot(to.x - from.x, to.z - from.z) }
        var remaining = lengths.sum() * progress
        points.zipWithNext().forEachIndexed { index, (from, to) ->
            val length = lengths[index]
            if (remaining <= length || index == lengths.lastIndex) {
                val fraction = if (length == 0.0) 0.0 else remaining / length
                return MahjongTileWallPlacement(
                    x = from.x + (to.x - from.x) * fraction,
                    y = from.y + (to.y - from.y) * fraction,
                    z = from.z + (to.z - from.z) * fraction,
                    yaw = interpolateYaw(from.yaw, to.yaw, fraction),
                )
            }
            remaining -= length
        }
        return upper
    }

    /**
     * 將沒有額外位移與旋轉的基本牌牆格位投影為世界座標。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param sideLayout 規則指定並已解析的牌牆面與桌邊對應。
     * @param tileLayout 該規則的桌面牌位配置。
     * @param sideStacks 牌牆每面的墩數。
     * @param position 牌牆基本格位。
     * @return 對應格位的世界座標與 yaw。
     */
    fun wallPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        sideLayout: MahjongTileWallSideLayout,
        tileLayout: TableTileLayoutProfile,
        sideStacks: TileWallSideStacks,
        position: TileWallPosition,
    ): MahjongTileWallPlacement = wallPlacement(
        controllerX = controllerX,
        controllerY = controllerY,
        controllerZ = controllerZ,
        tableFacing = tableFacing,
        sideLayout = sideLayout,
        tileLayout = tileLayout,
        sideStacks = sideStacks,
        placement = TileWallPlacement(position),
    )

    /**
     * 取得牌牆結構涵蓋的面數（最大面 index 加一）。沒有任何格位時為 `0`。
     *
     * @param positions 牌牆結構中的格位。
     * @return 牌牆面數。
     */
    fun wallSideCount(positions: Collection<TileWallPosition>): Int = positions.maxOfOrNull { it.side + 1 } ?: 0

    /**
     * 向規則查詢本局每面牌牆的墩數。規則提供的大小只由規則配置與人數決定，不需要開局時排出的牌牆結構，
     * 重新開啟世界後也能取得。
     *
     * @param module 本局的規則模組。
     * @param playerCount 本局玩家人數。
     * @return 每面牌牆的墩數。規則沒有牌牆布局時為 null。
     */
    fun wallSideStacks(module: MahjongRuleModule<*>, playerCount: Int): TileWallSideStacks? = module.createWallLayout(playerCount)?.sideStackCounts()?.let(::TileWallSideStacks)

    /**
     * 將環狀牌牆上的整數墩位投影為基本世界座標，超出單面範圍時會依 [sideLayout] 的面數循環。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param sideLayout 規則指定並已解析的牌牆面與桌邊對應。
     * @param tileLayout 該規則的桌面牌位配置。
     * @param sideStacks 牌牆每面的墩數。
     * @param circularStack 環狀排列中的整數墩位。
     * @param layer 墩內牌張層數（`0` 或 `1`）。
     * @return 基本格位的世界座標與 yaw。
     */
    private fun baseWallPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        sideLayout: MahjongTileWallSideLayout,
        tileLayout: TableTileLayoutProfile,
        sideStacks: TileWallSideStacks,
        circularStack: Int,
        layer: Int,
    ): MahjongTileWallPlacement {
        val position = sideStacks.positionAt(circularStack)
        val physicalSide = sideLayout.sideOf(position.side)
        val local = localWallVector(
            spanStacks = sideStacks.longest,
            sideStacks = sideStacks.counts[position.side],
            stack = position.stack,
            layer = layer,
            tileLayout = tileLayout,
        )
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = (physicalSide.yaw + wallYawOffset(tileLayout).toFloat() + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES),
        )
    }

    /**
     * 以最短旋轉方向在兩個世界 yaw 之間內插。
     *
     * @param start 起始 yaw。
     * @param end 結束 yaw。
     * @param progress 內插進度。
     * @return 內插後的 yaw。
     */
    private fun interpolateYaw(start: Float, end: Float, progress: Double): Float {
        val delta = shortestYawDeltaDegrees(start, end)
        return start + delta * progress.toFloat()
    }

    /**
     * 將規則定義的離散牌張方向轉換為額外世界 yaw。
     *
     * @param orientation 牌張方向。
     * @return 相對預設方向的 yaw 偏移。
     */
    private fun orientationYaw(orientation: TileWallPlacementOrientation): Float = when (orientation) {
        TileWallPlacementOrientation.DEFAULT -> 0.0f
        TileWallPlacementOrientation.CLOCKWISE_90 -> 90.0f
        TileWallPlacementOrientation.HALF_TURN -> 180.0f
        TileWallPlacementOrientation.COUNTERCLOCKWISE_90 -> -90.0f
    }

    /**
     * 以局部南側玩家為基準的單張牌牆用牌位置。
     *
     * - [TileWallPosition.layer] 沿 Y 軸以牌深堆疊，牌面朝下平放。
     * - 躺平後，沿墩排列方向（局部 X 軸）的外觀寬度是 [MahjongTileSize.width]。
     *   垂直於側面方向（局部 Z 軸）的外觀寬度是 [MahjongTileSize.height]，也就是直立時的高度。
     * - 垂直於側面的偏移（`halfSpan`）至少是同樣大小的牌排成標準 17 墩牌牆的邊界，較長的牌牆依最長一面的長度向外延伸，
     *   四面牌牆離桌心一樣遠。每面牌牆依自己的墩數置中。
     *   短牌牆因此仍避開牌河與桌心的中央區域，標準四面牌牆的直線也在桌角相接；牌縮小時這個邊界一起縮小。
     * - 角落端點往 [TableTileLayoutProfile.wallStagger] 那一端移動半個 [MahjongTileSize.height]，
     *   形成端邊與側邊相接的布局。再加上 [MahjongTileSize.width] 的 [CORNER_GAP_RATIO] 倍，保留角落間距。
     *   墩數比排到桌角所需的墩數少的一面碰不到桌角，不錯開也不套用 [TableTileLayoutProfile.wallCornerOverhang]，在桌邊左右置中。
     * - [TableTileLayoutProfile.wallInset] 讓整面牌牆再往桌心移動，距離跟著牌縮放。
     * - [TableTileLayoutProfile.wallCornerOverhang] 讓整面牌牆再往同一端移動（距離跟著牌縮放），四面同向移動形成風車形。
     * - [TableTileLayoutProfile.wallYaw] 讓整面牌牆繞自己的中心斜擺，錯開的那一端轉向玩家，見 [wallYawOffset]。
     * - `stack = 0` 位於從桌外面向該面牌牆時的右端，索引遞增時往左端移動。
     * - 哪一面牆放在哪個桌邊由 [MahjongTileWallSideLayout] 決定，該側不一定有玩家。
     *
     * @param spanStacks 決定牌牆離桌心距離的墩數，也就是最長一面的墩數。
     * @param sideStacks 這一面牌牆的墩數。
     * @param stack 面內墩位 index。
     * @param layer 墩內牌張層數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 局部座標向量。
     */
    private fun localWallVector(
        spanStacks: Int,
        sideStacks: Int,
        stack: Int,
        layer: Int,
        tileLayout: TableTileLayoutProfile,
    ): TileTableVector {
        val size = tileLayout.tileSize
        val stackStep = stackStep(size)
        val halfSpan = wallHalfSpan(spanStacks, tileLayout)
        val reachesCorner = sideStacks >= maxOf(spanStacks, STANDARD_WALL_STACKS_PER_SIDE)
        val cornerInterlockShift = if (reachesCorner) staggerShift(tileLayout) else 0.0
        // 以牌牆中心為原點，沿牌牆方向的距離；斜擺時整面牌牆繞這個中心轉。
        val fromCenter = ((sideStacks - 1) / 2.0 - stack) * stackStep
        val radians = wallYawOffset(tileLayout) * PI / HALF_TURN_DEGREES
        val layerHeight = layer * size.depth + if (layer > 0) size.padding else 0.0
        return TileTableVector(x = cornerInterlockShift + fromCenter * cos(radians), y = layerHeight, z = halfSpan + fromCenter * sin(radians))
    }

    /**
     * 牌牆中心離桌心的距離（局部 Z）。
     *
     * @param stacksPerSide 牌牆最長一面的墩數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 牌牆中心的局部 Z。
     */
    private fun wallHalfSpan(stacksPerSide: Int, tileLayout: TableTileLayoutProfile): Double = maxOf(stacksPerSide, STANDARD_WALL_STACKS_PER_SIDE) / 2.0 * stackStep(tileLayout.tileSize) - tileLayout.wallInset * tileLayout.tileScale

    /**
     * 牌牆中心沿牌牆方向偏離桌邊中點的距離：錯開半張牌深與轉角間距，再加上 [TableTileLayoutProfile.wallCornerOverhang]。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 往玩家右手邊為正的偏移。
     */
    private fun staggerShift(tileLayout: TableTileLayoutProfile): Double = staggerSign(tileLayout) * (
        tileLayout.tileSize.height / 2.0 + tileLayout.tileSize.width * CORNER_GAP_RATIO + tileLayout.wallCornerOverhang * tileLayout.tileScale
        )

    /**
     * 錯開的方向：往玩家右手邊為 1，左手邊為 -1。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 方向的正負號。
     */
    private fun staggerSign(tileLayout: TableTileLayoutProfile): Double = when (tileLayout.wallStagger) {
        TableWallStagger.RIGHT -> 1.0
        TableWallStagger.LEFT -> -1.0
    }

    /**
     * 牌牆斜擺時相對座位方向多轉的 yaw（度）。正值讓玩家右手邊那一端轉向玩家，所以往左錯開的牌牆取負值，讓左手邊那一端轉向玩家。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 多轉的 yaw。
     */
    internal fun wallYawOffset(tileLayout: TableTileLayoutProfile): Double = staggerSign(tileLayout) * tileLayout.wallYaw

    /**
     * 依 controller 座標、桌子世界朝向與座位 index，算出該玩家手牌中第 [tileIndex] 張牌的世界座標。
     *
     * - 手牌使用 [seatLayout] 將完整玩家名單中的固定座位索引換成桌邊，與 [MahjongSeatingTableLayout] 使用相同對應。
     * - 換莊不移動玩家或手牌。
     * - 牌牆是否隨莊家旋轉由規則的牌牆配置決定。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌的大小。
     * @param seatIndex 玩家在固定座位順序中的 index。
     * @param handSize 這位玩家目前的手牌張數，用來把整排手牌對稱置中於局部側面。
     * @param tileIndex 這張牌在手牌裡的零基底索引（`0` 在最大 X、遞增時往負向移動，跟牌牆 `stack` 的
     * 排列方向一致）。
     * @param handShift 整排手牌（含摸牌位，見 [drawnTilePlacement]）沿排列方向往玩家左手邊（局部 X 軸負向）平移的距離。
     *   - 負值往右手邊平移，`0.0`（預設值）代表置中。
     *   - 由呼叫端依 [MahjongPlayerAreaLayout] 算好傳入，這裡只負責套用。
     *   - 整排牌一起平移，牌與牌之間的間距（`stackStep`）不變。
     *
     * @return 指定手牌格位的世界座標與 yaw。
     */
    fun handPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        handSize: Int,
        tileIndex: Int,
        handShift: Double = 0.0,
    ): MahjongTileWallPlacement {
        require(handSize > 0) { "Hand size must be positive" }
        require(tileIndex in 0 until handSize) { "Tile index $tileIndex out of range for hand size $handSize" }
        require(handShift.isFinite()) { "Hand shift must be finite" }

        val physicalSide = seatLayout.sideOf(seatIndex)
        val local = localHandVector(tileLayout.tileSize, handSize, tileIndex, handShift)
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = (physicalSide.yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES),
        )
    }

    /**
     * 以局部南側玩家為基準的單張手牌位置：牌直立擺放，沿排列方向（局部 X 軸）的外觀寬度是
     * [MahjongTileSize.width]，跟牌牆同一套墩間距常數對稱置中，再扣掉 [handShift]
     * 整排一起往負向平移。垂直於側面的距離（[handEdgeOffset]）是初始估算值，只要求比牌牆的
     * `halfSpan` 更靠近桌緣，使手牌位於牌牆與桌緣之間、靠近玩家一側。
     *
     * @param size 牌的尺寸。
     * @param handSize 手牌張數。
     * @param tileIndex 手牌中的零基底索引。
     * @param handShift 整排手牌往玩家左手邊平移的距離，負值往右手邊。
     * @return 局部座標向量。
     */
    private fun localHandVector(size: MahjongTileSize, handSize: Int, tileIndex: Int, handShift: Double): TileTableVector {
        val alongSide = ((handSize - 1) / 2.0 - tileIndex) * stackStep(size) - handShift
        return TileTableVector(x = alongSide, y = 0.0, z = handEdgeOffset(size))
    }

    /**
     * 依 controller 座標、桌子世界朝向與座位 index，算出這位玩家目前摸到、尚未併入立牌或打出的那張牌
     * 的世界座標——緊鄰立牌列尾端外一段看得出來的縫隙，不是重新置中整排立牌（真實麻將：摸到的牌先擺
     * 在手牌一側，不會立刻插入、重新排列整排立牌）。跟 [handPlacement] 同樣直接用座位 index 算局部
     * 側面，不經過莊家相對旋轉。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌的大小。
     * @param seatIndex 玩家在固定座位順序中的 index。
     * @param standingTileCount 目前立牌張數，不含剛摸到的牌。
     * @param handShift 立牌與摸牌位整排往玩家左手邊平移的距離，負值往右手邊。
     * @return 摸牌位的世界座標與 yaw。
     */
    fun drawnTilePlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        standingTileCount: Int,
        handShift: Double = 0.0,
    ): MahjongTileWallPlacement {
        require(handShift.isFinite()) { "Hand shift must be finite" }

        val physicalSide = seatLayout.sideOf(seatIndex)
        val local = localDrawnTileVector(tileLayout.tileSize, standingTileCount, handShift)
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = (physicalSide.yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES),
        )
    }

    /**
     * 以局部南側玩家為基準的摸牌位位置：從 [localHandVector] 立牌列的右手邊（`tileIndex = 0`）再往外一個 `stackStep`，額外加上
     * [DRAWN_TILE_GAP_RATIO] 倍 [MahjongTileSize.width] 的縫隙，讓摸到的牌跟立牌列之間有
     * 看得出來的間隔，再扣掉 [handShift]。直立擺放，`z` 跟 [localHandVector] 共用
     * [handEdgeOffset]。
     *
     * @param size 牌的尺寸。
     * @param standingTileCount 立牌張數。
     * @param handShift 整排手牌往玩家左手邊平移的距離，負值往右手邊。
     * @return 局部摸牌位座標向量。
     */
    private fun localDrawnTileVector(size: MahjongTileSize, standingTileCount: Int, handShift: Double): TileTableVector {
        val stackStep = stackStep(size)
        val handRowEdge = (standingTileCount - 1) / 2.0 * stackStep
        val gap = size.width * DRAWN_TILE_GAP_RATIO
        val alongSide = handRowEdge + stackStep + gap - handShift
        return TileTableVector(x = alongSide, y = 0.0, z = handEdgeOffset(size))
    }

    /**
     * 散放牌河中每張牌的世界座標與朝向，見 [TableDiscardArea.SCATTERED] 與 [ScatteredDiscardLayout]。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌牆內側的位置。
     * @param wallStacksPerSide 牌牆最長一面的墩數。沒有實體牌牆時為 null，以標準牌牆計算範圍。
     * @param centerRowTileLimit 沒有實體牌牆時排在桌子中央那一排公開牌最多幾張，見 [centerRowPlacement]。
     * @param patternSeed 這一局使用的位置表種子，見 [ScatteredDiscardLayout.roundPatternSeed]。
     * @param discards 依全桌打出先後排列的牌，包含被鳴走的牌。
     * @return 每張牌的世界座標與 yaw。
     */
    @Suppress("LongParameterList")
    fun scatteredDiscardPlacements(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        wallStacksPerSide: Int?,
        centerRowTileLimit: Int,
        patternSeed: Int,
        discards: List<ScatteredDiscardEntry>,
    ): Map<Uuid, MahjongTileWallPlacement> {
        val pattern = ScatteredDiscardLayout.pattern(patternSeed, scatterBounds(tileLayout, wallStacksPerSide, centerRowTileLimit))
        val towards = discards.map { discard ->
            val toward = rotateForSide(TileTableVector(0.0, 0.0, 1.0), seatLayout.sideOf(discard.seatIndex))
            ScatterRequest(discard.tileId, toward.x, toward.z, discard.isTaken)
        }
        val baseYaw = yawForFacing(tableFacing)
        return ScatteredDiscardLayout.assign(pattern, patternSeed, towards, tileLayout.tileSize).mapValues { (_, scatter) ->
            val worldOffset = rotateForFacing(TileTableVector(scatter.x, scatter.y, scatter.z), tableFacing)
            MahjongTileWallPlacement(
                x = controllerX + BLOCK_CENTER + worldOffset.x,
                y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
                z = controllerZ + BLOCK_CENTER + worldOffset.z,
                yaw = (baseYaw + scatter.angleDegrees).mod(FULL_YAW_DEGREES),
            )
        }
    }

    /**
     * 散放牌河的範圍：四面牌牆內側那條線圍出的正方形，再往內保留縫隙。牌的四個角都要在裡面。
     *
     * - 牌牆斜擺時，每面牌牆的內側線也繞牌牆中心斜擺，四條線圍出跟著斜擺的正方形。
     * - 錯開讓牌牆中心偏離桌邊中點，斜擺後內側線離桌心的距離也跟著改變，這裡以實際的線計算。
     * - 桌心留出擲骰區。沒有實體牌牆時，中央那一排公開牌會隨莊家轉向，桌心再留出這排牌轉到任何方向都放得下的圓。
     * - 桌面局況的中央方塊不放牌，外圈等其他位置用完才放，見 [ScatterBounds.panelReach]。避開中央方塊就排不出位置時才放，
     *   見 [ScatterPattern.usesCentreBlock]。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param wallStacksPerSide 牌牆最長一面的墩數。沒有實體牌牆時為 null，以標準牌牆計算。
     * @param centerRowTileLimit 沒有實體牌牆時排在桌子中央那一排公開牌最多幾張。
     * @return 牌河範圍，以南側座位的方向表示。
     */
    internal fun scatterBounds(tileLayout: TableTileLayoutProfile, wallStacksPerSide: Int?, centerRowTileLimit: Int = 0): ScatterBounds {
        val stacks = wallStacksPerSide ?: STANDARD_WALL_STACKS_PER_SIDE
        val size = tileLayout.tileSize
        val centerRow = if (wallStacksPerSide == null && centerRowTileLimit > 0) {
            val columns = minOf(centerRowTileLimit, CenterRows.MAX_PER_ROW)
            val rows = CenterRows.of(centerRowTileLimit).size
            hypot(columns * stackStep(size) / 2.0, rows * (size.height + size.padding) / 2.0) + size.padding
        } else {
            0.0
        }
        return ScatterBounds(
            reach = wallInnerLine(stacks, tileLayout) - discardWallClearanceMargin(size),
            yawDegrees = wallYawOffset(tileLayout),
            centerClearance = maxOf(scatterDiceClearance(size), centerRow),
            centerBlockReach = panelReach(TABLE_CENTER_BLOCK_SIZE, size),
            panelReach = panelReach(TABLE_CENTER_RESERVED_SIZE, size),
            tileSize = size,
        )
    }

    /**
     * 牌牆靠桌心那條邊所在的直線離桌心的距離。斜擺時這條線也繞牌牆中心斜擺，法線（指向玩家）是 (-sin, cos)。
     *
     * 錯開讓牌牆中心偏離桌邊中點，斜擺後這條線離桌心的距離也跟著改變，這裡以實際的線計算。
     *
     * @param stacksPerSide 牌牆最長一面的墩數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 直線離桌心的距離。
     */
    private fun wallInnerLine(stacksPerSide: Int, tileLayout: TableTileLayoutProfile): Double {
        val radians = wallYawOffset(tileLayout) * PI / HALF_TURN_DEGREES
        // 牌牆中心在 (錯開距離, 牌牆中心離桌心的距離)，線離桌心的距離是中心在法線上的投影扣掉半張牌深。
        return -sin(radians) * staggerShift(tileLayout) + cos(radians) * wallHalfSpan(stacksPerSide, tileLayout) - tileLayout.tileSize.height / 2.0
    }

    /**
     * 依 controller 座標、桌子世界朝向、座位 index 與這位玩家目前牌河總張數，算出牌河中第 [discardIndex] 張牌
     * （依捨牌順序，0-based）的世界座標。
     *
     * - 前三排每排 [DISCARD_TILES_PER_ROW] 張，之後放到玩家右手邊的角落，再放不下時往上疊，見 [localDiscardVector]。
     * - 牌躺平、牌面朝上，與 [wallPlacement] 牌面朝下相反。整體比牌牆更靠近桌子中心。
     * - 跟 [handPlacement] 同樣直接用座位 index 算局部側面，不經過莊家相對旋轉。牌河屬於捨牌者自己，一局之中跟著座位不變。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌的大小。
     * @param seatIndex 捨牌玩家在固定座位順序中的 index。
     * @param discardIndex 此牌在牌河中的零基底捨牌次序。
     * @param isSidewaysMarked 這張牌是否要側身呈現，例如立直宣告牌。
     *   - 為 `true` 時額外把 yaw 轉 [TableLayoutConstants.SIDEWAYS_YAW_OFFSET] 度。
     *   - 側身牌沿排列方向（局部 X 軸）佔用的寬度是 [MahjongTileSize.height]，
     *     而非直立牌的 [MahjongTileSize.width]。
     *   - [sidewaysMarkedDiscardIndex] 讓 [localDiscardVector] 知道該格用哪一個寬度計算與左右鄰居的間距，避免重疊。
     *     做法與 [meldPlacement] 依牌實際朝向換算寬度相同。
     * @param sidewaysMarkedDiscardIndex 這位玩家牌河裡側身標記那張牌自己的 [discardIndex]（`null`
     * 代表這位玩家目前沒有任何側身標記牌）。同一位玩家牌河裡最多只會有一張側身標記牌。
     * @return 牌河格位的世界座標與 yaw。
     */
    fun discardPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        discardIndex: Int,
        isSidewaysMarked: Boolean,
        sidewaysMarkedDiscardIndex: Int?,
    ): MahjongTileWallPlacement {
        require(discardIndex >= 0) { "Discard index must not be negative" }

        val physicalSide = seatLayout.sideOf(seatIndex)
        val local = localDiscardVector(tileLayout, discardIndex, sidewaysMarkedDiscardIndex)
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        val baseYaw = (physicalSide.yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = if (isSidewaysMarked) (baseYaw + TableLayoutConstants.SIDEWAYS_YAW_OFFSET).mod(FULL_YAW_DEGREES) else baseYaw,
        )
    }

    /**
     * 桌子正中央平放的牌中第 [index] 張的位置，牌面朝向 [seatIndex] 的玩家。
     *
     * - 每排最多 [CenterRows.MAX_PER_ROW] 張，從該玩家看由左至右、由遠到近排列，間距與牌河相同。
     * - 各排盡量平均，例如五張排成三張加兩張。每一排與全部的排都以桌心為中點。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌的大小。
     * @param seatIndex 牌面朝向的玩家座位 index。
     * @param index 這張牌在桌子中央的零基底順序。
     * @param count 桌子中央的總張數。
     * @return 中央格位的世界座標與 yaw。
     */
    fun centerRowPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        index: Int,
        count: Int,
    ): MahjongTileWallPlacement {
        require(index in 0 until count) { "Center tile index $index is outside $count center tiles" }
        val physicalSide = seatLayout.sideOf(seatIndex)
        val rows = CenterRows.of(count)
        val row = rows.indexOfFirst { index in it }
        val size = tileLayout.tileSize
        val local = TileTableVector(
            x = (index - rows[row].first - (rows[row].count() - 1) / 2.0) * stackStep(size),
            y = 0.0,
            z = (row - (rows.size - 1) / 2.0) * (size.height + size.padding),
        )
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = (physicalSide.yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES),
        )
    }

    /**
     * 以局部南側玩家為基準的單張牌河牌位置。
     *
     * 每一層 [discardTilesPerLayer] 張，依序放在兩個區塊，見 [discardCellOf]。角落放不下（見 [discardCornerFits]）時每一層只有主要區塊：
     *
     * - 主要區塊：[DISCARD_SAFE_ROWS] 排，每排 [DISCARD_TILES_PER_ROW] 張，沿排列方向（局部 X 軸）對稱置中。
     * - 角落區塊：主要區塊右邊、玩家右手邊的角落，同樣 [DISCARD_SAFE_ROWS] 排，每排 [DISCARD_CORNER_TILES_PER_ROW] 張，
     *   從 [discardCornerBlockLeft] 開始。
     * - 兩個區塊的排互相對齊。同一排往玩家右手邊排，下一排往桌緣方向（局部 Z 軸正向）。第一排的距離見 [discardRowBaseOffset]。
     * - 放滿一層後，從第一張的位置往上疊下一層。
     *
     * 牌的位置與牌牆剩下多少無關，放好的牌不會因為之後的捨牌移動。
     *
     * 側身標記牌：
     *
     * - 每排第一格都用假設全部直立的公式計算，同一區塊各排的第一格對齊在同一條軸線上。
     * - 同一層同一排有側身標記牌（[sidewaysMarkedDiscardIndex]）時，從那一格開始往右多挪
     *   [MahjongTileSize.height] 與 [MahjongTileSize.width] 的差距。
     *   側身牌橫向佔用的空間比直立牌寬，見 [meldPlacement] 依牌實際朝向換算寬度的做法。
     * - 側身格本身只挪一半，讓左緣仍對齊直立牌的位置。之後的格子挪全額，與其他直立牌保持固定間距。
     */
    private fun localDiscardVector(
        tileLayout: TableTileLayoutProfile,
        discardIndex: Int,
        sidewaysMarkedDiscardIndex: Int?,
    ): TileTableVector {
        val size = tileLayout.tileSize
        val tilesPerLayer = discardTilesPerLayer(tileLayout)
        val cell = discardCellOf(discardIndex, tilesPerLayer)
        val sidewaysColumn = sidewaysMarkedDiscardIndex
            ?.let { discardCellOf(it, tilesPerLayer) }
            ?.takeIf { it.layer == cell.layer && it.isCorner == cell.isCorner && it.row == cell.row }
            ?.column

        val firstTileCenter = if (cell.isCorner) discardCornerBlockLeft(size) + size.width / 2.0 else -(DISCARD_TILES_PER_ROW - 1) / 2.0 * stackStep(size)
        val baseAlongSide = firstTileCenter + cell.column * stackStep(size)
        val alongSide = when {
            sidewaysColumn == null || cell.column < sidewaysColumn -> baseAlongSide
            cell.column == sidewaysColumn -> baseAlongSide + sidewaysExtraWidth(size) / 2.0
            else -> baseAlongSide + sidewaysExtraWidth(size)
        }

        return TileTableVector(
            x = alongSide,
            y = cell.layer * (size.depth + size.padding),
            z = discardRowBaseOffset(tileLayout) + cell.row * (size.height + size.padding),
        )
    }

    /**
     * 牌河中的一格。
     *
     * @property layer 第幾層，最下層為 `0`。
     * @property isCorner 是否在角落區塊。否則在主要區塊。
     * @property row 區塊中的第幾排，最靠近桌心的一排為 `0`。
     * @property column 這一排從左邊數來的第幾張。
     */
    private data class DiscardCell(val layer: Int, val isCorner: Boolean, val row: Int, val column: Int)

    /**
     * 第 [discardIndex] 張牌所在的格子：每一層先放主要區塊，再放角落區塊。
     *
     * @param discardIndex 牌河中的零基底捨牌次序。
     * @param tilesPerLayer 每一層的張數，見 [discardTilesPerLayer]。只有主要區塊的張數時不使用角落區塊。
     * @return 格子。
     */
    private fun discardCellOf(discardIndex: Int, tilesPerLayer: Int): DiscardCell {
        val layer = discardIndex / tilesPerLayer
        val inLayer = discardIndex % tilesPerLayer
        val isCorner = inLayer >= DISCARD_MAIN_BLOCK_TILES
        val inBlock = if (isCorner) inLayer - DISCARD_MAIN_BLOCK_TILES else inLayer
        val tilesPerRow = if (isCorner) DISCARD_CORNER_TILES_PER_ROW else DISCARD_TILES_PER_ROW
        return DiscardCell(layer = layer, isCorner = isCorner, row = inBlock / tilesPerRow, column = inBlock % tilesPerRow)
    }

    /**
     * 依 controller 座標、桌子世界朝向與座位 index，算出這位玩家副露區中偏離桌角錨點 [alongOffsetFromCorner] 距離的那張牌的世界座標。
     *
     * 錨點與排列：
     *
     * - 副露區錨定在桌子實際邊界的固定角落（玩家自己右手邊），不是相對手牌列／摸牌位的浮動錨點，
     *   見 [MELD_AREA_CORNER_OFFSET] KDoc。
     * - 第一組（最早宣告）副露的最右側那張牌貼齊錨點，後續每組依序往玩家自己手牌方向（局部 X 軸負向）排開。
     * - 單一組內鳴取牌落在哪個格位，由呼叫端依鳴取來源方位（`RelativeDirection`）換算。
     *
     * 側身與直立：
     *
     * - 側身牌（[isSidewaysTile]）沿排列方向的寬度是 [MahjongTileSize.height]，直立牌是
     *   [MahjongTileSize.width]，與 [wallPlacement] 的躺平慣例相同。
     * - 因此 [alongOffsetFromCorner] 是呼叫端依每張牌實際寬度累加的距離，不是格數乘固定間距，側身牌才不會與隔壁重疊。
     * - 垂直於排列方向的位置（`z`）也依 [isSidewaysTile] 換算，讓兩種朝向的牌靠桌緣那一側的外緣都對齊
     *   [MELD_NEAR_EDGE_LINE]。
     *
     * 跟 [handPlacement]／[discardPlacement] 同樣直接用座位 index 算局部側面，不經過莊家相對旋轉。
     * 副露屬於宣告玩家自己，一局之中跟著座位不變。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌的大小。
     * @param seatIndex 副露玩家在固定座位順序中的 index。
     * @param alongOffsetFromCorner 這張牌中心點沿排列方向距離桌角錨點（[MELD_AREA_CORNER_OFFSET]）的實際世界距離，
     *   往玩家自己手牌方向為正。
     *   - 呼叫端需自行沿排列方向累加每張已放置牌的半寬。
     *   - 這裡不做邊界檢查，呼叫端須確保副露不延伸進手牌列範圍。
     * @param isSidewaysTile 這張牌是否為鳴取自他家、需側身呈現的牌。為 `true` 時額外把 yaw 轉 [TableLayoutConstants.SIDEWAYS_YAW_OFFSET] 度，
     *   並依側身牌的實際外觀寬度換算 `x`／`z`。
     * @param depthOffsetFromEdge 這張牌垂直於排列方向（局部 Z 軸）額外往桌子中心推的距離。
     *   - `0.0`（預設值）代表跟同排其他牌一樣貼齊 [MELD_NEAR_EDGE_LINE]。
     *   - 加槓（`MeldType.AddedKan`）補上的第 4 張牌用這個參數疊在原碰側身牌靠桌子中心的那一側，不放在排列方向的旁邊。
     *   - 其餘所有牌固定 `0.0`。
     *
     * @return 副露牌格位的世界座標與 yaw。
     */
    fun meldPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        alongOffsetFromCorner: Double,
        isSidewaysTile: Boolean,
        depthOffsetFromEdge: Double = 0.0,
    ): MahjongTileWallPlacement {
        require(alongOffsetFromCorner >= 0.0) { "Along offset from corner must not be negative" }
        require(depthOffsetFromEdge >= 0.0) { "Depth offset from edge must not be negative" }

        val physicalSide = seatLayout.sideOf(seatIndex)
        val local = localMeldVector(tileLayout.tileSize, alongOffsetFromCorner, isSidewaysTile, depthOffsetFromEdge)
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        val baseYaw = (physicalSide.yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = if (isSidewaysTile) (baseYaw + TableLayoutConstants.SIDEWAYS_YAW_OFFSET).mod(FULL_YAW_DEGREES) else baseYaw,
        )
    }

    /**
     * 以局部南側玩家為基準的單張副露牌位置：沿排列方向（局部 X 軸）從 [MELD_AREA_CORNER_OFFSET] 桌角
     * 錨點往負向（玩家自己手牌方向）位移 [alongOffsetFromCorner]。垂直於排列方向（局部 Z 軸）依
     * [isSidewaysTile] 換算讓外緣對齊 [MELD_NEAR_EDGE_LINE]（副露區自己緊貼桌子實際邊界的外緣線，
     * 不是手牌那條退縮過的線，見該常數 KDoc），不是固定值——直立牌沿排列方向的寬度是
     * [MahjongTileSize.width]，垂直方向是 [MahjongTileSize.height]。側身牌兩者
     * 互換。[depthOffsetFromEdge] 大於 `0.0` 時再額外往桌子中心方向（局部 Z 軸負向）推這麼多距離。
     *
     * @param size 牌的尺寸。
     * @param alongOffsetFromCorner 從桌角沿排列方向累加的距離。
     * @param isSidewaysTile 牌是否側身擺放。
     * @param depthOffsetFromEdge 往桌子中心方向額外推移的距離。
     * @return 副露牌的局部座標向量。
     */
    private fun localMeldVector(
        size: MahjongTileSize,
        alongOffsetFromCorner: Double,
        isSidewaysTile: Boolean,
        depthOffsetFromEdge: Double,
    ): TileTableVector {
        val alongSide = MELD_AREA_CORNER_OFFSET - alongOffsetFromCorner
        val halfPerpendicularFootprint = if (isSidewaysTile) size.width / 2.0 else size.height / 2.0
        val perpendicular = MELD_NEAR_EDGE_LINE - halfPerpendicularFootprint - depthOffsetFromEdge
        return TileTableVector(x = alongSide, y = 0.0, z = perpendicular)
    }

    /**
     * 一條沿排列方向的列在局部座標中可用的範圍：不超出桌面內框，也不碰到牌牆。
     *
     * 只檢查垂直方向與這條列重疊的牌牆牌與其他座位的牌，並在兩者之間保留 [handCornerGap]。斜放的牌以真實距離計算，牌角離
     * 這條列裡任何一點都不少於這段間距。沒有實體牌牆時只受桌面內框與其他座位的牌限制。
     *
     * @param wall 從這個座位看出去，牌牆在這一局剩下時間裡可能佔到的範圍。沒有實體牌牆時為 null。
     * @param nearZ 這條列離桌心較近的邊界（局部 Z）。
     * @param farZ 這條列離桌心較遠的邊界（局部 Z）。
     * @param others 其他座位的副露與移出的牌。
     * @param size 牌的尺寸，決定保留的間距。
     * @return 可用範圍，往玩家右手邊為正。
     */
    internal fun rowSpan(
        wall: MahjongSeatWallClearance?,
        nearZ: Double,
        farZ: Double,
        others: MahjongSeatAreaObstacles = MahjongSeatAreaObstacles.EMPTY,
        size: MahjongTileSize,
    ): RowSpan {
        var left = -MELD_AREA_CORNER_OFFSET
        var right = MELD_AREA_CORNER_OFFSET
        (wall?.footprints.orEmpty() + others.footprints).forEach { footprint ->
            if (footprint.maxZ() > nearZ && footprint.minZ() < farZ) {
                // 斜放的牌角離這條列的真實距離也要保留間距，不只是水平距離。
                val (occupiedLeft, occupiedRight) = checkNotNull(footprint.xRangeWithin(nearZ, farZ, handCornerGap(size)))
                if (footprint.x < 0.0) {
                    left = maxOf(left, occupiedRight)
                } else {
                    right = minOf(right, occupiedLeft)
                }
            }
        }
        return RowSpan(left, right)
    }

    /**
     * 依牌牆位置建立讓位範圍。位置通常是規則回報的這一局剩下時間裡牌牆可能佔到的位置。
     *
     * @param sideLayout 規則指定並已解析的牌牆面與桌邊對應。
     * @param tileLayout 該規則的桌面牌位配置。
     * @param sideStacks 牌牆每面的墩數。
     * @param placements 牌牆位置。
     * @return 以桌面座標保存的讓位範圍。
     */
    fun wallClearance(
        sideLayout: MahjongTileWallSideLayout,
        tileLayout: TableTileLayoutProfile,
        sideStacks: TileWallSideStacks,
        placements: Collection<TileWallPlacement>,
    ): MahjongTableWallClearance = MahjongTableWallClearance(
        longestSideStacks = sideStacks.longest,
        tileSize = tileLayout.tileSize,
        footprints = placements.map { placement ->
            val projected = wallPlacement(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                sideLayout = sideLayout,
                tileLayout = tileLayout,
                sideStacks = sideStacks,
                placement = placement,
            )
            TableWallFootprint(x = projected.x - BLOCK_CENTER, z = projected.z - BLOCK_CENTER, yaw = projected.yaw)
        },
    )

    /**
     * 把桌面座標的讓位範圍轉到指定桌邊座位的局部座標，並依牌的朝向算出佔用的範圍，斜放的牌保留斜放的形狀。
     *
     * @param clearance 桌面座標的讓位範圍。
     * @param side 座位所在的桌邊。
     * @return 該座位局部座標的讓位範圍。
     */
    internal fun seatWallClearance(clearance: MahjongTableWallClearance, side: MahjongTableSide): MahjongSeatWallClearance = MahjongSeatWallClearance(
        longestSideStacks = clearance.longestSideStacks,
        footprints = clearance.footprints.map { footprint ->
            val local = rotateFromSide(TileTableVector(footprint.x, 0.0, footprint.z), side)
            seatFootprintOf(
                x = local.x,
                z = local.z,
                relativeYawRadians = (footprint.yaw - side.yaw) * PI / HALF_TURN_DEGREES,
                width = clearance.tileSize.width,
                depth = clearance.tileSize.height,
            )
        },
    )

    /**
     * 把座位局部座標中平放的一張牌，轉成以桌面座標保存的範圍。
     *
     * @param x 牌中心的局部 X。
     * @param z 牌中心的局部 Z。
     * @param isSideways 是否橫放。
     * @param side 座位所在的桌邊。
     * @return 桌面座標的範圍，可再用 [seatWallClearance] 轉到其他座位。
     */
    internal fun tableFootprint(x: Double, z: Double, isSideways: Boolean, side: MahjongTableSide): TableWallFootprint {
        val table = rotateForSide(TileTableVector(x, 0.0, z), side)
        val yaw = if (isSideways) side.yaw + TableLayoutConstants.SIDEWAYS_YAW_OFFSET else side.yaw
        return TableWallFootprint(x = table.x, z = table.z, yaw = yaw.mod(FULL_YAW_DEGREES))
    }

    /**
     * 自己這面牌牆中段靠桌緣那一側的局部 Z。斜擺的牌牆兩端分別比這裡更靠近與更遠離玩家，由 [rowSpan] 逐張讓開。
     *
     * @param wallStacksPerSide 牌牆最長一面的墩數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 牌牆外緣的局部 Z。
     */
    internal fun wallOuterFace(wallStacksPerSide: Int, tileLayout: TableTileLayoutProfile): Double = wallHalfSpan(wallStacksPerSide, tileLayout) + tileLayout.tileSize.height / 2.0

    /**
     * 副露放在牌牆與手牌之間時，牌牆還要再往桌心移動多少才不碰到副露列，以標準大小的牌計算，與
     * [TableTileLayoutProfile.wallInset] 同一個單位。
     *
     * @param wallStacksPerSide 牌牆最長一面的墩數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 還不夠的距離。小於 `0` 時牌牆已經離開副露列；等於 `0` 時剛好貼齊，仍算放不下。
     */
    internal fun frontMeldWallShortfall(wallStacksPerSide: Int, tileLayout: TableTileLayoutProfile): Double {
        val size = tileLayout.tileSize
        val rowInnerEdge = frontMeldRowZ(size) - size.height / 2.0
        return (wallOuterFace(wallStacksPerSide, tileLayout) - rowInnerEdge) / tileLayout.tileScale
    }

    /**
     * 斜擺的牌牆兩端超出桌面內框多遠：兩端那墩牌的牌角離桌心最遠的距離，減去 [TABLE_HALF_EXTENT]。
     *
     * @param wallStacksPerSide 牌牆最長一面的墩數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 超出的距離。不大於 `0` 時整面牌牆都在桌面上。
     */
    internal fun wallTableOverhang(wallStacksPerSide: Int, tileLayout: TableTileLayoutProfile): Double {
        val size = tileLayout.tileSize
        val radians = wallYawOffset(tileLayout) * PI / HALF_TURN_DEGREES
        return listOf(0, wallStacksPerSide - 1).flatMap { stack ->
            val center = localWallVector(spanStacks = wallStacksPerSide, sideStacks = wallStacksPerSide, stack = stack, layer = 0, tileLayout = tileLayout)
            seatFootprintOf(x = center.x, z = center.z, relativeYawRadians = radians, width = size.width, depth = size.height).corners()
        }.maxOf { maxOf(abs(it.x), abs(it.z)) } - TABLE_HALF_EXTENT
    }

    /**
     * 開局前確認這條規則在這個人數下擺得進桌子：
     *
     * - 有實體牌牆時，規則最長一面的墩數要符合 [requireWallFits]。
     * - 散放牌河時，擲骰區與牌牆之間要放得下牌，見 [requireScatterRoom]。與擺牌時一樣依規則的牌牆布局計算，
     *   不論牌牆有沒有實際擺出來。
     *
     * 墩數可能隨人數與房間選項改變，例如有花牌的玩法多出一墩，所以登記配置時只能先檢查標準牌牆。
     *
     * @param module 已依房間選項建立的規則模組。
     * @param playerCount 開局的人數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 擺不下的原因，供記錄檔診斷。擺得下時為 null。
     */
    fun tableFitProblem(module: MahjongRuleModule<*>, playerCount: Int, tileLayout: TableTileLayoutProfile): String? {
        val stacks = wallSideStacks(module, playerCount)?.longest
        return try {
            if (stacks != null && module.createPhysicalWallLayoutPolicy() != null) requireWallFits(stacks, tileLayout)
            requireScatterRoom(tileLayout, stacks, module.maxFaceUpWallTileCount())
            null
        } catch (problem: IllegalArgumentException) {
            problem.message ?: problem.toString()
        }
    }

    /**
     * 確認散放的牌河在擲骰區（與中央那一排公開牌）和牌牆之間放得下牌：每一局可能用到的位置表都至少有一個位置。
     * 牌牆內縮或斜擺得太多時，放進中央方塊也排不出一張牌，打不出第一張牌。
     *
     * 整齊排列的牌河不檢查。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param wallStacksPerSide 牌牆最長一面的墩數。規則沒有牌牆布局時為 null，以標準牌牆計算。
     * @param centerRowTileLimit 沒有實體牌牆時排在桌子中央那一排公開牌最多幾張。
     * @throws IllegalArgumentException 放不下時。
     */
    internal fun requireScatterRoom(tileLayout: TableTileLayoutProfile, wallStacksPerSide: Int?, centerRowTileLimit: Int) {
        if (tileLayout.discardArea != TableDiscardArea.SCATTERED) return
        val bounds = scatterBounds(tileLayout, wallStacksPerSide, centerRowTileLimit)
        require(ScatteredDiscardLayout.PATTERN_SEEDS.all { seed -> ScatteredDiscardLayout.pattern(seed, bounds).slots.isNotEmpty() }) {
            "Scattered discards have no room for a tile between the table centre, reserved up to ${bounds.centerClearance}, " +
                "and the discard area's edge at ${bounds.reach}; lower the wall inset or the wall yaw"
        }
    }

    /**
     * 散放的牌河要放進桌面局況的中央方塊才有位置的原因：有位置表避開中央方塊就排不出位置。整齊排列的牌河不會放進去。
     *
     * 這樣的配置已棄用，0.5.0 起拒絕。以標準 17 墩的牌牆判斷，墩數更多的牌牆離桌心更遠，實際擺牌時可能不必用到中央方塊。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param centerRowTileLimit 沒有實體牌牆時排在桌子中央那一排公開牌最多幾張。只看配置時為 `0`。
     * @return 供記錄檔說明的原因與調整方式。避得開中央方塊時為 null。
     */
    @RemoveIn("0.5.0", "Reject profiles without a scattered spot outside the centre block at registration, or before the match starts when the rule has no wall layout.")
    internal fun centreDiscardReason(tileLayout: TableTileLayoutProfile, centerRowTileLimit: Int = 0): String? {
        if (tileLayout.discardArea != TableDiscardArea.SCATTERED) return null
        val bounds = scatterBounds(tileLayout, null, centerRowTileLimit)
        return "scattered discards have no room between the block at the table centre and a wall of 17 stacks, so they may use the centre; lower the wall inset or the wall yaw"
            .takeIf { ScatteredDiscardLayout.PATTERN_SEEDS.any { seed -> ScatteredDiscardLayout.pattern(seed, bounds).usesCentreBlock } }
    }

    /**
     * 確認這種墩數的牌牆放得下：不超出桌面，副露放在牌牆與手牌之間時也不碰到副露列。
     *
     * 標準 17 墩的牌牆在登記配置時檢查，規則實際的墩數在開局前（見 [tableFitProblem]）與建立牌牆投影時檢查。
     *
     * @param wallStacksPerSide 牌牆最長一面的墩數。
     * @param tileLayout 該規則的桌面牌位配置。
     * @throws IllegalArgumentException 放不下時。
     */
    internal fun requireWallFits(wallStacksPerSide: Int, tileLayout: TableTileLayoutProfile) {
        val overhang = wallTableOverhang(wallStacksPerSide, tileLayout)
        require(overhang <= 0.0) {
            "A $wallStacksPerSide-stack wall at this yaw leaves the tabletop by $overhang; move it toward the centre or make the tiles smaller"
        }
        if (tileLayout.meldArea == TableMeldArea.BETWEEN_WALL_AND_HAND) {
            val shortfall = frontMeldWallShortfall(wallStacksPerSide, tileLayout)
            require(shortfall < 0.0) {
                "Melds between the wall and the hand need a $wallStacksPerSide-stack wall inset above ${tileLayout.wallInset + shortfall}: ${tileLayout.wallInset}"
            }
        }
    }

    /**
     * 手牌那一列的局部 Z 範圍，以推倒平放時的深度計算，立著與推倒時都不碰到其他牌。
     *
     * @param size 牌的尺寸。
     * @return 離桌心較近與較遠的邊界。
     */
    internal fun handRowBand(size: MahjongTileSize): RowSpan = RowSpan(handEdgeOffset(size) - size.height / 2.0, handEdgeOffset(size) + size.height / 2.0)

    /**
     * 擺在牌牆與手牌之間的副露列，平放牌中心的局部 Z。貼著推倒平放後的手牌，手牌推倒時也不會碰到副露。
     *
     * @param size 牌的尺寸。
     * @return 局部 Z。
     */
    internal fun frontMeldRowZ(size: MahjongTileSize): Double = handEdgeOffset(size) - size.height - frontMeldGap(size)

    /**
     * 貼齊桌緣的平放牌列（桌角副露與手牌列右手邊放不下的副露），直立平放牌中心的局部 Z。
     *
     * @param size 牌的尺寸。
     * @return 局部 Z。
     */
    internal fun edgeRowZ(size: MahjongTileSize): Double = MELD_NEAR_EDGE_LINE - size.height / 2.0

    /**
     * 立牌與摸牌位置中時，整排左右兩端的局部 X。
     *
     * @param size 牌的尺寸。
     * @param handSize 立牌張數。
     * @param hasDrawnTile 是否另有摸牌位。
     * @return 左端與右端。
     */
    internal fun handRowEdges(size: MahjongTileSize, handSize: Int, hasDrawnTile: Boolean): RowSpan {
        val stackStep = stackStep(size)
        val halfRow = if (handSize > 0) (handSize - 1) / 2.0 * stackStep + size.width / 2.0 else 0.0
        val drawnExtra = if (hasDrawnTile) stackStep + size.width * DRAWN_TILE_GAP_RATIO else 0.0
        return RowSpan(-halfRow, halfRow + drawnExtra)
    }

    /**
     * 讓整排手牌落在 [leftLimit] 與 [rightLimit] 之間所需的平移：右端一定不超出右界。左端超出左界時往右讓，但不因此超出右界。
     *
     * @param size 牌的尺寸。
     * @param handSize 立牌張數。
     * @param hasDrawnTile 是否另有摸牌位。
     * @param leftLimit 左界（局部 X）。
     * @param rightLimit 右界（局部 X）。
     * @return 往玩家左手邊平移的距離，負值往右手邊。
     */
    internal fun fitHandShift(
        size: MahjongTileSize,
        handSize: Int,
        hasDrawnTile: Boolean,
        leftLimit: Double,
        rightLimit: Double,
    ): Double {
        if (handSize <= 0 && !hasDrawnTile) return 0.0
        val edges = handRowEdges(size, handSize, hasDrawnTile)
        // 往右讓出左界只在不碰到右側牌組時進行；兩邊都放不下時優先避開右側的副露。
        return maxOf(edges.right - rightLimit, minOf(0.0, edges.left - leftLimit))
    }

    /**
     * 玩家牌區中任一張平放牌的世界座標：局部座標以坐在桌子南側的玩家為基準。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param seatIndex 玩家在固定座位順序中的 index。
     * @param x 牌中心的局部 X，往玩家右手邊為正。
     * @param y 離桌面的高度，往上疊的牌大於 0。
     * @param z 牌中心的局部 Z，往玩家方向為正。
     * @param isSidewaysTile 是否橫放。
     * @return 世界座標與 yaw。
     */
    internal fun areaTilePlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        seatIndex: Int,
        x: Double,
        y: Double,
        z: Double,
        isSidewaysTile: Boolean,
    ): MahjongTileWallPlacement {
        val physicalSide = seatLayout.sideOf(seatIndex)
        val worldOffset = rotateForFacing(rotateForSide(TileTableVector(x = x, y = y, z = z), physicalSide), tableFacing)
        val baseYaw = (physicalSide.yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = if (isSidewaysTile) (baseYaw + TableLayoutConstants.SIDEWAYS_YAW_OFFSET).mod(FULL_YAW_DEGREES) else baseYaw,
        )
    }

    /**
     * 正要交給其他玩家的牌在持有人走道上的世界座標：背面朝上放在牌牆內側、桌子中央保留區的外圍，整排以座位中央置中，
     * 牌的擺法與牌牆相同，短邊順著走道。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌的大小。
     * @param seatIndex 持有人的座位 index。
     * @param tileCount 走道上的牌數。
     * @param tileIndex 牌在走道上的零基底順序，從持有人左手邊數起。
     * @return 世界座標與 yaw。
     */
    internal fun passingLanePlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        tileCount: Int,
        tileIndex: Int,
    ): MahjongTileWallPlacement {
        require(tileIndex in 0 until tileCount) { "Passing lane index $tileIndex out of range for $tileCount tiles" }
        val size = tileLayout.tileSize
        return areaTilePlacement(
            controllerX = controllerX,
            controllerY = controllerY,
            controllerZ = controllerZ,
            tableFacing = tableFacing,
            seatLayout = seatLayout,
            seatIndex = seatIndex,
            x = (tileIndex - (tileCount - 1) / 2.0) * stackStep(size),
            y = 0.0,
            z = passingLaneZ(size),
            isSidewaysTile = false,
        )
    }

    /**
     * 走道所圍的桌心。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @return 走道。
     */
    internal fun passingLane(controllerX: Int, controllerZ: Int): PassingLane = PassingLane(controllerX + BLOCK_CENTER, controllerZ + BLOCK_CENTER)

    /**
     * 走道上的牌中心的局部 Z：在桌子中央保留區外圍，隔著 [PASSING_LANE_CENTER_GAP]，轉過桌角時也不會進到保留區。
     *
     * @param size 牌的尺寸。
     * @return 局部 Z。
     */
    internal fun passingLaneZ(size: MahjongTileSize): Double = TABLE_CENTER_RESERVED_SIZE / 2.0 + PASSING_LANE_CENTER_GAP + size.height / 2.0

    /**
     * 標準 17 墩牌牆的內緣還要再往桌緣移動多少才不碰到走道上的牌，以標準大小的牌計算，與
     * [TableTileLayoutProfile.wallInset] 同一個單位。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 還不夠的距離。不大於 `0` 時走道上的牌不碰到牌牆。
     */
    internal fun passingLaneWallShortfall(tileLayout: TableTileLayoutProfile): Double {
        val size = tileLayout.tileSize
        val laneOuterEdge = passingLaneZ(size) + size.height / 2.0
        return (laneOuterEdge - wallInnerLine(STANDARD_WALL_STACKS_PER_SIDE, tileLayout)) / tileLayout.tileScale
    }

    /**
     * 依鳴取來源方位，換算鳴取牌在副露組內的格位。`0` 為組內最左，靠近副露區桌角錨點。
     *
     * - 上家（[RelativeDirection.Left]，吃唯一合法來源）固定最左。
     * - 對家（[RelativeDirection.Across]）固定格位 `1`，三張的碰與四張的槓都一樣。四張時是偏左第二張，不是正中央。
     * - 下家（[RelativeDirection.Right]）固定最右。
     * - 暗槓（[RelativeDirection.Self]，沒有鳴牌來源）回傳 `null`，呼叫端據此不重排、四張全部直立呈現。
     *
     * [MahjongPlayerAreaLayout] 與除錯預覽共用這套判斷。
     *
     * @param direction 鳴取來源方向。
     * @param tileCount 副露組內牌張數。
     * @return 鳴取牌在組內的零基底格位。暗槓回傳 null。
     */
    fun sidewaysSlotIndex(direction: RelativeDirection, tileCount: Int): Int? = when (direction) {
        RelativeDirection.Left -> SIDEWAYS_SLOT_LEFT
        RelativeDirection.Across -> SIDEWAYS_SLOT_ACROSS
        RelativeDirection.Right -> tileCount - 1
        RelativeDirection.Self -> null
    }

    /**
     * 第一組副露距離桌角錨點的起點：角落有規則桌面物件時，先讓開 [cornerPropWidth]，再隔一個 [meldGroupGap]。
     * 角落沒有物件時從桌角開始。
     *
     * @param cornerPropWidth 角落規則物件佔用的寬度。
     * @param size 牌的尺寸。
     * @return 第一組副露的起始偏移。
     */
    fun meldStartOffset(cornerPropWidth: Double, size: MahjongTileSize): Double = if (cornerPropWidth > 0.0) cornerPropWidth + meldGroupGap(size) else 0.0

    /**
     * 取得標準席位的桌面局部朝向，供面向該玩家的公開牌或標記使用。
     *
     * 兩人座位使用相對兩側，不能把座位索引直接乘上九十度。世界中的桌子轉角由呈現時另外加上。
     *
     * @param seatLayout 完整玩家人數對應的標準布局。
     * @param seatIndex 要面向的玩家席位索引。
     * @return 以角度表示的席位局部朝向。
     */
    fun seatYaw(seatLayout: MahjongTableSeatLayout, seatIndex: Int): Float = seatLayout.sideOf(seatIndex).yaw

    /**
     * 把座位錨點加上本地偏移，換算成世界座標與朝向。
     *
     * 錨點與偏移都以「坐在桌子南側的玩家」為基準。這裡依座位所在的桌子側面與桌子朝向旋轉，呼叫端不需要
     * 處理旋轉。跟座位一樣直接用座位 index 算側面，不經過莊家相對旋轉。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param tileLayout 該規則的桌面牌位配置，決定牌河與手牌錨點的位置。
     * @param seatIndex 玩家在固定座位順序中的 index。
     * @param anchor 座位上的基準位置。
     * @param offset 相對於 [anchor] 的偏移。
     * @param yawOffset 在座位原本朝向之上額外轉動的角度（度）。
     * @return 錨點偏移後的世界座標與 yaw。
     */
    fun seatAnchorPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        anchor: TableSeatAnchor,
        offset: TableSeatOffset,
        yawOffset: Float = 0f,
    ): MahjongTileWallPlacement {
        val physicalSide = seatLayout.sideOf(seatIndex)
        val anchorVector = localAnchorVector(anchor, tileLayout)
        val local = TileTableVector(
            x = anchorVector.x + offset.x,
            y = anchorVector.y + offset.y,
            z = anchorVector.z + offset.z,
        )
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = (physicalSide.yaw + yawForFacing(tableFacing) + yawOffset).mod(FULL_YAW_DEGREES),
        )
    }

    /**
     * 以局部南側玩家為基準的錨點位置。
     *
     * - [TableSeatAnchor.DISCARD_INNER_EDGE]：牌河第一排（[discardRowBaseOffset] 是牌中心點）往桌子中心退半張牌
     *   高，即牌河靠桌子中心那條邊。沿排列方向置中。
     * - [TableSeatAnchor.MELD_CORNER]：副露角落，沿排列方向位於 [MELD_AREA_CORNER_OFFSET]，垂直方向位於
     *   [MELD_NEAR_EDGE_LINE]。
     * - [TableSeatAnchor.HAND_ROW_CENTER]：手牌那一列的中央，沿排列方向置中，垂直方向位於 [handEdgeOffset]。
     *
     * @param anchor 座位上的基準位置。
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 基準位置的局部座標向量。
     */
    private fun localAnchorVector(anchor: TableSeatAnchor, tileLayout: TableTileLayoutProfile): TileTableVector = when (anchor) {
        TableSeatAnchor.DISCARD_INNER_EDGE -> TileTableVector(x = 0.0, y = 0.0, z = discardRowBaseOffset(tileLayout) - tileLayout.tileSize.height / 2.0)
        TableSeatAnchor.MELD_CORNER -> TileTableVector(x = MELD_AREA_CORNER_OFFSET, y = 0.0, z = MELD_NEAR_EDGE_LINE)
        TableSeatAnchor.HAND_ROW_CENTER -> TileTableVector(x = 0.0, y = 0.0, z = handEdgeOffset(tileLayout.tileSize))
    }

    /**
     * 依 controller 座標，算出桌面中央局況顯示（`MahjongRoundInfoEntity`）該擺放的世界座標——單一
     * entity 置中於桌面正中央，不需要依座位旋轉（billboard 顯示永遠面向鏡頭，見該 entity 的
     * renderer），高度高於牌牆／骰子等桌面物件（[ROUND_INFO_HEIGHT_ABOVE_TABLE]），避免文字被遮擋。回傳值的 `yaw` 未使用
     * （billboard 不需要固定朝向），固定為 `0.0f`。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @return 桌面中央局況顯示的世界座標。
     */
    fun roundInfoDisplayPlacement(controllerX: Int, controllerY: Int, controllerZ: Int): MahjongTileWallPlacement = MahjongTileWallPlacement(
        x = controllerX + BLOCK_CENTER,
        y = controllerY + TABLETOP_HEIGHT + ROUND_INFO_HEIGHT_ABOVE_TABLE,
        z = controllerZ + BLOCK_CENTER,
        yaw = 0.0f,
    )

    /**
     * 桌面局況面板的世界座標：桌面正中央，緊貼桌面。面板的各家方向由 renderer 依桌子朝向決定，`yaw` 固定為 0。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @return 面板的世界座標。
     */
    fun tableStatusPlacement(controllerX: Int, controllerY: Int, controllerZ: Int): MahjongTileWallPlacement = MahjongTileWallPlacement(
        x = controllerX + BLOCK_CENTER,
        y = controllerY + TABLETOP_HEIGHT,
        z = controllerZ + BLOCK_CENTER,
        yaw = 0.0f,
    )

    /**
     * 取得胡牌 showcase 的固定世界錨點：水平位置是 controller 所在桌面的幾何中心，高度落在桌面上緣。
     * 正式對局與 debug 虛擬桌共用這個入口，避免 stage 再以胡牌張或呼叫者座標作為中心而產生偏移。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @return 胡牌 showcase 舞台錨點的世界座標。
     */
    fun showcaseStagePlacement(controllerX: Int, controllerY: Int, controllerZ: Int): MahjongTileWallPlacement = MahjongTileWallPlacement(
        x = controllerX + BLOCK_CENTER,
        y = controllerY + TABLETOP_HEIGHT,
        z = controllerZ + BLOCK_CENTER,
        yaw = 0.0f,
    )

    /**
     * 依 controller 座標、桌子世界朝向與座位 index，算出這位玩家多選選牌確認面板某一個拼湊 instance
     * （`MahjongTileSelectionConfirmEntity`，見該類別 KDoc「多個 instance 拼湊」的設計）該擺放的世界
     * 座標——整組面板置中於這位玩家手牌正上方（沿排列方向與手牌同樣置中，深度沿用 [handEdgeOffset]），
     * 高度比手牌本身（[MahjongTileSize.height]）高出 [TILE_SELECTION_CONFIRM_GAP_ABOVE_HAND]，避免與手牌碰撞箱重疊。跟 [handPlacement] 同樣直接用座位 index 算局部側面，不經過莊家
     * 相對旋轉。
     *
     * [segmentIndex]（`0` 到 [TILE_SELECTION_CONFIRM_SEGMENT_COUNT] - 1）決定這個 instance 沿排列
     * 方向（本地 X 軸）偏離整組面板中心多遠，讓 [TILE_SELECTION_CONFIRM_SEGMENT_COUNT] 個小 instance
     * 並排起來仍能涵蓋完整面板寬度。
     *
     * @param controllerX 麻將桌 controller 的世界 X 座標。
     * @param controllerY 麻將桌 controller 的世界 Y 座標。
     * @param controllerZ 麻將桌 controller 的世界 Z 座標。
     * @param tableFacing 麻將桌的世界朝向。
     * @param seatLayout 本局完整玩家名單對應的標準座位布局。
     * @param tileLayout 該規則的桌面牌位配置，決定手牌的位置與高度。
     * @param seatIndex 玩家在固定座位順序中的 index。
     * @param segmentIndex 拼湊確認面板的零基底片段索引。
     * @return 確認面板片段的世界座標與 yaw。
     */
    fun tileSelectionConfirmPlacement(
        controllerX: Int,
        controllerY: Int,
        controllerZ: Int,
        tableFacing: MahjongTableFacing,
        seatLayout: MahjongTableSeatLayout,
        tileLayout: TableTileLayoutProfile,
        seatIndex: Int,
        segmentIndex: Int,
    ): MahjongTileWallPlacement {
        val physicalSide = seatLayout.sideOf(seatIndex)
        val local = TileTableVector(
            x = tileSelectionConfirmSegmentAlongOffset(segmentIndex),
            y = tileLayout.tileSize.height + TILE_SELECTION_CONFIRM_GAP_ABOVE_HAND,
            z = handEdgeOffset(tileLayout.tileSize),
        )
        val worldOffset = rotateForFacing(rotateForSide(local, physicalSide), tableFacing)
        return MahjongTileWallPlacement(
            x = controllerX + BLOCK_CENTER + worldOffset.x,
            y = controllerY + TABLETOP_HEIGHT + worldOffset.y,
            z = controllerZ + BLOCK_CENTER + worldOffset.z,
            yaw = (physicalSide.yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES),
        )
    }

    /**
     * 拼湊選牌確認面板的某個 `segmentIndex`（`0` 到 [TILE_SELECTION_CONFIRM_SEGMENT_COUNT] - 1）沿排列
     * 方向（本地 X 軸）偏離整組面板中心的距離，供 [tileSelectionConfirmPlacement] 換算世界座標，也供
     * `MahjongTileSelectionConfirmEntityRenderer` 比對目前實際文字寬度、決定各 instance 是否要回應
     * 右鍵——兩邊共用同一個公式，確保拼湊面板的實際位置跟渲染端判斷可點擊範圍時用的位置永遠一致。
     *
     * @param segmentIndex 拼湊面板片段的零基底索引。
     * @return 片段相對面板中心的局部 X 偏移。
     */
    fun tileSelectionConfirmSegmentAlongOffset(segmentIndex: Int): Double = (segmentIndex - (TILE_SELECTION_CONFIRM_SEGMENT_COUNT - 1) / 2.0) * TILE_SELECTION_CONFIRM_SEGMENT_SPACING

    /**
     * 將局部南側基準旋轉至指定側面。
     *
     * @param vector 局部座標向量。
     * @param side 目標桌面側邊。
     * @return 旋轉後的局部向量。
     */
    private fun rotateForSide(vector: TileTableVector, side: MahjongTableSide): TileTableVector = when (side) {
        MahjongTableSide.SOUTH -> vector
        MahjongTableSide.WEST -> TileTableVector(-vector.z, vector.y, vector.x)
        MahjongTableSide.NORTH -> TileTableVector(-vector.x, vector.y, -vector.z)
        MahjongTableSide.EAST -> TileTableVector(vector.z, vector.y, -vector.x)
    }

    /**
     * [rotateForSide] 的反向旋轉：把桌面座標轉回以指定側面為局部南側的座標。
     *
     * @param vector 桌面座標向量。
     * @param side 作為局部南側的桌面側邊。
     * @return 該側面的局部向量。
     */
    private fun rotateFromSide(vector: TileTableVector, side: MahjongTableSide): TileTableVector = when (side) {
        MahjongTableSide.SOUTH -> vector
        MahjongTableSide.WEST -> TileTableVector(vector.z, vector.y, -vector.x)
        MahjongTableSide.NORTH -> TileTableVector(-vector.x, vector.y, -vector.z)
        MahjongTableSide.EAST -> TileTableVector(-vector.z, vector.y, vector.x)
    }

    /**
     * 將朝北擺放桌子的局部向量旋轉至指定世界朝向。
     *
     * @param vector 局部座標向量。
     * @param facing 桌子的世界朝向。
     * @return 旋轉後的世界向量。
     */
    private fun rotateForFacing(vector: TileTableVector, facing: MahjongTableFacing): TileTableVector = when (facing) {
        MahjongTableFacing.NORTH -> vector
        MahjongTableFacing.EAST -> TileTableVector(-vector.z, vector.y, vector.x)
        MahjongTableFacing.SOUTH -> TileTableVector(-vector.x, vector.y, -vector.z)
        MahjongTableFacing.WEST -> TileTableVector(vector.z, vector.y, -vector.x)
    }

    /**
     * 座位正面朝向：該座位的手牌與直立副露牌使用的 yaw。
     *
     * @param tableFacing 桌子朝向。
     * @param seatLayout 本局玩家座位 index 對應的標準桌面布局。
     * @param seatIndex 座位 index。
     * @return 該座位面向桌子的 yaw。
     */
    fun seatYaw(tableFacing: MahjongTableFacing, seatLayout: MahjongTableSeatLayout, seatIndex: Int): Float = (seatLayout.sideOf(seatIndex).yaw + yawForFacing(tableFacing)).mod(FULL_YAW_DEGREES)

    /**
     * 取得世界朝向對應的基準 yaw，旋轉方向與 [rotateForFacing] 的向量旋轉一致。
     *
     * @param facing 桌子的世界朝向。
     * @return 世界朝向對應的基準 yaw。
     */
    private fun yawForFacing(facing: MahjongTableFacing): Float = when (facing) {
        MahjongTableFacing.NORTH -> 0.0f
        MahjongTableFacing.EAST -> 90.0f
        MahjongTableFacing.SOUTH -> 180.0f
        MahjongTableFacing.WEST -> 270.0f
    }

    /** 固定桌面幾何常數。 */
    private const val BLOCK_CENTER: Double = 0.5
    private const val TABLETOP_HEIGHT: Double = 1.0

    /**
     * 桌面中央局況顯示（[roundInfoDisplayPlacement]）懸浮高度，明顯高於牌牆／骰子等其他桌面機關的
     * 最高點，避免文字被擋住。
     */
    private const val ROUND_INFO_HEIGHT_ABOVE_TABLE: Double = 2.25

    /** 多選選牌確認面板底部高於立牌頂端的距離，見 [tileSelectionConfirmPlacement]。不隨牌的大小縮放。 */
    private const val TILE_SELECTION_CONFIRM_GAP_ABOVE_HAND: Double = 0.35

    /**
     * 多選選牌確認面板由幾個 `MahjongTileSelectionConfirmEntity` instance 拼湊而成，見該類別 KDoc。
     *
     * - 不是 `internal`，因為 presenter 與 renderer 位於另一個平台版本模組，需要直接引用同一個數值。
     * - 與 [TILE_SELECTION_CONFIRM_SEGMENT_SPACING] 相乘得出這組 instance 涵蓋的最大總寬度，
     *   接近 [MELD_AREA_CORNER_OFFSET] 的兩倍，也就是桌子沿排列方向的完整可用內框寬度。
     * - 這裡只決定 instance 位置與可點擊範圍的上限。實際可點擊範圍與背景寬度依渲染的文字內容決定，
     *   見 `MahjongTileSelectionConfirmEntity.isActive` KDoc。
     * - 取奇數，讓正中央剛好有一個 index（見 [tileSelectionConfirmSegmentAlongOffset]）。
     *   負責顯示的 instance 因此直接落在面板的幾何中心，不需要額外的置中平移。
     */
    const val TILE_SELECTION_CONFIRM_SEGMENT_COUNT: Int = 11

    /**
     * 拼湊面板相鄰兩個 instance 沿排列方向（本地 X 軸）的間距，見 [tileSelectionConfirmPlacement]
     * KDoc。**必須**與 `MahjongTileSelectionConfirmEntity.WIDTH` 一致，否則相鄰 instance 的碰撞箱之間
     * 會有沒被涵蓋的縫隙。非 `internal` 理由同 [TILE_SELECTION_CONFIRM_SEGMENT_COUNT]。
     */
    const val TILE_SELECTION_CONFIRM_SEGMENT_SPACING: Double = 0.3

    /**
     * 牌牆角落貼齊處縫隙相對 [MahjongTileSize.width] 的比例，遊戲內驗證後調整的觀感參數。
     * `internal` 而非 `private`：讓同模組的 `MahjongTileTableLayoutTest`
     * 能直接引用同一個數值驗證預期位移量，不需要在測試裡另外複製一份可能忘記同步的常數。
     */
    internal const val CORNER_GAP_RATIO: Double = 0.25

    /** 世界 yaw 進行最短路徑內插時使用的半圈角度。 */
    private const val FULL_YAW_DEGREES: Float = 360.0f

    /** 半圈的角度，用來把 yaw 換成弧度。 */
    private const val HALF_TURN_DEGREES: Double = 180.0

    /** 桌面可用內框的半寬：46×46 模型單位換算成 block 後的一半。 */
    internal const val TABLE_HALF_EXTENT: Double = 46.0 / 16.0 / 2.0

    /** [handEdgeOffset] 額外扣除的桌緣留白，遊戲內驗證後調整的觀感參數（初版手牌幾乎貼到桌緣）。不隨牌的大小縮放。 */
    internal const val HAND_EDGE_MARGIN: Double = 0.15

    /**
     * 手牌垂直於側面、離桌子中心的距離：46×46 模型單位可用內框半寬（換算 1.4375 block）扣除立牌厚度
     * 的一半，再扣掉 [HAND_EDGE_MARGIN] 讓手牌跟桌緣之間留一點空隙。仍比牌牆（`halfSpan` 約 0.98 block，
     * 17 墩時）更靠外，維持在牌牆與桌緣之間。
     *
     * @param size 牌的尺寸。
     * @return 手牌中心的局部 Z。
     */
    internal fun handEdgeOffset(size: MahjongTileSize): Double = TABLE_HALF_EXTENT - size.depth / 2.0 - HAND_EDGE_MARGIN

    /** 摸牌位跟立牌列尾端之間的縫隙相對 [MahjongTileSize.width] 的比例。 */
    internal const val DRAWN_TILE_GAP_RATIO: Double = 0.5

    /** 牌河主要區塊每排張數，超過往下一排堆疊。 */
    internal const val DISCARD_TILES_PER_ROW: Int = 6

    /** 走道上的牌與桌子中央保留區之間的距離（世界方塊）。 */
    private const val PASSING_LANE_CENTER_GAP: Double = 0.12

    /** 標準桌面以每面 17 墩的牌牆，決定短牌牆離桌心的最小距離及牌河的預留空間。 */
    internal const val STANDARD_WALL_STACKS_PER_SIDE: Int = 17

    /**
     * 這種大小的牌排成標準 17 墩牌牆時的半跨距。牌牆中心至少離桌心這麼遠，牌河也從這裡往桌心排，
     * 所以牌縮小時牌牆、牌河與中央區域一起以桌心為中心等比例縮小，牌牆四角仍然相接。
     *
     * @param size 牌的尺寸。
     * @return 半跨距。
     */
    private fun standardWallHalfSpan(size: MahjongTileSize): Double = STANDARD_WALL_STACKS_PER_SIDE / 2.0 * stackStep(size)

    /**
     * 牌河每個區塊的排數，也是牌牆還在時桌心與牌牆之間放得下的排數。放滿後改放角落區塊或往上疊，見 [localDiscardVector]。
     */
    internal const val DISCARD_SAFE_ROWS: Int = 3

    /** 牌河角落區塊每排張數。 */
    internal const val DISCARD_CORNER_TILES_PER_ROW: Int = 3

    /** 牌河主要區塊的張數。 */
    internal const val DISCARD_MAIN_BLOCK_TILES: Int = DISCARD_SAFE_ROWS * DISCARD_TILES_PER_ROW

    /** 有角落區塊時牌河每一層的張數，超過時往上疊。 */
    internal const val DISCARD_TILES_PER_LAYER: Int = DISCARD_MAIN_BLOCK_TILES + DISCARD_SAFE_ROWS * DISCARD_CORNER_TILES_PER_ROW

    /** 牌河主要區塊與角落區塊之間的間隔相對 [MahjongTileSize.width] 的比例，不含側身標記牌多佔的寬度。 */
    private const val DISCARD_CORNER_GAP_RATIO: Double = 0.5

    /** 標準大小的牌時，牌河與牌牆之間的留白，避免牌河貼到牌牆邊緣完全不留縫隙。 */
    private const val DISCARD_WALL_CLEARANCE_MARGIN: Double = 0.05

    /**
     * 牌河與牌牆之間的留白：[DISCARD_WALL_CLEARANCE_MARGIN] 依牌的大小等比例縮放。
     *
     * @param size 牌的尺寸。
     * @return 留白距離。
     */
    internal fun discardWallClearanceMargin(size: MahjongTileSize): Double = DISCARD_WALL_CLEARANCE_MARGIN * size.width / MahjongTileSize.BASE.width

    /**
     * 牌河第一排垂直於側面、離桌子中心的起始距離：可以離桌子中心最遠、又保證 [DISCARD_SAFE_ROWS] 排都不會撞進牌牆的位置。
     *
     * - 從同樣大小的牌排成標準牌牆時的中心扣掉留白與 [DISCARD_SAFE_ROWS] 排的間距。
     * - 牌牆內縮或斜擺而更靠近牌河時，再往桌心收 [discardRowInwardShift]。
     * - 超過 [DISCARD_SAFE_ROWS] 排的牌由 [localDiscardVector] 放到角落區塊或往上疊，排的位置相同。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 第一排牌中心的局部 Z。
     */
    internal fun discardRowBaseOffset(tileLayout: TableTileLayoutProfile): Double = discardRowBaseOffset(tileLayout, usesCorner = discardCornerFits(tileLayout))

    /**
     * 指定要不要使用角落區塊時的第一排起始距離，見 [discardRowBaseOffset]。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param usesCorner 是否使用角落區塊。
     * @return 第一排牌中心的局部 Z。
     */
    private fun discardRowBaseOffset(tileLayout: TableTileLayoutProfile, usesCorner: Boolean): Double = standardDiscardRowBaseOffset(tileLayout.tileSize) - discardRowInwardShift(tileLayout, usesCorner)

    /**
     * 牌河放不放得下角落區塊：角落區塊不碰到右手邊的牌牆，三排為它往桌心收之後相鄰兩家也不碰在一起。
     *
     * 只取決於配置，同一張桌子從頭到尾都一樣。放不下時第一排的位置只看主要區塊，放滿主要區塊後直接往上疊。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 放得下時為 true。
     */
    internal fun discardCornerFits(tileLayout: TableTileLayoutProfile): Boolean {
        val padding = tileLayout.tileSize.padding
        return discardRowCenterGap(tileLayout, usesCorner = true) >= padding && discardCornerWallGap(tileLayout) >= padding
    }

    /**
     * 牌河每一層的張數，放滿後往上疊。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 角落放得下時為 [DISCARD_TILES_PER_LAYER]，否則為 [DISCARD_MAIN_BLOCK_TILES]。
     */
    private fun discardTilesPerLayer(tileLayout: TableTileLayoutProfile): Int = if (discardCornerFits(tileLayout)) DISCARD_TILES_PER_LAYER else DISCARD_MAIN_BLOCK_TILES

    /**
     * 標準牌牆時牌河第一排的起始距離，見 [discardRowBaseOffset]。
     *
     * @param size 牌的尺寸。
     * @return 第一排牌中心的局部 Z。
     */
    private fun standardDiscardRowBaseOffset(size: MahjongTileSize): Double = standardWallHalfSpan(size) - discardWallClearanceMargin(size) - DISCARD_SAFE_ROWS * (size.height + size.padding)

    /**
     * 牌牆內縮或斜擺後，整齊排列的牌河要往桌心收多少，才與標準 17 墩牌牆靠桌心那條邊保持 [discardWallClearanceMargin]。
     *
     * 以最外面一排靠桌緣那條邊的兩端計算。斜擺的牌牆離桌心的距離沿牌牆方向改變，取較靠近的那一端。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param usesCorner 是否使用角落區塊。使用時最外面一排的右端是角落區塊的右緣。
     * @return 往桌心收的距離。牌牆沒有更靠近牌河時為 `0`。
     */
    private fun discardRowInwardShift(tileLayout: TableTileLayoutProfile, usesCorner: Boolean): Double {
        val size = tileLayout.tileSize
        val radians = wallYawOffset(tileLayout) * PI / HALF_TURN_DEGREES
        val outerEdge = standardDiscardRowBaseOffset(size) + (DISCARD_SAFE_ROWS - 1) * (size.height + size.padding) + size.height / 2.0
        val limit = wallInnerLine(STANDARD_WALL_STACKS_PER_SIDE, tileLayout) - discardWallClearanceMargin(size)
        // 牌河邊上一點在內側線法線上的投影不能超過 limit；往桌心收 d 時投影減少 d·cos。
        val rightEnd = if (usesCorner) discardCornerBlockRight(size) else discardRowHalfWidth(size)
        val needed = listOf(-discardRowHalfWidth(size), rightEnd).maxOf { x -> (-sin(radians) * x + cos(radians) * outerEdge - limit) / cos(radians) }
        return needed.coerceAtLeast(0.0)
    }

    /**
     * 一排牌河沿排列方向的半寬，含一張側身標記牌多佔的寬度。
     *
     * @param size 牌的尺寸。
     * @return 半寬。
     */
    private fun discardRowHalfWidth(size: MahjongTileSize): Double = DISCARD_TILES_PER_ROW / 2.0 * stackStep(size) - size.padding / 2.0 + sidewaysExtraWidth(size)

    /**
     * 側身牌沿排列方向比直立牌多佔的寬度。
     *
     * @param size 牌的尺寸。
     * @return 多佔的寬度。
     */
    private fun sidewaysExtraWidth(size: MahjongTileSize): Double = size.height - size.width

    /**
     * 牌河角落區塊的左緣。不論主要區塊有沒有側身標記牌都預留它多佔的寬度，再隔 [DISCARD_CORNER_GAP_RATIO]，角落區塊不會因此移動。
     *
     * @param size 牌的尺寸。
     * @return 左緣的局部 X。
     */
    private fun discardCornerBlockLeft(size: MahjongTileSize): Double = discardRowHalfWidth(size) + size.width * DISCARD_CORNER_GAP_RATIO

    /**
     * 牌河角落區塊的右緣，含一張側身標記牌多佔的寬度。
     *
     * @param size 牌的尺寸。
     * @return 右緣的局部 X。
     */
    private fun discardCornerBlockRight(size: MahjongTileSize): Double = discardCornerBlockLeft(size) + DISCARD_CORNER_TILES_PER_ROW * stackStep(size) - size.padding + sidewaysExtraWidth(size)

    /**
     * 牌河角落區塊與右手邊那面標準 17 墩牌牆靠桌心那條邊還隔多遠。
     *
     * 右手邊的牌牆與自己的牌牆形狀相同、轉了四分之一圈：角落區塊的右緣對應離桌心的距離，往桌心的方向對應沿牌牆的方向。
     * 斜擺的牌牆取較靠近的那一端。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 剩下的距離，小於 [MahjongTileSize.padding] 時角落區塊會碰到牌牆。
     */
    internal fun discardCornerWallGap(tileLayout: TableTileLayoutProfile): Double {
        val size = tileLayout.tileSize
        val radians = wallYawOffset(tileLayout) * PI / HALF_TURN_DEGREES
        val innerEdge = discardRowBaseOffset(tileLayout, usesCorner = true) - size.height / 2.0
        val outerEdge = innerEdge + DISCARD_SAFE_ROWS * (size.height + size.padding) - size.padding
        val reach = listOf(innerEdge, outerEdge).maxOf { z -> sin(radians) * z + cos(radians) * discardCornerBlockRight(size) }
        return wallInnerLine(STANDARD_WALL_STACKS_PER_SIDE, tileLayout) - reach
    }

    /**
     * 整齊排列的牌河往桌心收之後，相鄰兩家的牌河在桌心那一角還隔多遠：一家第一排靠桌心的邊，減去隔壁那一家一排牌河的半寬。
     *
     * 側身標記牌只讓一排往玩家右手邊變寬，在桌心那一角相遇的是一家的右端與隔壁那一家的左端，所以以直立牌的半寬計算。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @return 剩下的距離，小於 [MahjongTileSize.padding] 時相鄰兩家的牌河會碰在一起。
     */
    internal fun discardRowCenterGap(tileLayout: TableTileLayoutProfile): Double = discardRowCenterGap(tileLayout, usesCorner = discardCornerFits(tileLayout))

    /**
     * 指定要不要使用角落區塊時，相鄰兩家的牌河在桌心那一角還隔多遠，見 [discardRowCenterGap]。
     *
     * @param tileLayout 該規則的桌面牌位配置。
     * @param usesCorner 是否使用角落區塊。
     * @return 剩下的距離。
     */
    private fun discardRowCenterGap(tileLayout: TableTileLayoutProfile, usesCorner: Boolean): Double {
        val size = tileLayout.tileSize
        val uprightHalfRow = DISCARD_TILES_PER_ROW / 2.0 * stackStep(size) - size.padding / 2.0
        return discardRowBaseOffset(tileLayout, usesCorner) - size.height / 2.0 - uprightHalfRow
    }

    /** [MELD_AREA_CORNER_OFFSET] 額外扣除的桌緣留白，理由同 [HAND_EDGE_MARGIN]。不隨牌的大小縮放。 */
    internal const val MELD_AREA_CORNER_MARGIN: Double = 0.05

    /**
     * 副露區沿排列方向（局部 X 軸）的固定桌角邊界線。
     *
     * - 這是第一組（最早宣告）副露最右側那張牌外緣貼齊的線，不是那張牌的中心點。
     *   中心點依牌的實際朝向（直立或側身）由呼叫端以 [meldPlacement] 的 `alongOffsetFromCorner` 換算。
     * - 邊界固定在桌子實際邊界的角落，用與 [handEdgeOffset] 相同的 46×46 模型單位可用內框半寬換算，
     *   再扣除 [MELD_AREA_CORNER_MARGIN] 留白。
     * - 邊界不隨手牌張數或副露組數變動。若跟著變動，手牌隨副露成立縮小時邊界會往外退，
     *   副露可能撐出桌面，甚至超出牌區清理的搜尋半徑，在遊戲結束後留下沒有回收的 entity。
     * - 後續每組副露都往這條線的左側（玩家自己手牌方向）排開，只往桌子內側延伸。
     */
    internal const val MELD_AREA_CORNER_OFFSET: Double =
        46.0 / 16.0 / 2.0 - MELD_AREA_CORNER_MARGIN

    /**
     * 副露區垂直於排列方向（局部 Z 軸）、靠近桌緣那一側的固定外緣邊界線——直接沿用跟
     * [MELD_AREA_CORNER_OFFSET] 相同的「46×46 模型單位可用內框半寬扣 [MELD_AREA_CORNER_MARGIN]」桌子
     * 實際邊界公式（兩個方向的留白刻意用同一個較小的邊界留白，不是 [HAND_EDGE_MARGIN] 那個手牌專用、
     * 為了視覺退縮特地調大的留白值），讓錨點那張牌在角落的兩側外緣（沿排列方向與垂直排列方向）都貼齊
     * 桌子實際邊界，不是跟手牌列共用同一條線——手牌是立牌、副露是躺平的牌，兩者外觀尺寸與貼齊基準本來
     * 就不同，因此副露與手牌列使用不同邊界線。直立與側身兩種
     * 朝向的牌，外觀垂直於排列方向的寬度不同（分別是 [MahjongTileSize.height] 與
     * [MahjongTileSize.width]），[meldPlacement] 依朝向各自從這條邊界線往桌子中心扣除半寬
     * 換算中心點，確保兩種朝向的牌外緣都對齊同一條線，不會其中一種突出或內縮。
     */
    internal const val MELD_NEAR_EDGE_LINE: Double = 46.0 / 16.0 / 2.0 - MELD_AREA_CORNER_MARGIN

    /**
     * 相鄰兩組副露之間額外跳過的世界距離相對 [MahjongTileSize.width] 的比例——只需要
     * 看得出分組的小縫隙，不是一整張牌的寬度。[MahjongPlayerAreaLayout] 逐格擺放時使用此比例。
     */
    const val MELD_GROUP_GAP_RATIO: Double = 0.3

    /**
     * 相鄰兩組副露之間額外跳過的世界距離，見 [MELD_GROUP_GAP_RATIO]。
     *
     * @param size 牌的尺寸。
     * @return 間距。
     */
    fun meldGroupGap(size: MahjongTileSize): Double = size.width * MELD_GROUP_GAP_RATIO

    /**
     * 加槓補上的第 4 張牌，垂直於排列方向（往桌子中心）額外推的距離：側身牌在這個方向的寬度（[MahjongTileSize.width]）
     * 加一層 [MahjongTileSize.padding] 縫隙，讓兩張側身牌前後相鄰、不重疊。
     *
     * @param size 牌的尺寸。
     * @return 往桌子中心推的距離。
     */
    fun addedKanDepthOffset(size: MahjongTileSize): Double = size.width + size.padding

    /** 上家鳴取（吃唯一合法來源）的側身牌組內格位：固定最左。 */
    const val SIDEWAYS_SLOT_LEFT: Int = 0

    /**
     * 對家鳴取的側身牌組內格位：固定 `1`（碰／槓皆同，四張時是偏左第二張，不是幾何正中央）。
     */
    const val SIDEWAYS_SLOT_ACROSS: Int = 1

    /**
     * 手牌／摸牌位讓開角落區時，額外多留的縫隙——避免 [fitHandShift] 算出來的偏移
     * 只是讓兩者剛好貼齊、外觀上完全不留空隙。跟 [meldGroupGap] 同一數量級但不共用同一個值，
     * 因為這裡是手牌區跟角落區兩個不同區域之間的縫隙，不是同一副露內部的組間縫隙，兩者觀感上不必然要一致。
     *
     * @param size 牌的尺寸。
     * @return 縫隙寬度。
     */
    internal fun handCornerGap(size: MahjongTileSize): Double = size.width * HAND_CORNER_GAP_RATIO

    /** [handCornerGap] 相對 [MahjongTileSize.width] 的比例。 */
    private const val HAND_CORNER_GAP_RATIO: Double = 0.2

    /** 標準大小的牌時，桌子中央留給桌面局況的正方形邊長（世界方塊）。交給其他玩家的牌從外圍繞過，不進到這個範圍。 */
    internal const val TABLE_CENTER_RESERVED_SIZE: Double = 0.57

    /** 標準大小的牌時，桌面局況中央方塊的邊長（世界方塊），顯示局名與剩餘張數。 */
    internal const val TABLE_CENTER_BLOCK_SIZE: Double = 0.3

    /**
     * 散放牌河要避開的桌心正方形從中心到每一邊的距離，依牌的大小等比例縮放，再加一道縫隙。
     *
     * @param standardSize 標準大小的牌時的正方形邊長。
     * @param size 牌的尺寸。
     * @return 距離。
     */
    private fun panelReach(standardSize: Double, size: MahjongTileSize): Double = standardSize / 2.0 * size.width / MahjongTileSize.BASE.width + size.padding

    /** 標準大小的牌時，桌心留給擲骰、散放牌河不放牌的半徑。 */
    private const val SCATTER_DICE_CLEARANCE: Double = 0.2

    /**
     * 桌心留給擲骰、散放牌河不放牌的半徑：[SCATTER_DICE_CLEARANCE] 依牌的大小等比例縮放，與牌河範圍一起縮小。
     * 骰子在擲骰演出結束後就移除，不會與牌河同時在桌上。
     *
     * @param size 牌的尺寸。
     * @return 半徑。
     */
    internal fun scatterDiceClearance(size: MahjongTileSize): Double = SCATTER_DICE_CLEARANCE * size.width / MahjongTileSize.BASE.width

    /**
     * 牌牆與手牌之間的副露列，與推倒後的手牌之間保留的縫隙。
     *
     * @param size 牌的尺寸。
     * @return 縫隙寬度。
     */
    internal fun frontMeldGap(size: MahjongTileSize): Double = size.width * FRONT_MELD_GAP_RATIO

    /** [frontMeldGap] 相對 [MahjongTileSize.width] 的比例。 */
    private const val FRONT_MELD_GAP_RATIO: Double = 0.05

    /**
     * 相鄰兩墩（或相鄰兩張並排的牌）中心之間的距離。
     *
     * @param size 牌的尺寸。
     * @return 牌寬加一層縫隙。
     */
    internal fun stackStep(size: MahjongTileSize): Double = size.width + size.padding
}

/**
 * 沿一個方向的範圍。
 *
 * @property left 較小的一端。
 * @property right 較大的一端。
 */
internal data class RowSpan(val left: Double, val right: Double)
