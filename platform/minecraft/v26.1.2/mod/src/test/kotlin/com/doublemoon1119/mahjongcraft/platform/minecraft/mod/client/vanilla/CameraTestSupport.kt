package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import net.minecraft.client.Camera
import org.joml.Vector3fc

/** 鏡頭的上方。 */
val Camera.upDirection: Vector3fc get() = upVector()
