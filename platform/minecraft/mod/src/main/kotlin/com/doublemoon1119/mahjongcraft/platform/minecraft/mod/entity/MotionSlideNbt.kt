package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlideCorner
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag

/** [MotionSlide] 與 NBT 的轉換，世界存檔與同步資料共用。沒有路線時是空的 [CompoundTag]。 */
internal object MotionSlideNbt {
    /** 轉折點清單的 key。 */
    private const val NBT_KEY_CORNERS = "Corners"

    /** 轉折點 X 偏移的 key。 */
    private const val NBT_KEY_OFFSET_X = "X"

    /** 轉折點 Z 偏移的 key。 */
    private const val NBT_KEY_OFFSET_Z = "Z"

    /** 轉折點朝向角差的 key。 */
    private const val NBT_KEY_YAW_OFFSET = "Yaw"

    /** 圓角半徑的 key。 */
    private const val NBT_KEY_CORNER_RADIUS = "CornerRadius"

    /**
     * 將路線寫成 NBT。
     *
     * @param slide 平移的路線。沒有時為 null。
     * @return 路線的 NBT。
     */
    fun write(slide: MotionSlide?): CompoundTag {
        val nbt = CompoundTag()
        if (slide == null) return nbt
        val corners = ListTag()
        slide.corners.forEach { corner ->
            val cornerNbt = CompoundTag()
            cornerNbt.putDouble(NBT_KEY_OFFSET_X, corner.offsetX)
            cornerNbt.putDouble(NBT_KEY_OFFSET_Z, corner.offsetZ)
            cornerNbt.putFloat(NBT_KEY_YAW_OFFSET, corner.yawOffsetDegrees)
            corners.add(cornerNbt)
        }
        nbt.put(NBT_KEY_CORNERS, corners)
        nbt.putDouble(NBT_KEY_CORNER_RADIUS, slide.cornerRadius)
        return nbt
    }

    /**
     * 從 NBT 還原路線。NBT 沒有圓角半徑時使用 [MotionSlide.DEFAULT_CORNER_RADIUS]。
     *
     * @param nbt [write] 寫出的 NBT。
     * @return 平移的路線。沒有路線時為 null。
     */
    fun read(nbt: CompoundTag): MotionSlide? {
        if (!nbt.contains(NBT_KEY_CORNERS, Tag.TAG_LIST.toInt())) return null
        val corners = nbt.getList(NBT_KEY_CORNERS, Tag.TAG_COMPOUND.toInt())
        return MotionSlide(
            corners = corners.indices.map { index ->
                val corner = corners.getCompound(index)
                MotionSlideCorner(corner.getDouble(NBT_KEY_OFFSET_X), corner.getDouble(NBT_KEY_OFFSET_Z), corner.getFloat(NBT_KEY_YAW_OFFSET))
            },
            cornerRadius = if (nbt.contains(NBT_KEY_CORNER_RADIUS)) nbt.getDouble(NBT_KEY_CORNER_RADIUS) else MotionSlide.DEFAULT_CORNER_RADIUS,
        )
    }
}
