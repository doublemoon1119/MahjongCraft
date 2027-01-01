package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewHandle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.character.v0.client.AiCharacterPreviewRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.ModelViewMatrix
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.vanilla.renderEntityLikeInventory
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexSorting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.world.entity.LivingEntity
import org.joml.Matrix4f
import org.joml.Quaternionf

/**
 * 將獨立模型截成有透明背景的圖片，不將預覽實體加入世界，也不執行 tick。
 *
 * @property registry 只在客戶端初始化的工廠。
 */
internal class NativeCharacterPreviewRenderer(private val registry: ClientAiCharacterPreviewRegistry) {
    /**
     * 由公開參數建立獨立備援。違約返回本人時不呼叫可能影響本人的 close。
     *
     * @param world 目前客戶端世界。
     * @param character 提供者自行解讀的公開外觀描述。
     * @return 經檢查的預覽 handle，能力不可用時為 null。
     */
    fun create(world: ClientLevel, character: AiCharacterDefinition): AiCharacterPreviewHandle? {
        val capability = character.preview?.capabilityId ?: return null
        val provider = registry.find(capability)?.provider ?: return null
        val handle = provider.create(world, character) ?: return null
        val entity = handle.entity
        check(entity.level() === world && world.getEntity(entity.id) !== entity) { "Preview factory returned a live world entity" }
        try {
            check(!entity.isPassenger && !entity.isVehicle) { "Preview entity must be independent" }
            check(entity.bbHeight.isFinite() && entity.bbWidth.isFinite() && entity.bbHeight > 0f && entity.bbWidth > 0f && entity.bbHeight <= 128f && entity.bbWidth <= 128f) { "Invalid preview dimensions" }
        } catch (cause: Throwable) {
            try {
                handle.close()
            } catch (cleanup: Throwable) {
                if (cleanup !== cause) cause.addSuppressed(cleanup)
            }
            throw cause
        }
        return handle
    }

    /**
     * 擷取模型的頭像，所有暫態模型與繪製狀態在返回前釋放。
     *
     * 提供者指定頭像範圍時，整張圖片只畫這個範圍，頭像的清晰度不受模型大小影響。沒有指定時畫整個模型。
     *
     * @param world 目前連線的客戶端世界。
     * @param character 當場已保存的公開描述。
     * @return 頭像。能力不可用時為 null。
     */
    fun capture(world: ClientLevel, character: AiCharacterDefinition): CharacterPreviewImage? {
        val client = Minecraft.getInstance()
        check(client.isSameThread) { "Character preview requires the client thread" }
        var completed: CharacterPreviewImage? = null
        return try {
            CharacterPreviewRenderState().use {
                val handle = create(world, character) ?: return@use null
                val entity = handle.entity
                // 現場實體的違約 handle 不執行可能刪除該實體的 close。
                check(entity.level() === world && world.getEntity(entity.id) !== entity) { "Preview factory returned a live world entity" }
                AutoCloseable { handle.close() }.use {
                    check(!entity.isPassenger && !entity.isVehicle) { "Preview entity must be independent" }
                    check(entity.bbHeight.isFinite() && entity.bbWidth.isFinite() && entity.bbHeight > 0f && entity.bbWidth > 0f && entity.bbHeight <= 128f && entity.bbWidth <= 128f) { "Invalid preview dimensions" }
                    entity.setYRot(180f)
                    entity.yRotO = 180f
                    if (entity is LivingEntity) {
                        entity.yBodyRot = 180f
                        entity.yBodyRotO = 180f
                        entity.yHeadRot = 180f
                        entity.yHeadRotO = 180f
                    }
                    var framebuffer: TextureTarget? = null
                    AutoCloseable { framebuffer?.destroyBuffers() }.use {
                        val target = TextureTarget(SIZE, SIZE, true, Minecraft.ON_OSX).also { framebuffer = it }
                        target.setClearColor(0f, 0f, 0f, 0f)
                        target.clear(Minecraft.ON_OSX)
                        target.bindWrite(true)
                        // 離屏圖片使用自己的投影與座標原點，不沿用 GUI 深度位移。
                        ModelViewMatrix.setIdentity()
                        ModelViewMatrix.apply()
                        RenderSystem.setProjectionMatrix(portraitProjection(handle.portraitRegion), VertexSorting.ORTHOGRAPHIC_Z)
                        RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
                        RenderSystem.disableScissor()
                        RenderSystem.enableDepthTest()
                        RenderSystem.depthMask(true)
                        RenderSystem.enableBlend()
                        RenderSystem.defaultBlendFunc()
                        client.entityRenderDispatcher.setRenderHitBoxes(false)
                        // 以原版物品欄的方式從正面畫出模型，視線不偏移。
                        renderEntityLikeInventory(
                            matrices = PoseStack(),
                            consumers = client.renderBuffers().bufferSource(),
                            x = SIZE / 2f,
                            y = SIZE * 0.9f,
                            scale = (SIZE * 0.8f) / maxOf(entity.bbHeight, entity.bbWidth),
                            rotation = Quaternionf().rotateZ(Math.PI.toFloat()),
                            lookRotation = Quaternionf(),
                            entity = entity,
                            yaw = 180f,
                            partialTick = 0f,
                        )
                        RenderSystem.bindTexture(target.colorTextureId)
                        val image = NativeImage(SIZE, SIZE, false)
                        var texture: DynamicTexture? = null
                        var registered: Identifier? = null
                        AutoCloseable {
                            try {
                                texture?.close()
                            } finally {
                                registered?.let(client.textureManager::release)
                            }
                        }.use {
                            try {
                                image.downloadTexture(0, false)
                                image.flipY()
                                texture = DynamicTexture(image)
                            } catch (cause: Throwable) {
                                image.close()
                                throw cause
                            }
                            val id = client.textureManager.register("mahjongcraft_character_preview", texture)
                            registered = id
                            texture = null
                            val captured = CharacterPreviewImage(
                                portrait = PlayerPortraitSource.TextureRegion(id.toString(), 0f, 0f, 1f, 1f),
                                dispose = { client.textureManager.release(id) },
                            )
                            completed = captured
                            registered = null
                            captured
                        }
                    }
                }
            }
        } catch (cause: Throwable) {
            try {
                completed?.close()
            } catch (cleanup: Throwable) {
                if (cleanup !== cause) cause.addSuppressed(cleanup)
            }
            throw cause
        }
    }

    companion object {
        /** 頭像圖片的邊長，單位為像素。模型依這個大小的畫布擺放。 */
        private const val SIZE: Int = 128

        /**
         * 把頭像範圍放大到整張圖片的投影。
         *
         * @param region 模型畫布上要當頭像的範圍。null 表示整張畫布。
         * @return 投影矩陣。
         */
        internal fun portraitProjection(region: AiCharacterPreviewRegion?): Matrix4f = Matrix4f().setOrtho(
            (region?.left ?: 0f) * SIZE,
            (region?.right ?: 1f) * SIZE,
            (region?.bottom ?: 1f) * SIZE,
            (region?.top ?: 0f) * SIZE,
            -1000f,
            1000f,
        )
    }
}
