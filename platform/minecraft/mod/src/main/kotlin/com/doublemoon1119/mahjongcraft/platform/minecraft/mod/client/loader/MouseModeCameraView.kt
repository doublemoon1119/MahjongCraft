package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot

/**
 * 滑鼠模式這一幀看著牌桌的鏡頭，讓面板可以固定在畫面上。
 *
 * @property shot 鏡頭的位置、方向與視野。
 * @property aspect 畫面寬度除以高度。
 * @property progress 離開玩家的視角多少，0 為完全是玩家的視角，1 為完全是牌桌的鏡頭。
 */
data class MouseModeCameraView(val shot: CameraShot, val aspect: Double, val progress: Double)
