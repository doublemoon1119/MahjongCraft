package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.client

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LoadedExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.NativeMahjongClientExtension
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid.TouhouLittleMaidIntegration

/** 車萬女僕整合在用戶端的部分。 */
object TouhouLittleMaidClientIntegration {
    /**
     * 用戶端要登記的擴充。在 [TouhouLittleMaidIntegration.load] 之後呼叫。
     *
     * @return 整合啟用時為女僕的用戶端擴充，否則為空清單。
     */
    internal fun load(): List<LoadedExtension<NativeMahjongClientExtension>> = if (TouhouLittleMaidIntegration.isActive) {
        listOf(LoadedExtension(MinecraftModMetadata.MOD_ID, TouhouLittleMaidClientExtension()))
    } else {
        emptyList()
    }
}
