package com.doublemoon1119.mahjongcraft.example.minecraft.mod.character

import net.minecraft.core.Rotations
import net.minecraft.nbt.ByteTag
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.FloatTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 借用中的原生存檔保存原始姿態，而不是暫時揮手或停用重力的狀態。 */
class ExampleActorPoseTest {
    /** 還原用資料覆蓋目前姿態，但不覆蓋擁有者或其他原生欄位。 */
    @Test
    fun `saved pose uses original angles and gravity without replacing other entity data`() {
        val original = ExampleActorPose(
            head = Rotations(
                4f,
                8f,
                0f,
            ),
            body = Rotations(
                0f,
                0f,
                0f,
            ),
            rightArm = Rotations(
                -10f,
                0f,
                0f,
            ),
            leftArm = Rotations(
                -10f,
                0f,
                0f,
            ),
            rightLeg = Rotations(
                0f,
                0f,
                0f,
            ),
            leftLeg = Rotations(
                0f,
                0f,
                0f,
            ),
            noGravity = false,
        )
        val nbt = CompoundTag().apply {
            putString("CustomName", "Named actor")
            putBoolean("NoGravity", true)
        }
        original.writeOriginal(nbt)
        val pose = assertIs<CompoundTag>(nbt.get("Pose"))
        assertEquals(floats(4f, 8f, 0f), pose.get("Head"))
        assertEquals(floats(-10f, 0f, 0f), pose.get("RightArm"))
        assertEquals(floats(0f, 0f, 0f), pose.get("RightLeg"))
        assertEquals(ByteTag.valueOf(false), nbt.get("NoGravity"))
        assertEquals(StringTag.valueOf("Named actor"), nbt.get("CustomName"))
    }

    /** 原版保存一組旋轉角度的格式：三個浮點數的清單。 */
    private fun floats(vararg values: Float): ListTag = ListTag().apply { values.forEach { add(FloatTag.valueOf(it)) } }
}
