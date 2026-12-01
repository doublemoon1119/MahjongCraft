package com.doublemoon1119.mahjongcraft.platform.forge.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugDevelopmentAssemblyContract
import org.koin.core.KoinApplication

/** 以 Forge 的服務組合驗證 debug 服務接上本體。 */
class DebugDevelopmentAssemblyTest : DebugDevelopmentAssemblyContract() {
    override fun debugServices(): KoinApplication = debugKoinApplication()

    override fun declaredDevelopmentEntrypoints(): List<String> = tomlDevelopmentEntrypoints("META-INF/mods.toml")

    /** Forge 的原版初始化需要載入器的事件系統；不初始化也能配置這些測試用到的伺服器物件。 */
    override fun bootstrapMinecraft() = Unit
}
