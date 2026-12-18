package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 從一個座位看出去，牌牆在這一局剩下的時間裡可能佔到的範圍。由 [MahjongTableWallClearance.forSeat] 建立。
 *
 * @property longestSideStacks 牌牆最長一面的墩數。
 * @property footprints 牌牆每張牌可能佔到的範圍，以這個座位的方向表示。
 */
class MahjongSeatWallClearance internal constructor(
    val longestSideStacks: Int,
    internal val footprints: List<SeatWallFootprint>,
)

/**
 * 一張平放的牌在座位局部座標中佔用的矩形，可以斜放，例如斜擺的牌牆。
 *
 * 矩形自己的寬度方向在局部座標中是 ([cos], [sin])，深度方向是 (-[sin], [cos])。
 *
 * @property x 中心 X，往玩家右手邊為正。
 * @property z 中心 Z，往玩家那一側為正。
 * @property halfWidth 寬度方向的一半。
 * @property halfDepth 深度方向的一半。
 * @property cos 寬度方向與局部 X 軸夾角的餘弦。
 * @property sin 寬度方向與局部 X 軸夾角的正弦，往局部 Z 正向轉為正。
 */
internal data class SeatWallFootprint(
    val x: Double,
    val z: Double,
    val halfWidth: Double,
    val halfDepth: Double,
    val cos: Double = 1.0,
    val sin: Double = 0.0,
) {
    /** 四個角的局部座標，建立時算好。排一張牌要和整面牌牆逐一比較，每次重算會佔掉大部分時間。 */
    private val cornerPoints: List<Point> = cornersOf(halfWidth, halfDepth)

    /** 外接的軸對齊範圍：最左的局部 X。 */
    private val boundsMinX: Double = cornerPoints.minOf { it.x }

    /** 外接的軸對齊範圍：最右的局部 X。 */
    private val boundsMaxX: Double = cornerPoints.maxOf { it.x }

    /** 外接的軸對齊範圍：最靠近桌心的局部 Z。 */
    private val boundsMinZ: Double = cornerPoints.minOf { it.z }

    /** 外接的軸對齊範圍：最靠近玩家的局部 Z。 */
    private val boundsMaxZ: Double = cornerPoints.maxOf { it.z }

    /** 四個角的局部座標。 */
    fun corners(): List<Point> = cornerPoints

    /** 最靠近玩家那一側的局部 Z。 */
    fun maxZ(): Double = boundsMaxZ

    /** 最靠近桌心那一側的局部 Z。 */
    fun minZ(): Double = boundsMinZ

    /**
     * 這張牌外擴 [gap] 後（四角變圓）在 Z 範圍 [nearZ]..[farZ] 之內佔到的 X 範圍，以真實距離計算：斜放的牌邊不會比 [gap]
     * 更靠近這條帶狀範圍裡的任何一點。
     *
     * @param nearZ 帶狀範圍離桌心較近的邊界。
     * @param farZ 帶狀範圍離桌心較遠的邊界。
     * @param gap 要保留的距離。
     * @return 最左與最右的 X。外擴後碰不到這個範圍時為 null。
     */
    fun xRangeWithin(nearZ: Double, farZ: Double, gap: Double): Pair<Double, Double>? {
        // 外擴的圓角矩形 = 加寬的矩形 ∪ 加深的矩形 ∪ 四個角的圓，各自都是凸形，可以分別求範圍再合併。
        val ranges = listOfNotNull(
            clipXRange(cornersOf(halfWidth + gap, halfDepth), nearZ, farZ),
            clipXRange(cornersOf(halfWidth, halfDepth + gap), nearZ, farZ),
        ) + corners().mapNotNull { corner -> circleXRange(corner, gap, nearZ, farZ) }
        if (ranges.isEmpty()) return null
        return ranges.minOf { it.first } to ranges.maxOf { it.second }
    }

    /**
     * 是否與一張沿局部座標軸擺放的牌重疊，邊緣剛好相接不算。
     *
     * @param centerX 那張牌中心的局部 X。
     * @param centerZ 那張牌中心的局部 Z。
     * @param halfX 那張牌沿局部 X 的一半寬度。
     * @param halfZ 那張牌沿局部 Z 的一半深度。
     * @return 重疊時為 true。
     */
    fun overlapsAxisAligned(centerX: Double, centerZ: Double, halfX: Double, halfZ: Double): Boolean {
        if (!boundsOverlap(minX = centerX - halfX, maxX = centerX + halfX, minZ = centerZ - halfZ, maxZ = centerZ + halfZ)) return false
        return overlapsConvex(
            polygon = listOf(
                Point(centerX - halfX, centerZ - halfZ),
                Point(centerX + halfX, centerZ - halfZ),
                Point(centerX + halfX, centerZ + halfZ),
                Point(centerX - halfX, centerZ + halfZ),
            ),
        )
    }

    /**
     * 是否與一個凸多邊形重疊，邊緣剛好相接不算。例如散放牌河裡斜放的一張牌。
     *
     * @param polygon 依序排列的頂點，局部座標。
     * @return 重疊時為 true。
     */
    fun overlapsConvex(polygon: List<Point>): Boolean {
        val outside = !boundsOverlap(
            minX = polygon.minOf { it.x },
            maxX = polygon.maxOf { it.x },
            minZ = polygon.minOf { it.z },
            maxZ = polygon.maxOf { it.z },
        )
        if (outside) return false
        val edgeNormals = polygon.indices.map { index ->
            val from = polygon[index]
            val to = polygon[(index + 1) % polygon.size]
            Point(from.z - to.z, to.x - from.x)
        }
        val axes = listOf(Point(cos, sin), Point(-sin, cos)) + edgeNormals
        return axes.all { axis -> projectionsOverlap(cornerPoints, polygon, axis) }
    }

    /** 外接範圍是否與另一個軸對齊範圍重疊，邊緣剛好相接不算。不重疊時兩者一定不重疊。 */
    private fun boundsOverlap(minX: Double, maxX: Double, minZ: Double, maxZ: Double): Boolean = boundsMinX < maxX - EPSILON && minX < boundsMaxX - EPSILON && boundsMinZ < maxZ - EPSILON && minZ < boundsMaxZ - EPSILON

    /** 以這張牌自己的方向展開，四個角的局部座標。 */
    private fun cornersOf(alongWidth: Double, alongDepth: Double): List<Point> = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { (w, d) ->
        Point(
            x = x + w * alongWidth * cos - d * alongDepth * sin,
            z = z + w * alongWidth * sin + d * alongDepth * cos,
        )
    }

    /** 局部座標的一個點。 */
    data class Point(val x: Double, val z: Double)

    private companion object {
        /** 浮點誤差容忍值，剛好相接的兩張牌不算重疊。 */
        const val EPSILON = 1e-9

        /**
         * 凸多邊形切到 Z 範圍內後的 X 範圍。
         *
         * @param polygon 依序排列的頂點。
         * @param nearZ Z 範圍離桌心較近的邊界。
         * @param farZ Z 範圍離桌心較遠的邊界。
         * @return 最左與最右的 X。不相交時為 null。
         */
        fun clipXRange(polygon: List<Point>, nearZ: Double, farZ: Double): Pair<Double, Double>? {
            val clipped = clip(clip(polygon) { it.z - nearZ }) { farZ - it.z }
            if (clipped.isEmpty()) return null
            return clipped.minOf { it.x } to clipped.maxOf { it.x }
        }

        /**
         * 保留 [inside] 不小於 0 那一側的多邊形。
         *
         * @param polygon 依序排列的頂點。
         * @param inside 點在保留那一側時不小於 0，數值與到界線的距離成正比。
         */
        fun clip(polygon: List<Point>, inside: (Point) -> Double): List<Point> {
            if (polygon.isEmpty()) return polygon
            return polygon.indices.flatMap { index ->
                val from = polygon[index]
                val to = polygon[(index + 1) % polygon.size]
                val fromSide = inside(from)
                val toSide = inside(to)
                buildList {
                    if (fromSide >= 0.0) add(from)
                    if ((fromSide < 0.0) != (toSide < 0.0)) {
                        val t = fromSide / (fromSide - toSide)
                        add(Point(from.x + (to.x - from.x) * t, from.z + (to.z - from.z) * t))
                    }
                }
            }
        }

        /** 圓在 Z 範圍內佔到的 X 範圍。不相交時為 null。 */
        fun circleXRange(center: Point, radius: Double, nearZ: Double, farZ: Double): Pair<Double, Double>? {
            val distance = when {
                center.z < nearZ -> nearZ - center.z
                center.z > farZ -> center.z - farZ
                else -> 0.0
            }
            if (distance > radius) return null
            val half = sqrt(radius * radius - distance * distance)
            return center.x - half to center.x + half
        }

        /** 兩組點投影到 [axis] 上的範圍是否重疊。 */
        fun projectionsOverlap(first: List<Point>, second: List<Point>, axis: Point): Boolean {
            val a = first.map { it.x * axis.x + it.z * axis.z }
            val b = second.map { it.x * axis.x + it.z * axis.z }
            val length = sqrt(axis.x * axis.x + axis.z * axis.z)
            return a.min() < b.max() - EPSILON * length && b.min() < a.max() - EPSILON * length
        }
    }
}

