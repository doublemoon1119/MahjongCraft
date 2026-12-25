package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.vertex.ByteBufferBuilder
import net.minecraft.client.renderer.MultiBufferSource

/**
 * 建立自己使用的繪製緩衝，與原版繪製世界的緩衝分開。換圖層時先畫出前一個圖層，所以依送出的順序繪製。
 *
 * @param capacity 起始容量，以 byte 計。不夠時自動加大。
 * @return 繪製緩衝。
 */
internal fun immediateBuffers(capacity: Int): MultiBufferSource.BufferSource = MultiBufferSource.immediate(ByteBufferBuilder(capacity))
