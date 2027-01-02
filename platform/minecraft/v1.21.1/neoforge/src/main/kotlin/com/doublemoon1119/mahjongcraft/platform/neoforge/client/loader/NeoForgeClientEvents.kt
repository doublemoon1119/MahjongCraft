package com.doublemoon1119.mahjongcraft.platform.neoforge.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.BatchedWorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.GuiCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.canvas.WorldCanvas
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.PlayerHudHidingHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.WorldRenderFinishedHook
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.BuiltInResourcePack
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.Camera
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.ShaderInstance
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.PackType
import net.minecraft.server.packs.repository.Pack
import net.minecraft.server.packs.repository.PackSource
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.ResourceManagerReloadListener
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.EntityHitResult
import net.neoforged.bus.api.Event
import net.neoforged.bus.api.EventPriority
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.InputEvent
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent
import net.neoforged.neoforge.client.event.RegisterShadersEvent
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import net.neoforged.neoforge.client.event.ScreenEvent
import net.neoforged.neoforge.client.gui.VanillaGuiLayers
import net.neoforged.neoforge.common.NeoForge
import net.neoforged.neoforge.event.AddPackFindersEvent
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent
import org.joml.Matrix4f
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 以 NeoForge 的事件匯流排實作 [ClientEvents]。
 *
 * - 按鍵、畫面圖層、著色器與重載監聽在本 mod 的事件匯流排上登記，交出的項目先保留到對應事件。
 * - 世界繪製結束的時間點沒有 NeoForge 事件，由共用的 mixin 通知。
 */
object NeoForgeClientEvents : ClientEvents {
    /** 等待按鍵登記事件的按鍵。 */
    private val pendingKeyMappings = mutableListOf<KeyMapping>()

    /** 等待重載監聽登記事件的監聽。 */
    private val pendingReloadListeners = mutableListOf<(ResourceManager) -> Unit>()

    /** 等待畫面圖層登記事件、要畫在聊天欄之前的畫面。 */
    private val pendingHudBeforeChat = mutableListOf<(GuiCanvas) -> Unit>()

    /** 每次資源重載都要重新建立的核心著色器。 */
    private val coreShaders = CopyOnWriteArrayList<CoreShader>()

    /**
     * 一個核心著色器的登記。
     *
     * @property id 著色器 ID。
     * @property format 頂點格式。
     * @property onLoaded 著色器建立後的處理。
     */
    private class CoreShader(val id: ResourceLocation, val format: VertexFormat, val onLoaded: (ShaderInstance) -> Unit)

    /**
     * 接上本 mod 的事件匯流排。
     *
     * @param modBus 本 mod 的事件匯流排。
     */
    fun attach(modBus: IEventBus) {
        modBus.addListener(EventPriority.NORMAL, false, AddPackFindersEvent::class.java, ::addResourcePacks)
        modBus.addListener(EventPriority.NORMAL, false, RegisterKeyMappingsEvent::class.java) { event ->
            pendingKeyMappings.forEach(event::register)
            pendingKeyMappings.clear()
        }
        modBus.addListener(EventPriority.NORMAL, false, RegisterGuiLayersEvent::class.java) { event ->
            pendingHudBeforeChat.forEachIndexed { index, listener ->
                event.registerBelow(VanillaGuiLayers.CHAT, resourceId(MinecraftModMetadata.MOD_ID, "hud_before_chat_$index")) { graphics, _ ->
                    listener(GuiCanvas(graphics))
                }
            }
            pendingHudBeforeChat.clear()
        }
        // 每次資源重新載入都會重新建立著色器，登記內容因此保留，不在登記後清除。
        modBus.addListener(EventPriority.NORMAL, false, RegisterShadersEvent::class.java) { event ->
            coreShaders.forEach { shader ->
                event.registerShader(ShaderInstance(event.resourceProvider, shader.id, shader.format), shader.onLoaded)
            }
        }
        modBus.addListener(EventPriority.NORMAL, false, RegisterClientReloadListenersEvent::class.java) { event ->
            pendingReloadListeners.forEach { listener -> event.registerReloadListener(ResourceManagerReloadListener { listener(it) }) }
            pendingReloadListeners.clear()
        }
    }

    /**
     * 登記附帶的資源包，預設不啟用。
     *
     * @param event 建立資源包清單的事件。
     */
    private fun addResourcePacks(event: AddPackFindersEvent) {
        BuiltInResourcePack.entries.forEach { pack ->
            event.addPackFinders(
                resourceId(MinecraftModMetadata.MOD_ID, pack.location),
                PackType.CLIENT_RESOURCES,
                pack.title,
                PackSource.BUILT_IN,
                false,
                Pack.Position.TOP,
            )
        }
    }

    override fun onRegisterClientCommand(command: ClientCommand) {
        listen<RegisterClientCommandsEvent> { it.dispatcher.register(command.build<CommandSourceStack>()) }
    }

    override fun onClientTickEnd(listener: (Minecraft) -> Unit) {
        listen<ClientTickEvent.Post> { listener(Minecraft.getInstance()) }
    }

    override fun onClientJoin(listener: () -> Unit) {
        listen<ClientPlayerNetworkEvent.LoggingIn> { listener() }
    }

    override fun onClientDisconnect(listener: () -> Unit) {
        listen<ClientPlayerNetworkEvent.LoggingOut> { listener() }
    }

    override fun onClientEntityUnload(listener: (Entity, ClientLevel) -> Unit) {
        listen<EntityLeaveLevelEvent> { event -> (event.level as? ClientLevel)?.let { listener(event.entity, it) } }
    }

