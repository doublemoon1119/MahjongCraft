package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection
import net.minecraft.server.packs.resources.Resource

/**
 * 建立遊戲在圖片損壞時顯示的紫黑格。
 *
 * @return 新的圖片，由呼叫端關閉。
 */
internal fun missingTextureImage(): NativeImage = checkNotNull(MissingTextureAtlasSprite.getTexture().pixels) { "The missing texture has no pixels" }.mappedCopy { it }

/**
 * 以一張圖片建立貼圖。圖片由貼圖負責關閉。
 *
 * @param name 貼圖的名稱，用於除錯。
 * @param image 圖片內容。
 * @return 還沒登記的貼圖。
 */
@Suppress("UnusedParameter")
internal fun imageTexture(name: String, image: NativeImage): DynamicTexture = DynamicTexture(image)

/**
 * 從另一張圖片複製一個像素。
 *
 * @param source 來源的圖片。
 * @param sourceX 來源的水平位置。
 * @param sourceY 來源的垂直位置。
 * @param x 要寫入的水平位置。
 * @param y 要寫入的垂直位置。
 */
internal fun NativeImage.copyPixelFrom(source: NativeImage, sourceX: Int, sourceY: Int, x: Int, y: Int) = setPixelRGBA(x, y, source.getPixelRGBA(sourceX, sourceY))

/** 圖片檔案附帶的動畫設定。沒有時為 null，內容有錯時丟出例外。 */
internal val Resource.animationSettings: AnimationMetadataSection? get() = metadata().getSection(AnimationMetadataSection.SERIALIZER).orElse(null)

/** 設定依序列出、會顯示一段時間的格子編號。 */
internal val AnimationMetadataSection.shownFrames: List<Int> get() = buildList { forEachFrame { index, ticks -> if (ticks > 0) add(index) } }
