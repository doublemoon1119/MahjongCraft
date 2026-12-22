package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LoadedExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.LoaderPlatform
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.OptionalModCalls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import org.apache.maven.artifact.versioning.DefaultArtifactVersion

/**
 * 車萬女僕（Touhou Little Maid）的整合：女僕可以走到麻將桌坐下，作為 AI 玩家打牌。
 *
 * - 只有 Forge 與 NeoForge 有這個模組，由這兩個載入器在啟動時呼叫。
 * - 沒有安裝，或版本低於 [MINIMUM_VERSION] 時不啟用，也不載入使用對方類別的程式。
 */
object TouhouLittleMaidIntegration {
    /** 車萬女僕的 mod ID。 */
    const val MOD_ID: String = "touhou_little_maid"

    /** 支援的最低版本，與編譯時使用的版本相同。 */
    const val MINIMUM_VERSION: String = "1.3.6"

    private val logger = mahjongCraftLogger(TouhouLittleMaidIntegration::class)

    /** 車萬女僕改掉我們用到的類別或方法時停用整合。 */
    internal val calls: OptionalModCalls = OptionalModCalls("Touhou Little Maid", logger)

    /** 這次啟動是否啟用。車萬女僕自行載入 [MahjongLittleMaidExtension] 時以此判斷要不要登記。 */
    internal var isActive: Boolean = false
        private set

    /**
     * 檢查車萬女僕是否已安裝且版本足夠，並提供要登記的擴充。版本太舊時寫一次記錄。
     *
     * @param platform 查詢已安裝模組的載入器。
     * @return 啟用時為女僕的擴充，否則為空清單。
     */
    internal fun load(platform: LoaderPlatform): List<LoadedExtension<MahjongExtension>> {
        val version = platform.versionOf(MOD_ID) ?: return emptyList()
        if (!isSupported(version)) {
            logger.warn("The integration with Touhou Little Maid needs version {} or newer, but {} is installed", MINIMUM_VERSION, version)
            return emptyList()
        }
        isActive = true
        return calls.call(emptyList()) {
            MaidFavorability.registerEvents()
            listOf(LoadedExtension(MinecraftModMetadata.MOD_ID, TouhouLittleMaidExtension()))
        }
    }

    /**
     * 版本是否不低於 [MINIMUM_VERSION]。版本號後面的載入器與 Minecraft 版本不影響結果。
     *
     * @param version 車萬女僕宣告的版本，例如 `1.5.3-forge+mc1.20.1`。
     * @return 可以啟用時為 true。
     */
    internal fun isSupported(version: String): Boolean = DefaultArtifactVersion(version.substringBefore('+').substringBefore('-')) >= DefaultArtifactVersion(MINIMUM_VERSION)
}
