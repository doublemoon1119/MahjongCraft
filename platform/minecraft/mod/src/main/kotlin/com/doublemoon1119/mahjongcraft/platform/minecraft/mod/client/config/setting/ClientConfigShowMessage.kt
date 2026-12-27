package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.ConfigPresentationEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.ConfigPresentationSection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.sectionedConfigShowMessage
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * 依分類列出全部的用戶端設定，名稱和值與設定畫面共用。
 *
 * @param config 目前客戶端設定。
 * @return 依顯示順序排列的分類與設定。
 */
fun clientConfigSections(config: MahjongClientConfigState): List<ConfigPresentationSection> = ClientConfigSection.entries.map { section ->
    ConfigPresentationSection(
        name = Component.translatable(section.translationKey),
        entries = ClientConfigSettings.ALL.filter { it.section == section }.map { ConfigPresentationEntry(name = it.name, displayedValue = it.text(config)) },
    )
}

/**
 * 建立列出目前用戶端設定的訊息。
 *
 * @param store 用戶端設定。
 * @return 每個分類一行、內容放在懸停文字中的訊息。
 */
fun clientConfigShowMessage(store: MahjongClientConfigStore): MutableComponent = sectionedConfigShowMessage(
    configName = Component.translatable(MinecraftConfigCommandKeys.CLIENT_CONFIG),
    displayPath = store.displayPath,
    sections = clientConfigSections(store.current),
)
