package com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropDimensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
/**
 * 物件旋轉後的保守占用盒。Y 是物件底部，水平位置是中心。
 *
 * @property minX 左側邊界。
 * @property maxX 右側邊界。
 * @property minY 底部高度。
 * @property maxY 頂部高度。
 * @property minZ 前側邊界。
 * @property maxZ 後側邊界。
 */
data class TablePropBounds(
    val minX: Double,
    val maxX: Double,
    val minY: Double,
    val maxY: Double,
    val minZ: Double,
    val maxZ: Double,
) {
    /**
     * 檢查實體範圍是否重疊。上下或左右恰好相接不算重疊。
     *
     * @param other 要比較的占用盒。
     * @return 三個方向皆有實際重疊時為 true。
     */
    fun overlaps(other: TablePropBounds): Boolean = minX < other.maxX - EPSILON &&
        maxX > other.minX + EPSILON &&
        minY < other.maxY - EPSILON &&
        maxY > other.minY + EPSILON &&
        minZ < other.maxZ - EPSILON &&
        maxZ > other.minZ + EPSILON

    /**
     * 水平方向各邊外擴指定留白，用來檢查兩個物件之間是否保有最小間距。
     *
     * @param margin 每一邊外擴的距離。
     * @return 外擴後的占用盒。垂直範圍不變。
     */
    fun expandedHorizontally(margin: Double): TablePropBounds = copy(
        minX = minX - margin,
        maxX = maxX + margin,
        minZ = minZ - margin,
        maxZ = maxZ + margin,
    )

    companion object {
        /** 用來吸收直角旋轉與上下堆疊浮點誤差的容差。 */
        private const val EPSILON = 1.0e-9

        /**
         * 由實際尺寸及朝向建立占用盒，不能只檢查物件中心點。
         *
         * @param target 物件落點。
         * @param dimensions 未旋轉前的實際尺寸。
         * @return 旋轉後的水平包圍盒與實際垂直範圍。
         */
        fun of(target: TablePropTarget, dimensions: TablePropDimensions): TablePropBounds = of(target.x, target.y, target.z, target.yaw, dimensions)

        /**
         * 由位置、朝向與實際尺寸建立占用盒。
         *
         * @param x 水平中心 X。
         * @param y 底部高度。
         * @param z 水平中心 Z。
         * @param yaw 水平朝向（度）。
         * @param dimensions 未旋轉前的實際尺寸。
         * @return 旋轉後的水平包圍盒與實際垂直範圍。
         */
        fun of(x: Double, y: Double, z: Double, yaw: Float, dimensions: TablePropDimensions): TablePropBounds {
            val radians = yaw.toDouble() * PI / 180.0
            val halfX = (abs(cos(radians)) * dimensions.width + abs(sin(radians)) * dimensions.depth) / 2
            val halfZ = (abs(sin(radians)) * dimensions.width + abs(cos(radians)) * dimensions.depth) / 2
            return TablePropBounds(x - halfX, x + halfX, y, y + dimensions.height, z - halfZ, z + halfZ)
        }
    }
}
