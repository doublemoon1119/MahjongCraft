package com.doublemoon1119.mahjongcraft.platform.forge.debug

import com.doublemoon1119.mahjongcraft.platform.forge.client.loader.ForgeClientEvents
import com.doublemoon1119.mahjongcraft.platform.forge.loader.ForgeLoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.DebugClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.autotestClientSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture.AutotestLoaderFrameHooks
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestModList
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestSelection
import net.minecraft.client.Minecraft
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.event.TickEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent
import org.koin.core.context.GlobalContext
import thedarkcolour.kotlinforforge.forge.MOD_BUS

/**
 * debug 模組的 Forge 入口。
 *
 * - 在用戶端登記用戶端的 debug 指令。
 * - 在用戶端的設定階段安裝自動測試的結果紀錄。Forge 建構各模組的順序不保證本體在前，所以建構時不讀本體開始的 Koin；
 *   設定階段在所有模組建構之後、加入任何伺服器之前。
 * - 開發執行帶自動測試設定時，掛上自動測試。
 * - 伺服器端的 debug 服務與指令，由本體以 `mods.toml` 宣告的開發用入口載入，不經過這裡。
 */
@Mod(DEBUG_MOD_ID)
object MahjongCraftDebugForge {
    init {
        if (ForgeLoaderPlatform.isClient) {
            ForgeClientEvents.onRegisterClientCommand(DebugClientCommand(configStore = { GlobalContext.get().get() }))
            MOD_BUS.addListener(EventPriority.NORMAL, false, FMLClientSetupEvent::class.java) { event ->
                event.enqueueWork {
                    AutotestClientResultLog.install(json = GlobalContext.get().get(), observers = GlobalContext.get().get())
                    AutotestClientFreezes.install(json = GlobalContext.get().get())
                }
            }
            AutotestSelection.current?.let {
                AutotestClientRunner(it, autotestClientSteps).register(ForgeClientEvents)
                registerFrameCaptureHooks()
                AutotestModList.current = ForgeModList
            }
        }
    }
}

/** 接上擷取測試用的 Forge 繪製途徑，見 [AutotestLoaderFrameHooks]。 */
private fun registerFrameCaptureHooks() {
    MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ScreenEvent.Render.Pre::class.java) { event ->
        if (AutotestLoaderFrameHooks.shouldCancelScreenDraw(event.screen)) event.isCanceled = true
    }
    MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, TickEvent.RenderTickEvent::class.java) { event ->
        if (event.phase == TickEvent.Phase.END) AutotestLoaderFrameHooks.onPostRenderEvent()
    }
    AutotestLoaderFrameHooks.pushLayer = { Minecraft.getInstance().pushGuiLayer(it) }
    AutotestLoaderFrameHooks.supported = true
}

/** debug 模組的 mod ID，與 `mods.toml` 相同。 */
private const val DEBUG_MOD_ID = "mahjongcraft_debug"
