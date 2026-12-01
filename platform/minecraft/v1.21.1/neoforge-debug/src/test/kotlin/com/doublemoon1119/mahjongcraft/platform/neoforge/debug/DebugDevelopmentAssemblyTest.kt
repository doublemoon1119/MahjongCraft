package com.doublemoon1119.mahjongcraft.platform.neoforge.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugDevelopmentAssemblyContract
import net.neoforged.fml.loading.LoadingModList
import org.koin.core.KoinApplication
import kotlin.test.AfterTest

/** 以 NeoForge 的服務組合驗證 debug 服務接上本體。 */
class DebugDevelopmentAssemblyTest : DebugDevelopmentAssemblyContract() {
    /** 這個測試放入的空模組清單；沒有放入時為 null。 */
    private var placedModList: LoadingModList? = null

    override fun debugServices(): KoinApplication = debugKoinApplication()

    override fun declaredDevelopmentEntrypoints(): List<String> = tomlDevelopmentEntrypoints("META-INF/neoforge.mods.toml")

    /** NeoForge 的原版初始化會讀取載入器的模組清單；測試沒有啟動載入器，先放一份空的清單。 */
    override fun bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            placedModList = LoadingModList.of(emptyList(), emptyList(), emptyList(), emptyList(), emptyMap())
        }
        super.bootstrapMinecraft()
    }

    /** 清掉這個測試放入的空模組清單，同一個 JVM 之後的測試看到的仍是沒有載入器的狀態。 */
    @AfterTest
    fun removePlacedModList() {
        if (placedModList == null || LoadingModList.get() !== placedModList) return
        LoadingModList::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }.set(null, null)
        placedModList = null
    }
}
