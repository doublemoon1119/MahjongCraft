package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/**
 * 擷取請求預期畫世界時用的鏡頭。
 *
 * @property entity 鏡頭跟著的實體，以同一個物件比對。
 * @property pose 鏡頭的位置與朝向。
 */
internal class CameraExpectation(val entity: Any, val pose: CameraPose)
