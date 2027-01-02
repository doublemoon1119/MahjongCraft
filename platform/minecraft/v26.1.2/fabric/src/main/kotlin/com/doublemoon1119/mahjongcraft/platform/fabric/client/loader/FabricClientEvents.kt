package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.mojang.blaze3d.vertex.PoseStack
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.fabricmc.fabric.api.event.player.UseItemCallback
import net.fabricmc.fabric.api.resource.v1.ResourceLoader
import net.minecraft.client.Camera
import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.resources.Identifier
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import org.joml.Matrix4f

/** 以 Fabric API 的用戶端事件實作 `ClientEvents`。 */
object FabricClientEvents : SharedFabricClientEvents {
    /** Fabric 在伺服器與用戶端都會觸發這個事件，這裡只轉交用戶端的那一次。 */
    override fun onClientUseItem(listener: (LocalPlayer, ClientLevel, InteractionHand) -> InteractionResult) {
        UseItemCallback.EVENT.register { player, world, hand ->
            if (player is LocalPlayer && world is ClientLevel) listener(player, world, hand) else InteractionResult.PASS
        }
    }

    override fun onWorldRenderStart(listener: () -> Unit) {
        LevelRenderEvents.START_MAIN.register { listener() }
    }

    override fun onWorldRenderBeforeEntities(listener: (Matrix4f, Camera) -> Unit) {
        LevelRenderEvents.AFTER_OPAQUE_TERRAIN.register { context ->
            listener(Matrix4f(context.levelState().cameraRenderState.viewRotationMatrix), context.gameRenderer().mainCamera)
        }
    }

    /** Fabric 的畫面事件跟著畫面，每次畫面初始化後登記到那個畫面上。 */
    override fun onScreenMouseClick(listener: (Screen, Double, Double, Int) -> Boolean) {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            ScreenMouseEvents.allowMouseClick(screen).register { current, event -> !listener(current, event.x(), event.y(), event.button()) }
        }
    }

    /** Fabric 的畫面事件跟著畫面，每次畫面初始化後登記到那個畫面上。 */
    override fun onScreenRenderAfter(listener: (Screen, GuiCanvas, Int, Int) -> Unit) {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            ScreenEvents.afterExtract(screen).register { current, graphics, mouseX, mouseY, _ -> listener(current, GuiCanvas(graphics), mouseX, mouseY) }
        }
    }

    /** 這個版本的除錯線條另外收集，所以與實體一起送出，由原版一起畫。 */
    override fun onWorldRenderBeforeDebug(listener: (PoseStack, WorldCanvas, Camera) -> Unit) {
        LevelRenderEvents.COLLECT_SUBMITS.register { context ->
            listener(context.poseStack(), WorldCanvas(context.submitNodeCollector()), context.gameRenderer().mainCamera)
        }
    }

    override fun onClientResourceReload(id: Identifier, listener: (ResourceManager) -> Unit) {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(id, ResourceManagerReloadListener { manager -> listener(manager) })
    }

    override fun registerKeyMapping(mapping: KeyMapping): KeyMapping = KeyMappingHelper.registerKeyMapping(mapping)
}
