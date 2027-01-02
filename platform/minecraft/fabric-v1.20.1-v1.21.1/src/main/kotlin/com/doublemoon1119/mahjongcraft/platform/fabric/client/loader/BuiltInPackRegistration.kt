package com.doublemoon1119.mahjongcraft.platform.fabric.client.loader

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.Identifier
import net.fabricmc.fabric.api.resource.ResourceManagerHelper
import net.fabricmc.fabric.api.resource.ResourcePackActivationType
import net.fabricmc.loader.api.ModContainer
import net.minecraft.network.chat.Component

/**
 * 登記附在模組檔案中的資源包，預設不啟用。
 *
 * @param id 資源包的 ID，路徑對應模組檔案中 `resourcepacks` 的資料夾。
 * @param container 提供資源包的模組。
 * @param title 資源包選單顯示的名稱。
 * @return 模組檔案中有這個資源包時為 true。
 */
internal fun registerBuiltInPack(id: Identifier, container: ModContainer, title: Component): Boolean = ResourceManagerHelper.registerBuiltinResourcePack(id, container, title, ResourcePackActivationType.NORMAL)
