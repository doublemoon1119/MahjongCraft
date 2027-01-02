package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.mixin.accessor.TextureManagerAccessor
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.mojang.blaze3d.opengl.GlStateManager
import com.mojang.blaze3d.opengl.GlTexture
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.SharedConstants
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.PackType
import net.minecraft.util.ARGB
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntitySpawnReason
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL21
import org.lwjgl.system.MemoryUtil

/** 這個版本的資源包在 `pack.mcmeta` 的 `pack` 中宣告支援的格式所用的欄位，不含大括號。 */
val resourcePackFormatFields: String
    get() = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES).let { "\"min_format\":[${it.major()},${it.minor()}],\"max_format\":[${it.major()},${it.minor()}]" }

/** 視窗大小或介面大小改變後，讓遊戲重新計算介面的尺寸。 */
fun Minecraft.applyGuiSize() = resizeGui()

/** 清掉畫面右上角所有的提示。 */
fun Minecraft.clearToasts() = toastManager.clear()

/** 原版是否停止了繪製。 */
val Minecraft.stopsRendering: Boolean
    get() = gameRenderer.gameRenderState.windowRenderState.isMinimized

/** 世界目前的時刻，以刻為單位。 */
val ClientLevel.timeOfDay: Long get() = defaultClockTime

/** 把手上的物品切換到快捷列的第一格。 */
fun Player.selectFirstHotbarSlot() {
    inventory.selectedSlot = 0
}

/**
 * 讀取影像的一個像素。
 *
 * @param x 水平位置。
 * @param y 垂直位置。
 * @return 依透明度、藍、綠、紅排列的顏色。
 */
fun NativeImage.pixelAbgr(x: Int, y: Int): Int = ARGB.toABGR(getPixel(x, y))

/**
 * 讀出主繪製目標目前的像素。在用戶端主執行緒呼叫。
 *
 * 整塊讀進一般記憶體再處理。這個版本原版的截圖直接從顯示卡的記憶體逐一讀取像素，在某些顯示卡上一張要好幾秒。
 *
 * @param client 用戶端。
 * @param onImage 收到影像，由接收的一方釋放。在返回之前就收到。
 */
fun readMainTarget(client: Minecraft, onImage: (NativeImage) -> Unit) {
    val target = client.mainRenderTarget
    val texture = checkNotNull(target.colorTexture as? GlTexture) { "The main render target has no OpenGL color texture" }
    val rowBytes = target.width.toLong() * Int.SIZE_BYTES
    val image = NativeImage(target.width, target.height, false)
    val upsideDown = MemoryUtil.memAllocInt(target.width * target.height)
    try {
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0)
        GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0)
        GlStateManager._bindTexture(texture.glId())
        GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, upsideDown)
        for (index in 0 until upsideDown.capacity()) upsideDown.put(index, upsideDown.get(index) or OPAQUE_ALPHA)
        val source = MemoryUtil.memAddress(upsideDown)
        for (row in 0 until target.height) {
            MemoryUtil.memCopy(source + (target.height - 1 - row) * rowBytes, image.pointer + row * rowBytes, rowBytes)
        }
    } finally {
        MemoryUtil.memFree(upsideDown)
    }
    onImage(image)
}

/** 完全不透明的透明度，位於一個像素的最高八個位元。 */
private const val OPAQUE_ALPHA: Int = 0xFF shl 24

/** 以相同的大小重新配置主繪製目標的緩衝。 */
fun reallocateMainTarget(client: Minecraft) = client.mainRenderTarget.let { it.resize(it.width, it.height) }

/**
 * 在主繪製目標的左下角填一塊洋紅色。
 *
 * @param size 邊長，以像素為單位。
 */
fun fillMainTargetCorner(size: Int) {
    val target = Minecraft.getInstance().mainRenderTarget
    val color = checkNotNull(target.colorTexture) { "The main render target has no color texture" }
    val depth = checkNotNull(target.depthTexture) { "The main render target has no depth texture" }
    RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(color, MAGENTA, depth, 1.0, 0, 0, size, size)
}

/** 洋紅色（ARGB）。 */
private const val MAGENTA: Int = 0xFFFF00FF.toInt()

/** 這個識別碼是否登記了自己的動態貼圖，不是缺少貼圖時的替代品。 */
fun hasRegisteredTexture(client: Minecraft, id: Identifier): Boolean = (client.textureManager as TextureManagerAccessor).`mahjongcraft$getByPath`()[id] is DynamicTexture

/** 物品是否沒有自己的外觀，只顯示成缺少模型時的紫黑方塊。 */
fun lacksItemModel(client: Minecraft, item: Item): Boolean = client.modelManager.let { models -> models.getItemModel(BuiltInRegistries.ITEM.getKey(item)) === models.getItemModel(resourceId("mahjongcraft", "missing_item")) }

/** 方塊狀態是否沒有自己的模型，只顯示成缺少模型時的紫黑方塊。 */
fun lacksBlockModel(client: Minecraft, state: BlockState): Boolean = client.modelManager.blockStateModelSet.let { it.get(state) === it.missingModel() }

/**
 * 建立一個還沒加入世界的實體。
 *
 * @param level 實體所在的世界。
 * @return 建立的實體，無法建立時為 null。
 */
fun EntityType<*>.createDetached(level: Level): Entity? = create(level, EntitySpawnReason.LOAD)

/** 鏡頭跟隨的實體。 */
val Camera.followedEntity: Entity? get() = entity()

/** 設定是否畫出第一人稱的手。 */
fun Minecraft.showHand(shown: Boolean) {
    HandVisibility.shown = shown
}
