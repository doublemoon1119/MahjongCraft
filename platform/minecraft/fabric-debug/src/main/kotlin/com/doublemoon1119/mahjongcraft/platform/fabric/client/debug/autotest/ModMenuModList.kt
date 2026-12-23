package com.doublemoon1119.mahjongcraft.platform.fabric.client.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestModList
import com.terraformersmc.modmenu.ModMenu
import com.terraformersmc.modmenu.api.ModMenuApi
import net.minecraft.client.gui.screens.Screen

/** ModMenu 的模組清單。只在安裝 ModMenu 時載入這個類別。 */
internal object ModMenuModList : AutotestModList {
    /** ModMenu 的 mod ID。 */
    const val MOD_ID: String = "modmenu"

    override fun createList(parent: Screen): Screen = ModMenuApi.createModsScreen(parent)

    override fun createSettings(list: Screen): Screen? = ModMenu.getConfigScreen(MinecraftModMetadata.MOD_ID, list)
}
