package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.showTextOnHover
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style

/**
 * 建立統一帶有 mod 名稱前綴的 config 指令回饋。
 *
 * @param message 要加上前綴的訊息。
 * @param color 訊息前綴文字顏色。
 * @return 已加上 mod 名稱與顏色的訊息。
 */
fun prefixedConfigMessage(message: Component, color: ChatFormatting): MutableComponent = Component
    .literal("[${MinecraftModMetadata.MOD_NAME}] ")
    .withStyle(ChatFormatting.GOLD)
    .append(message.copy().withStyle(color))

/**
 * 建立 server 設定的平面欄位列表，供共用詳情呈現使用。
 *
 * @param config 目前生效的伺服器設定。
 * @return 按 TOML 區塊順序攤平的設定欄位。
 */
fun serverConfigEntries(config: MinecraftServerConfig): List<ConfigPresentationEntry> = serverConfigSections(config).flatMap { it.entries }

/**
 * 依 TOML 的區塊順序建立 server 設定分類。
 *
 * @param config 目前生效的伺服器設定。
 * @return 按設定檔區塊順序排列的分類與欄位。
 */
fun serverConfigSections(config: MinecraftServerConfig): List<ConfigPresentationSection> = ServerConfigSetting.entries
    .groupBy { it.sectionNameKey }
    .map { (nameKey, settings) ->
        ConfigPresentationSection(
            name = Component.translatable(nameKey),
            entries = settings.map { ConfigPresentationEntry(name = it.nameText, displayedValue = it.valueText(it.read(config))) },
        )
    }

/** 設定所在的設定檔表格的名稱。牌譜資料庫的設定與其他牌譜設定列在一起。 */
private val ServerConfigSetting.sectionNameKey: String
    get() = when (section) {
        "rules" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_RULES
        "room-invitation" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_ROOM_INVITATION
        "player-disconnection" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_PLAYER_DISCONNECTION
        "inactive-players" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_INACTIVE_PLAYERS
        "offline-players" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_OFFLINE_PLAYERS
        "ai-player" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_AI_PLAYER
        "table" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_TABLE
        "mahjong-tile" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_MAHJONG_TILE
        "history", "history.sqlite" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_HISTORY
        "statistics" -> MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_STATISTICS
        else -> error("No name for the server config section $section")
    }

/**
 * 建立列出 server 設定的訊息。
 *
 * @param displayPath 設定檔路徑。
 * @param config 目前生效的伺服器設定。
 * @return 每個分類一行、內容放在懸停文字中的訊息。
 */
fun serverConfigShowMessage(displayPath: String, config: MinecraftServerConfig): MutableComponent = sectionedConfigShowMessage(
    configName = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG),
    displayPath = displayPath,
    sections = serverConfigSections(config),
)

/**
 * 建立單則換行條列的設定訊息，各分類具有獨立懸停內容。
 *
 * @param configName 設定檔的顯示名稱。
 * @param displayPath 設定檔路徑。
 * @param sections 依顯示順序排列的分類。
 * @return 僅首行帶有 mod 前綴的完整訊息。
 */
fun sectionedConfigShowMessage(configName: Component, displayPath: String, sections: List<ConfigPresentationSection>): MutableComponent = prefixedConfigMessage(
    message = Component.translatable(
        MinecraftConfigCommandKeys.CURRENT,
        configName,
        bracketedInteractiveLabel(Component.translatable(MinecraftConfigCommandKeys.FILE_LOCATION), Component.literal(displayPath)),
    ),
    color = ChatFormatting.AQUA,
).also { message ->
    sections.forEach { section ->
        message.append(Component.literal("\n  • ").withStyle(ChatFormatting.GRAY))
            .append(section.name.copy().withStyle(ChatFormatting.GRAY))
            .append(" ")
            .append(
                bracketedInteractiveLabel(
                    label = Component.translatable(MinecraftConfigCommandKeys.SETTINGS),
                    hoverText = section.name.copy().withStyle(ChatFormatting.GOLD).append(presentationEntryLines(section.entries)),
                ),
            )
    }
}

/**
 * 建立 server／client config reload 失敗的本地化訊息，技術原因只放在 hover。
 *
 * @param configName 設定檔的顯示名稱。
 * @param details 僅供 hover 查看的人類可讀失敗細節。
 * @return 帶錯誤顏色與細節 hover 的回饋訊息。
 */
fun configReloadFailureMessage(configName: Component, details: String): MutableComponent = prefixedConfigMessage(
    message = Component.translatable(
        MinecraftConfigCommandKeys.RELOAD_FAILED,
        configName,
        bracketedInteractiveLabel(
            label = Component.translatable(MinecraftConfigCommandKeys.DETAILS),
            hoverText = Component.literal(details).withStyle(ChatFormatting.RED),
            color = ChatFormatting.RED,
        ),
    ),
    color = ChatFormatting.RED,
)

/**
 * 建立 client 設定欄位保存失敗的本地化訊息。
 *
 * @param settingName 發生保存失敗的設定名稱。
 * @param details 僅供 hover 查看的人類可讀失敗細節。
 * @return 帶錯誤顏色與細節 hover 的回饋訊息。
 */
fun configSaveFailureMessage(settingName: Component, details: String): MutableComponent = prefixedConfigMessage(
    message = Component.translatable(
        MinecraftConfigCommandKeys.SAVE_FAILED,
        settingName,
        bracketedInteractiveLabel(
            label = Component.translatable(MinecraftConfigCommandKeys.DETAILS),
            hoverText = Component.literal(details).withStyle(ChatFormatting.RED),
            color = ChatFormatting.RED,
        ),
    ),
    color = ChatFormatting.RED,
)

/**
 * 將本地化欄位和值排成共用的懸停詳情列表。
 *
 * @param entries 要依序列出的欄位和值。
 * @return 格式化為多行的 hover 文字。
 */
fun presentationEntryLines(entries: List<ConfigPresentationEntry>): MutableComponent = Component.empty().also { hover ->
    entries.forEach { entry ->
        hover.append("\n").append(entry.name.copy().withStyle(ChatFormatting.GRAY))
            .append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
            .append(entry.displayedValue.copy().withStyle(ChatFormatting.GREEN))
    }
}

/**
 * 建立帶中括號、hover 與選用 click event 的互動標籤。
 *
 * @param label 標籤顯示文字。
 * @param hoverText 指向標籤時顯示的內容。
 * @param clickEvent 選用的點擊事件。null 時不設定點擊行為。
 * @param color 標籤文字顏色。
 * @return 已套用樣式、hover 與選用點擊行為的文字。
 */
fun bracketedInteractiveLabel(
    label: Component,
    hoverText: Component,
    clickEvent: ClickEvent? = null,
    color: ChatFormatting = ChatFormatting.AQUA,
): MutableComponent {
    var style = Style.EMPTY.withColor(color).withHoverEvent(showTextOnHover(hoverText))
    if (clickEvent != null) style = style.withClickEvent(clickEvent)
    return Component.literal("[").setStyle(style)
        .append(label.copy().setStyle(style))
        .append(Component.literal("]").setStyle(style))
}

/**
 * Client 設定 Boolean 的共用本地化文字。
 *
 * @param enabled 設定是否啟用。
 * @return 對應啟用或停用狀態的文字。
 */
internal fun clientBooleanText(enabled: Boolean): Component = Component.translatable(
    if (enabled) MinecraftClientConfigScreenKeys.ENABLED else MinecraftClientConfigScreenKeys.DISABLED,
)
