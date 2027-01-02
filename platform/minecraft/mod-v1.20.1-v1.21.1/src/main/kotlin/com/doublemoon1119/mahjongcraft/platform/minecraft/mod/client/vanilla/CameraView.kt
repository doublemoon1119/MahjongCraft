package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.Camera
import net.minecraft.client.renderer.entity.EntityRenderDispatcher
import net.minecraft.world.phys.Vec3
import org.joml.Vector3fc

/** 鏡頭在世界中的位置。 */
val Camera.eye: Vec3 get() = position

/** 鏡頭的水平角度。 */
val Camera.horizontalAngle: Float get() = yRot

/** 鏡頭的垂直角度。 */
val Camera.verticalAngle: Float get() = xRot

/** 鏡頭朝向的單位向量。 */
val Camera.lookDirection: Vector3fc get() = lookVector

/** 這一幀畫世界使用的鏡頭位置。 */
val EntityRenderDispatcher.cameraPosition: Vec3 get() = camera.position

/** 畫世界使用的鏡頭。 */
internal val EntityRenderDispatcher.worldCamera: Camera get() = camera
