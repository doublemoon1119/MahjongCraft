package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.HudBeforeChatHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.PlayerHudHidingHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.WorldRenderFinishedHook
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.event.player.UseEntityCallback
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity

/** 各 Minecraft 版本寫法相同的 Fabric 用戶端事件。其餘事件由各版本的 `FabricClientEvents` 提供。 */
internal interface SharedFabricClientEvents : ClientEvents {
    override fun onRegisterClientCommand(command: ClientCommand) {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            dispatcher.register(command.build<FabricClientCommandSource>())
        }
    }

    override fun onClientTickEnd(listener: (Minecraft) -> Unit) {
        ClientTickEvents.END_CLIENT_TICK.register(listener)
    }

    override fun onClientJoin(listener: () -> Unit) {
        ClientPlayConnectionEvents.JOIN.register { _, _, _ -> listener() }
    }

    override fun onClientDisconnect(listener: () -> Unit) {
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ -> listener() }
    }

    override fun onClientEntityUnload(listener: (Entity, ClientLevel) -> Unit) {
        ClientEntityEvents.ENTITY_UNLOAD.register(listener)
    }

    /** Fabric 在伺服器與用戶端都會觸發這個事件，這裡只轉交用戶端的那一次。 */
    override fun onClientUseEntity(listener: (LocalPlayer, ClientLevel, InteractionHand, Entity) -> InteractionResult) {
        UseEntityCallback.EVENT.register { player, world, hand, entity, _ ->
            if (player is LocalPlayer && world is ClientLevel) listener(player, world, hand, entity) else InteractionResult.PASS
        }
    }

    /** Fabric API 沒有這個時間點的事件，由共用的 mixin 經 [WorldRenderFinishedHook] 通知。 */
    override fun onWorldRenderFinished(listener: () -> Unit) {
        WorldRenderFinishedHook.addListener(listener)
    }

    /** Fabric 以原版 `Gui.render` 繪製遊戲畫面，由共用的 mixin 經 [HudBeforeChatHook] 通知。 */
    override fun onHudRenderBeforeChat(listener: (GuiCanvas) -> Unit) {
        HudBeforeChatHook.addListener(listener)
    }

    /** Fabric 以原版 `Gui.render` 繪製遊戲畫面，由共用的 `GuiMixin` 查詢。 */
    override fun hidePlayerHudWhile(condition: () -> Boolean) {
        PlayerHudHidingHook.addCondition(condition)
    }
}
