package com.doublemoon1119.mahjongcraft.platform.forge.di

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeAssemblyContract
import org.koin.core.module.Module

/** 以 Forge 的伺服器端服務組合執行共用的存檔執行環境組裝測試。 */
class ForgeWorldRuntimeAssemblyTest : WorldRuntimeAssemblyContract() {
    override fun serverModule(): Module = forgeServerModule

    /** Forge 的原版初始化需要載入器的事件系統；不初始化也能配置這些測試用到的伺服器物件。 */
    override fun bootstrapMinecraft() = Unit
}
