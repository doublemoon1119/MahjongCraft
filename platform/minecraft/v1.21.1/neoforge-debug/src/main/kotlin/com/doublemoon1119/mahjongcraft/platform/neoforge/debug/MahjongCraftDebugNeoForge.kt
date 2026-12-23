package com.doublemoon1119.mahjongcraft.platform.neoforge.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.DebugClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.autotestClientSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestLoaderFrameHooks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestModList
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestSelection
import com.doublemoon1119.mahjongcraft.platform.neoforge.client.loader.NeoForgeClientEvents
import com.doublemoon1119.mahjongcraft.platform.neoforge.loader.NeoForgeLoaderPlatform
import net.minecraft.client.Minecraft
import net.neoforged.bus.api.EventPriority
import net.neoforged.fml.common.Mod
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.neoforge.client.event.RenderFrameEvent
import net.neoforged.neoforge.client.event.ScreenEvent
import net.neoforged.neoforge.common.NeoForge
import org.koin.core.context.GlobalContext
import thedarkcolour.kotlinforforge.neoforge.forge.MOD_BUS

/**
 * debug 模組的 NeoForge 入口。
 *
 * - 在用戶端登記用戶端的 debug 指令。
 * - 開發執行帶自動測試設定時，掛上自動測試。
 * - 伺服器端的 debug 服務與指令，由本體以 `neoforge.mods.toml` 宣告的開發用入口載入，不經過這裡。
 */
@Mod(DEBUG_MOD_ID)
object MahjongCraftDebugNeoForge {
    init {
        if (NeoForgeLoaderPlatform.isClient) {
            NeoForgeClientEvents.onRegisterClientCommand(DebugClientCommand(configStore = { GlobalContext.get().get() }))
            // 載入器建構各模組的順序不由這裡決定，建構時不讀本體開始的 Koin；設定階段在所有模組建構之後、加入任何伺服器之前。
            MOD_BUS.addListener(EventPriority.NORMAL, false, FMLClientSetupEvent::class.java) { event ->
                event.enqueueWork {
                    AutotestClientResultLog.install(json = GlobalContext.get().get(), observers = GlobalContext.get().get())
                    AutotestClientFreezes.install(json = GlobalContext.get().get())
                }
            }
            AutotestSelection.current?.let {
                AutotestClientRunner(it, autotestClientSteps).register(NeoForgeClientEvents)
                registerFrameCaptureHooks()
                AutotestModList.current = NeoForgeModList
            }
        }
    }
}

/** 接上擷取測試用的 NeoForge 繪製途徑，見 [AutotestLoaderFrameHooks]。 */
private fun registerFrameCaptureHooks() {
    NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ScreenEvent.Render.Pre::class.java) { event ->
        if (AutotestLoaderFrameHooks.shouldCancelScreenDraw(event.screen)) event.isCanceled = true
    }
    NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, RenderFrameEvent.Post::class.java) { AutotestLoaderFrameHooks.onPostRenderEvent() }
    AutotestLoaderFrameHooks.pushLayer = { Minecraft.getInstance().pushGuiLayer(it) }
    AutotestLoaderFrameHooks.supported = true
}

/** debug 工具的 mod ID。 */
private const val DEBUG_MOD_ID = "mahjongcraft_debug"
