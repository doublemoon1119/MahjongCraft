package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.vanilla

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.SharedConstants
import net.minecraft.client.Camera
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.server.packs.PackType
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import org.lwjgl.opengl.GL11

/** 這個版本的資源包在 `pack.mcmeta` 的 `pack` 中宣告支援的格式所用的欄位，不含大括號。 */
val resourcePackFormatFields: String get() = "\"pack_format\":${SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES)}"

/** 視窗大小或介面大小改變後，讓遊戲重新計算介面的尺寸。 */
fun Minecraft.applyGuiSize() = resizeDisplay()

/** 清掉畫面右上角所有的提示。 */
fun Minecraft.clearToasts() = toasts.clear()

/** 原版是否停止了繪製。 */
val Minecraft.stopsRendering: Boolean get() = noRender

/** 世界目前的時刻，以刻為單位。 */
val ClientLevel.timeOfDay: Long get() = dayTime

/** 把手上的物品切換到快捷列的第一格。 */
fun Player.selectFirstHotbarSlot() {
    inventory.selected = 0
}

/**
 * 讀取影像的一個像素。
 *
 * @param x 水平位置。
 * @param y 垂直位置。
 * @return 依透明度、藍、綠、紅排列的顏色。
 */
fun NativeImage.pixelAbgr(x: Int, y: Int): Int = getPixelRGBA(x, y)

/**
 * 讀出主繪製目標目前的像素。在用戶端主執行緒呼叫。
 *
 * @param client 用戶端。
 * @param onImage 收到影像，由接收的一方釋放。在返回之前收到。
 */
fun readMainTarget(client: Minecraft, onImage: (NativeImage) -> Unit) = onImage(Screenshot.takeScreenshot(client.mainRenderTarget))

/** 以相同的大小重新配置主繪製目標的緩衝。 */
fun reallocateMainTarget(client: Minecraft) = client.mainRenderTarget.let { it.resize(it.width, it.height, Minecraft.ON_OSX) }

/**
 * 在主繪製目標的左下角填一塊洋紅色。
 *
 * @param size 邊長，以像素為單位。
 */
fun fillMainTargetCorner(size: Int) {
    Minecraft.getInstance().mainRenderTarget.bindWrite(true)
    RenderSystem.enableScissor(0, 0, size, size)
    RenderSystem.clearColor(1f, 0f, 1f, 1f)
    RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT, Minecraft.ON_OSX)
    RenderSystem.disableScissor()
}

/** 這個識別碼是否登記了自己的動態貼圖，不是缺少貼圖時的替代品。 */
fun hasRegisteredTexture(client: Minecraft, id: Identifier): Boolean = client.textureManager.getTexture(id, MissingTextureAtlasSprite.getTexture()) !== MissingTextureAtlasSprite.getTexture()

/** 物品是否沒有自己的外觀，只顯示成缺少模型時的紫黑方塊。 */
fun lacksItemModel(client: Minecraft, item: Item): Boolean = client.itemRenderer.itemModelShaper.getItemModel(item) === client.modelManager.missingModel

/** 方塊狀態是否沒有自己的模型，只顯示成缺少模型時的紫黑方塊。 */
fun lacksBlockModel(client: Minecraft, state: BlockState): Boolean = client.blockRenderer.blockModelShaper.getBlockModel(state) === client.modelManager.missingModel

/**
 * 建立一個還沒加入世界的實體。
 *
 * @param level 實體所在的世界。
 * @return 建立的實體，無法建立時為 null。
 */
fun EntityType<*>.createDetached(level: Level): Entity? = create(level)

/** 鏡頭跟隨的實體。 */
val Camera.followedEntity: Entity? get() = entity

/** 設定是否畫出第一人稱的手。 */
fun Minecraft.showHand(shown: Boolean) = gameRenderer.setRenderHand(shown)
