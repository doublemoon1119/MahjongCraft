package com.doublemoon1119.mahjongcraft.platform.fabric.client.debug

import com.doublemoon1119.mahjongcraft.platform.fabric.client.debug.autotest.AutotestVersionMismatchStep
import com.doublemoon1119.mahjongcraft.platform.fabric.client.debug.autotest.ModMenuModList
import com.doublemoon1119.mahjongcraft.platform.fabric.client.loader.FabricClientEvents
import com.doublemoon1119.mahjongcraft.platform.fabric.loader.FabricLoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.DebugClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.autotestClientSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientResultLog
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestClientRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestModList
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.ShowcaseMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate.AutotestClientFreezes
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.showcase.ShowcaseClientRunner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestSelection
import net.fabricmc.api.ClientModInitializer
import org.koin.core.context.GlobalContext

/**
 * debug 模組的客戶端進入點。
 *
 * - 登記客戶端的 debug 指令。
 * - 開發執行帶自動測試設定時，掛上自動測試。
 * - 開發執行開啟宣傳截圖模式時，掛上宣傳截圖。
 */
class DebugClientEntrypoint : ClientModInitializer {
    override fun onInitializeClient() {
        val command = DebugClientCommand(configStore = { GlobalContext.get().get() })
        FabricClientEvents.onRegisterClientCommand(command)
        AutotestClientResultLog.install(json = GlobalContext.get().get(), observers = GlobalContext.get().get())
        AutotestClientFreezes.install(json = GlobalContext.get().get())
        AutotestSelection.current?.let {
            AutotestClientRunner(it, autotestClientSteps + AutotestVersionMismatchStep).register(FabricClientEvents)
            if (FabricLoaderPlatform.isModLoaded(ModMenuModList.MOD_ID)) AutotestModList.current = ModMenuModList
        }
        ShowcaseMode.current?.let { ShowcaseClientRunner(it).register(FabricClientEvents) }
    }
}
