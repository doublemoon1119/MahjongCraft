package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import java.util.UUID

/**
 * 畫世界的那一刻（`LevelRenderer.renderLevel` 之前）傳入的鏡頭。
 *
 * @property cameraEntity 鏡頭跟著的實體。
 * @property pose 鏡頭的位置與朝向。
 * @property detached 是否為第三人稱。
 * @property generation 這時主繪製目標的配置代數。
 * @property removedPresent 要求移除的實體中，這時還在用戶端世界的；只是觀察，不影響判斷。
 */
internal data class WorldDraw(val cameraEntity: Any?, val pose: CameraPose, val detached: Boolean, val generation: Long, val removedPresent: List<UUID>)
