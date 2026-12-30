package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.DisconnectedPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MissingAiPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.OrphanedTablePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.TableBreakPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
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
fun serverConfigSections(config: MinecraftServerConfig): List<ConfigPresentationSection> = listOf(
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_RULES),
        entries = listOf(
            element = ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.RULES_SELECTABLE),
                displayedValue = if (config.selectableRuleModuleIds.isEmpty()) {
                    Component.translatable(MinecraftConfigCommandKeys.RULES_SELECTABLE_ALL)
                } else {
                    Component.literal(config.selectableRuleModuleIds.joinToString(", "))
                },
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_ROOM_INVITATION),
        entries = listOf(
            element = ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.ROOM_INVITATION_TELEPORT),
                displayedValue = clientBooleanText(config.roomInvitationTeleportEnabled),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_PLAYER_DISCONNECTION),
        entries = listOf(
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.DISCONNECTED_PLAYER_POLICY),
                displayedValue = Component.translatable(config.disconnectedPlayerPolicy.translationKey),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.DISCONNECTED_PLAYER_TIMEOUT),
                displayedValue = Component.literal(config.disconnectedPlayerTimeout.inWholeSeconds.toString()),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_INACTIVE_PLAYERS),
        entries = listOf(
            element = ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.INACTIVE_ROUND_LIMIT),
                displayedValue = Component.literal(config.inactiveRoundLimit.toString()),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_OFFLINE_PLAYERS),
        entries = listOf(
            element = ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.OFFLINE_PAUSE_TIMEOUT),
                displayedValue = Component.literal(config.offlinePauseTimeout.inWholeSeconds.toString()),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_AI_PLAYER),
        entries = listOf(
            element = ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.MISSING_AI_PLAYER_POLICY),
                displayedValue = Component.translatable(config.missingAiPlayerPolicy.translationKey),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_TABLE),
        entries = listOf(
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.TABLE_BREAK_POLICY),
                displayedValue = Component.translatable(config.tableBreakPolicy.translationKey),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.ORPHANED_TABLE_POLICY),
                displayedValue = Component.translatable(config.orphanedTablePolicy.translationKey),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_MAHJONG_TILE),
        entries = listOf(
            element = ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.TILE_COLLISION),
                displayedValue = clientBooleanText(config.mahjongTilePhysicalCollisionEnabled),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_HISTORY),
        entries = listOf(
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_ENABLED),
                displayedValue = clientBooleanText(config.history.enabled),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_INCLUDE_AI_MATCHES),
                displayedValue = clientBooleanText(config.history.includeAiMatches),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_INCLUDE_INTERRUPTED_MATCHES),
                displayedValue = clientBooleanText(config.history.includeInterruptedMatches),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_QUERY_ENABLED),
                displayedValue = clientBooleanText(config.history.queryEnabled),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_ALLOW_ADMIN_QUERY),
                displayedValue = clientBooleanText(config.history.allowAdminQuery),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_QUERY_MINIMUM_INTERVAL),
                displayedValue = Component.literal("${config.history.queryMinimumInterval.inWholeMilliseconds} ms"),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_QUERY_MAX_OUTSTANDING),
                displayedValue = Component.literal(config.history.queryMaxOutstanding.toString()),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_QUERY_REJECTION_REPLY_INTERVAL),
                displayedValue = Component.literal("${config.history.queryRejectionReplyInterval.inWholeMilliseconds} ms"),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_MAX_MATCHES),
                displayedValue = Component.literal(config.history.maxMatches.toString()),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_RETENTION_DAYS),
                displayedValue = Component.literal(config.history.retention.inWholeDays.toString()),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.HISTORY_SQLITE_MAX_DISK_MIB),
                displayedValue = Component.literal(config.history.sqlite.maxDiskMiB.toString()),
            ),
        ),
    ),
    ConfigPresentationSection(
        name = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG_SECTION_STATISTICS),
        entries = listOf(
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_ENABLED),
                displayedValue = clientBooleanText(config.statistics.enabled),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_QUERY_ENABLED),
                displayedValue = clientBooleanText(config.statistics.queryEnabled),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_ALLOW_ADMIN_QUERY),
                displayedValue = clientBooleanText(config.statistics.allowAdminQuery),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_QUERY_MINIMUM_INTERVAL),
                displayedValue = Component.literal("${config.statistics.queryMinimumInterval.inWholeMilliseconds} ms"),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_QUERY_MAX_OUTSTANDING),
                displayedValue = Component.literal(config.statistics.queryMaxOutstanding.toString()),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_QUERY_REJECTION_REPLY_INTERVAL),
                displayedValue = Component.literal("${config.statistics.queryRejectionReplyInterval.inWholeMilliseconds} ms"),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_DEFAULT_VISIBILITY),
                displayedValue = Component.translatable(config.statistics.defaultVisibility.translationKey),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_SHARING_ENABLED),
                displayedValue = clientBooleanText(config.statistics.sharingEnabled),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_SHARE_INTERVAL),
                displayedValue = Component.literal(config.statistics.shareInterval.inWholeSeconds.toString()),
            ),
            ConfigPresentationEntry(
                name = Component.translatable(MinecraftConfigCommandKeys.STATISTICS_SHARE_DURATION),
                displayedValue = Component.literal(config.statistics.shareDuration.inWholeMinutes.toString()),
            ),
        ),
    ),
)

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
    var style = Style.EMPTY.withColor(color).withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, hoverText))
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

