package com.doublemoon1119.mahjongcraft.platform.neoforge.loader

import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.DeclaredExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LoadedExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongClientExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger

/** 以各 mod 在 `neoforge.mods.toml` 的 `modproperties` 宣告找出第三方擴充，屬性名稱與 Fabric 的 entrypoint 名稱相同。 */
internal object NeoForgeExtensionDiscovery {
    /** 第三方擴充宣告類別的屬性名稱。 */
    const val PROPERTY: String = "${MinecraftModMetadata.MOD_ID}:extension"

    /** 第三方客戶端擴充宣告類別的屬性名稱，不由專用伺服器讀取。 */
    const val CLIENT_PROPERTY: String = "${MinecraftModMetadata.MOD_ID}:client_extension"

    /** 寫出跳過的擴充的記錄器。 */
    private val logger = mahjongCraftLogger(NeoForgeExtensionDiscovery::class)

    /**
     * 找出並載入第三方擴充。同一個類別可同時實作各層擴充介面，只需宣告一次。載入失敗的擴充跳過，見 [DeclaredExtensions]。
     *
     * @param failurePolicy 判斷載入失敗能否跳過。
     * @return 依 NeoForge 的 mod 順序排列、載入成功的擴充。
     */
    fun discover(failurePolicy: ExtensionFailurePolicy): List<LoadedExtension<MahjongExtension>> = DeclaredExtensions.loadEach(NeoForgeModPropertyClasses.declarations(PROPERTY, MahjongExtension::class.java), failurePolicy, logger)

    /**
     * 找出並載入第三方客戶端擴充。載入失敗的擴充跳過，見 [DeclaredExtensions]。
     *
     * @param failurePolicy 判斷載入失敗能否跳過。
     * @return 依 NeoForge 的 mod 順序排列、載入成功的客戶端擴充。
     */
    fun discoverClient(failurePolicy: ExtensionFailurePolicy): List<LoadedExtension<NativeMahjongClientExtension>> = DeclaredExtensions.loadEach(NeoForgeModPropertyClasses.declarations(CLIENT_PROPERTY, NativeMahjongClientExtension::class.java), failurePolicy, logger)
}
