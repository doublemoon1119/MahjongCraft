package com.doublemoon1119.mahjongcraft.platform.fabric.loader

import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.DeclaredExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LoadedExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongClientExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.DeclaredExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import net.fabricmc.loader.api.FabricLoader

/** 以 Fabric Loader 的 entrypoint 找出第三方擴充。 */
internal object FabricExtensionDiscovery {
    /** 第三方擴充在 `fabric.mod.json` 宣告的 entrypoint 名稱。 */
    const val ENTRYPOINT: String = "${MinecraftModMetadata.MOD_ID}:extension"

    /** 第三方客戶端擴充在 `fabric.mod.json` 宣告的 entrypoint 名稱，不由 dedicated server 掃描。 */
    const val CLIENT_ENTRYPOINT: String = "${MinecraftModMetadata.MOD_ID}:client_extension"

    /** 寫出跳過的擴充的記錄器。 */
    private val logger = mahjongCraftLogger(FabricExtensionDiscovery::class)

    /**
     * 找出並載入第三方擴充。同一個類別可同時實作各層擴充介面，只需宣告這一個 entrypoint。載入失敗的擴充跳過，見 [DeclaredExtensions]。
     *
     * @param failurePolicy 判斷載入失敗能否跳過。
     * @return 依 Fabric Loader 提供順序排列、載入成功的擴充。
     */
    fun discover(failurePolicy: ExtensionFailurePolicy): List<LoadedExtension<MahjongExtension>> = DeclaredExtensions.loadEach(declarations(ENTRYPOINT, MahjongExtension::class.java), failurePolicy, logger)

    /**
     * 找出並載入第三方客戶端擴充。載入失敗的擴充跳過，見 [DeclaredExtensions]。
     *
     * @param failurePolicy 判斷載入失敗能否跳過。
     * @return 依 Fabric Loader 提供順序排列、載入成功的客戶端擴充。
     */
    fun discoverClient(failurePolicy: ExtensionFailurePolicy): List<LoadedExtension<NativeMahjongClientExtension>> = DeclaredExtensions.loadEach(declarations(CLIENT_ENTRYPOINT, NativeMahjongClientExtension::class.java), failurePolicy, logger)

    /**
     * 讀出以 [entrypoint] 宣告的擴充，尚未建立實例。
     *
     * - Fabric 的 `getEntrypoints` 遇到任一 entrypoint 建立失敗就整批失敗，因此改用 `getEntrypointContainers`，
     *   每個宣告在載入時才建立自己的實例。
     * - 讀出宣告本身失敗時，以一個載入時丟出該失敗的宣告代表，與載入失敗一樣處理。
     *
     * @param T 宣告的類別必須實作的型別。
     * @param entrypoint entrypoint 名稱。
     * @param type 宣告的類別必須實作的型別。
     * @return 依 Fabric Loader 提供順序排列的宣告。
     */
    private fun <T : Any> declarations(entrypoint: String, type: Class<T>): List<DeclaredExtension<T>> = runCatching { FabricLoader.getInstance().getEntrypointContainers(entrypoint, type) }.fold(
        onSuccess = { containers ->
            containers.map { container -> DeclaredExtension(container.provider.metadata.id, container.definition) { container.entrypoint } }
        },
        onFailure = { cause -> listOf(DeclaredExtension(MinecraftModMetadata.MOD_ID, entrypoint) { throw cause }) },
    )
}