    /**
     * 原版在 NeoForge 發出用戶端實體互動事件之前，就把右鍵點實體送到伺服器，取消事件擋不住伺服器處理。
     *
     * 因此在按下使用鍵、原版送出任何東西之前就交給監聽，與 Fabric 相同。監聽處理了點擊時，只送出點在實體某個位置上的互動，
     * 伺服器不會執行實體本身的互動。
     */
    override fun onClientUseEntity(listener: (LocalPlayer, ClientLevel, InteractionHand, Entity) -> InteractionResult) {
        listen<InputEvent.InteractionKeyMappingTriggered> { event ->
            if (!event.isUseItem) return@listen
            val client = Minecraft.getInstance()
            val hit = client.hitResult as? EntityHitResult ?: return@listen
            val player = client.player ?: return@listen
            val level = client.level ?: return@listen
            val entity = hit.entity
            if (!level.worldBorder.isWithinBounds(entity.blockPosition())) return@listen
            val result = listener(player, level, event.hand, entity)
            if (result == InteractionResult.PASS) return@listen
            if (result.consumesAction()) {
                val location = hit.location.subtract(entity.position())
                player.connection.send(ServerboundInteractPacket.createInteractionPacket(entity, player.isShiftKeyDown, event.hand, location))
            }
            event.setSwingHand(result.shouldSwing())
            event.isCanceled = true
        }
    }

    override fun onClientUseItem(listener: (LocalPlayer, ClientLevel, InteractionHand) -> InteractionResultHolder<ItemStack>) {
        listen<PlayerInteractEvent.RightClickItem> { event ->
            val level = event.level as? ClientLevel ?: return@listen
            val player = event.entity as? LocalPlayer ?: return@listen
            val result = listener(player, level, event.hand).result
            if (result != InteractionResult.PASS) {
                event.cancellationResult = result
                event.isCanceled = true
            }
        }
    }

    override fun onWorldRenderStart(listener: () -> Unit) {
        listen<RenderLevelStageEvent> { if (it.stage == RenderLevelStageEvent.Stage.AFTER_SKY) listener() }
    }

    /** 鏤空方塊是畫實體之前的最後一種地形方塊。 */
    override fun onWorldRenderBeforeEntities(listener: (Matrix4f, Camera) -> Unit) {
        listen<RenderLevelStageEvent> { event ->
            if (event.stage == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) listener(event.modelViewMatrix, event.camera)
        }
    }

    /** NeoForge 沒有這個時間點的事件，由共用的 mixin 經 [WorldRenderFinishedHook] 通知。 */
    override fun onWorldRenderFinished(listener: () -> Unit) {
        WorldRenderFinishedHook.addListener(listener)
    }

    /** 以 NeoForge 的畫面圖層畫在原版聊天欄圖層的正下方。 */
    override fun onHudRenderBeforeChat(listener: (GuiCanvas) -> Unit) {
        pendingHudBeforeChat += listener
    }

    /** 取消 NeoForge 中屬於玩家狀態的畫面圖層。 */
    override fun hidePlayerHudWhile(condition: () -> Boolean) {
        PlayerHudHidingHook.addCondition(condition)
        listen<RenderGuiLayerEvent.Pre> { event -> if (event.name in PLAYER_HUD_LAYERS && condition()) event.isCanceled = true }
    }

    override fun onScreenMouseClick(listener: (Screen, Double, Double, Int) -> Boolean) {
        listen<ScreenEvent.MouseButtonPressed.Pre> { event ->
            if (listener(event.screen, event.mouseX, event.mouseY, event.button)) event.isCanceled = true
        }
    }

    override fun onScreenRenderAfter(listener: (Screen, GuiCanvas, Int, Int) -> Unit) {
        listen<ScreenEvent.Render.Post> { event -> listener(event.screen, GuiCanvas(event.guiGraphics), event.mouseX, event.mouseY) }
    }

    override fun onWorldRenderBeforeDebug(listener: (PoseStack, WorldCanvas, Camera) -> Unit) {
        listen<RenderLevelStageEvent> { event ->
            if (event.stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
                listener(event.poseStack, BatchedWorldCanvas.shared(), event.camera)
            }
        }
    }

    override fun onRegisterCoreShader(id: ResourceLocation, format: VertexFormat, onLoaded: (ShaderInstance) -> Unit) {
        coreShaders += CoreShader(id, format, onLoaded)
    }

    override fun onClientResourceReload(id: ResourceLocation, listener: (ResourceManager) -> Unit) {
        pendingReloadListeners += listener
    }

    override fun registerKeyMapping(mapping: KeyMapping): KeyMapping = mapping.also { pendingKeyMappings += it }

    /**
     * 在 NeoForge 的遊戲事件匯流排上接收一種事件。
     *
     * @param E 事件型別。
     * @param handler 事件的處理。
     */
    private inline fun <reified E : Event> listen(crossinline handler: (E) -> Unit) {
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, E::class.java) { handler(it) }
    }

    /** 顯示玩家與座騎狀態的原版圖層。 */
    private val PLAYER_HUD_LAYERS = setOf(
        VanillaGuiLayers.CROSSHAIR,
        VanillaGuiLayers.HOTBAR,
        VanillaGuiLayers.JUMP_METER,
        VanillaGuiLayers.EXPERIENCE_BAR,
        VanillaGuiLayers.EXPERIENCE_LEVEL,
        VanillaGuiLayers.PLAYER_HEALTH,
        VanillaGuiLayers.ARMOR_LEVEL,
        VanillaGuiLayers.FOOD_LEVEL,
        VanillaGuiLayers.VEHICLE_HEALTH,
        VanillaGuiLayers.AIR_LEVEL,
        VanillaGuiLayers.SELECTED_ITEM_NAME,
    )
}