/** 對局數據公開範圍的本地化選項鍵。 */
private val PlayerStatisticsVisibility.translationKey: String
    get() = when (this) {
        PlayerStatisticsVisibility.ONLY_SELF -> MinecraftStatisticsScreenKeys.VISIBILITY_ONLY_SELF
        PlayerStatisticsVisibility.PUBLIC -> MinecraftStatisticsScreenKeys.VISIBILITY_PUBLIC
    }

/** 斷線玩家政策的本地化選項鍵。 */
private val DisconnectedPlayerPolicy.translationKey: String
    get() = when (this) {
        DisconnectedPlayerPolicy.KEEP_SEAT -> MinecraftConfigCommandKeys.KEEP_SEAT
        DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY -> MinecraftConfigCommandKeys.LEAVE_IMMEDIATELY
        DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT -> MinecraftConfigCommandKeys.LEAVE_AFTER_TIMEOUT
    }

/** 麻將桌破壞政策的本地化選項鍵。 */
private val TableBreakPolicy.translationKey: String
    get() = when (this) {
        TableBreakPolicy.DENY_WHILE_OCCUPIED -> MinecraftConfigCommandKeys.DENY_WHILE_OCCUPIED
        TableBreakPolicy.ALLOW_WAITING_ROOM_ONLY -> MinecraftConfigCommandKeys.ALLOW_WAITING_ROOM_ONLY
        TableBreakPolicy.ALLOW_AND_TERMINATE -> MinecraftConfigCommandKeys.ALLOW_AND_TERMINATE
    }

/** 缺失麻將桌政策的本地化選項鍵。 */
private val OrphanedTablePolicy.translationKey: String
    get() = when (this) {
        OrphanedTablePolicy.KEEP_AND_WARN -> MinecraftConfigCommandKeys.KEEP_AND_WARN
        OrphanedTablePolicy.REMOVE_WAITING_ROOM -> MinecraftConfigCommandKeys.REMOVE_WAITING_ROOM
        OrphanedTablePolicy.REMOVE_ALL -> MinecraftConfigCommandKeys.REMOVE_ALL
    }

/** 找不到 AI 玩家時採用政策的本地化選項。 */
private val MissingAiPlayerPolicy.translationKey: String
    get() = when (this) {
        MissingAiPlayerPolicy.ABORT_MATCH -> MinecraftConfigCommandKeys.ABORT_MATCH
        MissingAiPlayerPolicy.CONTINUE_MATCH -> MinecraftConfigCommandKeys.CONTINUE_MATCH
    }
