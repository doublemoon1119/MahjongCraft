package com.doublemoon1119.mahjongcraft.platform.neoforge.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness.AutotestModList
import net.minecraft.client.gui.screens.Screen
import net.neoforged.fml.ModList
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.neoforge.client.gui.ModListScreen

/** NeoForge 內建的模組清單。 */
internal object NeoForgeModList : AutotestModList {
    override fun createList(parent: Screen): Screen = ModListScreen(parent)

    override fun createSettings(list: Screen): Screen? {
        val mod = ModList.get().getModContainerById(MinecraftModMetadata.MOD_ID).orElseThrow()
        return IConfigScreenFactory.getForMod(mod.modInfo).orElse(null)?.createScreen(mod, list)
    }
}
