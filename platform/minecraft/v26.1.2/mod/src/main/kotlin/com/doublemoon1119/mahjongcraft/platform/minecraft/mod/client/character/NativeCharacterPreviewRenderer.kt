package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.SceneLight
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.SceneRendering
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.SceneTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.entityLikeInventory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.previewStateOf
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.mojang.blaze3d.ProjectionType
import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import org.joml.Quaternionf

/**
 * 將獨立模型截成有透明背景的圖片，不將預覽實體加入世界，也不執行 tick。
 *
 * @property registry 只在客戶端初始化的工廠。
 */
internal class NativeCharacterPreviewRenderer(private val registry: ClientAiCharacterPreviewRegistry) {
    /**
     * 擷取模型的頭像，所有暫態模型在返回前釋放。
     *
     * 提供者指定頭像範圍時，整張圖片只畫這個範圍，頭像的清晰度不受模型大小影響。沒有指定時畫整個模型。
     *
     * @param world 繪製環境。
     * @param character 當場已保存的公開描述。
     * @return 頭像。能力不可用時為 null。
     */
    fun capture(world: ClientLevel, character: AiCharacterDefinition): CharacterPreviewImage? {
        val client = Minecraft.getInstance()
        check(client.isSameThread) { "Character preview requires the client thread" }
        val handle = registry.create(world, character) ?: return null
        var portrait: PortraitTexture? = null
        try {
            AutoCloseable { handle.close() }.use {
                val entity = handle.entity
                // 現場實體的違約 handle 由登記表擋下，這裡的實體一定是獨立的。
                faceForward(entity)
                SceneTarget(CharacterPreviewPortrait.SIZE, CharacterPreviewPortrait.SIZE).use { target ->
                    target.clear()
                    // 離屏圖片使用自己的投影與座標原點。以原版物品欄的方式從正面畫出模型，視線不偏移。
                    SceneRendering.draw(target = target, projection = CharacterPreviewPortrait.projection(handle.portraitRegion), type = ProjectionType.ORTHOGRAPHIC, light = SceneLight.INVENTORY) { canvas ->
                        canvas.entityLikeInventory(
                            state = previewStateOf(entity, 0f),
                            x = CharacterPreviewPortrait.SIZE / 2f,
                            y = CharacterPreviewPortrait.SIZE * 0.9f,
                            scale = (CharacterPreviewPortrait.SIZE * 0.8f) / maxOf(entity.bbHeight, entity.bbWidth),
                            rotation = Quaternionf().rotateZ(Math.PI.toFloat()),
                            matrices = PoseStack(),
                        )
                    }
                    portrait = PortraitTexture(target)
                }
            }
        } catch (cause: Throwable) {
            portrait?.close()
            throw cause
        }
        val texture = checkNotNull(portrait)
        val id = resourceId(MinecraftModMetadata.MOD_ID, "character_preview/${nextImage++}")
        client.textureManager.register(id, texture)
        return CharacterPreviewImage(
            portrait = PlayerPortraitSource.TextureRegion(id.toString(), 0f, 0f, 1f, 1f),
            dispose = { client.textureManager.release(id) },
        )
    }

    /**
     * 讓模型的身體與頭部都朝正面。
     *
     * @param entity 獨立的預覽實體。
     */
    private fun faceForward(entity: Entity) {
        entity.setYRot(FORWARD_YAW)
        entity.yRotO = FORWARD_YAW
        if (entity is LivingEntity) {
            entity.yBodyRot = FORWARD_YAW
            entity.yBodyRotO = FORWARD_YAW
            entity.yHeadRot = FORWARD_YAW
            entity.yHeadRotO = FORWARD_YAW
        }
    }

    companion object {
        /** 下一張頭像圖片的編號。 */
        private var nextImage = 0

        /** 面向鏡頭的角度。 */
        private const val FORWARD_YAW = 180f
    }
}