/**
 * 依牌相對座位的 yaw 建立佔用範圍。
 *
 * @param x 中心的局部 X。
 * @param z 中心的局部 Z。
 * @param relativeYawRadians 牌相對座位方向的 yaw，以弧度表示。
 * @param width 牌寬。
 * @param depth 牌平放時的深度。
 * @return 佔用範圍。
 */
internal fun seatFootprintOf(x: Double, z: Double, relativeYawRadians: Double, width: Double, depth: Double): SeatWallFootprint {
    val cos = kotlin.math.cos(relativeYawRadians).snapToAxis()
    val sin = kotlin.math.sin(relativeYawRadians).snapToAxis()
    return SeatWallFootprint(x = x, z = z, halfWidth = width / 2.0, halfDepth = depth / 2.0, cos = cos, sin = sin)
}

/** 90 度倍數的角度算出的三角函數消掉浮點誤差，沿軸擺放的牌維持完全沿軸。 */
private fun Double.snapToAxis(): Double = when {
    abs(this) < AXIS_SNAP -> 0.0
    abs(this - 1.0) < AXIS_SNAP -> 1.0
    abs(this + 1.0) < AXIS_SNAP -> -1.0
    else -> this
}

/** 視為剛好在座標軸上的誤差範圍。 */
private const val AXIS_SNAP = 1e-12
