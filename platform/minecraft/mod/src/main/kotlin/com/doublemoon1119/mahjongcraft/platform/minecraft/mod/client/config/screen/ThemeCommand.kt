package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.CLIENT_COMMAND_ROOT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command.ClientCommandFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.ClientEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme.ThemeSwitcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_FAILURE
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.COMMAND_SUCCESS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command.suggestMatching
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import com.mojang.brigadier.builder.RequiredArgumentBuilder.argument
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import java.util.concurrent.CompletableFuture

/**
 * 純 client-only 指令 `/mahjongcraft_client theme screen|set`：開啟主題畫面，或直接更換主題。
 *
 * - `set default` 還原預設外觀，其餘以資源包清單的識別碼指定主題，補全時顯示主題名稱。
 * - 識別碼可能含有空白，因此佔用指令剩下的全部文字。
 * - 更換時會重新載入資源包，結果在載入結束後才回報。
 *
 * @property switcher 讀取與更換主題。
 * @property screenController 開啟設定相關畫面的入口。
 */
class ThemeCommand(
    private val switcher: ThemeSwitcher,
    private val screenController: MahjongClientConfigScreenController,
) : ClientCommand {
    /**
     * 註冊指令。只能在 client entrypoint 呼叫。
     *
     * @param events 登記用戶端指令的事件來源。
     */
    fun register(events: ClientEvents) {
        events.onRegisterClientCommand(this)
    }

    override fun <S : Any> build(): LiteralArgumentBuilder<S> = literal<S>(CLIENT_COMMAND_ROOT).then(
        literal<S>(THEME_SUBCOMMAND)
            .then(
                literal<S>(SCREEN_SUBCOMMAND).executes {
                    screenController.openFromCommand(ClientConfigCommandTarget.THEMES)
                    COMMAND_SUCCESS
                },
            )
            .then(
                literal<S>(SET_SUBCOMMAND)
                    .then(literal<S>(DEFAULT_LITERAL).executes { change(themeId = null) })
                    .then(
                        argument<S, String>(THEME_ARGUMENT, StringArgumentType.greedyString())
                            .suggests { _, builder -> suggestThemes(builder) }
                            .executes { context -> change(StringArgumentType.getString(context, THEME_ARGUMENT)) },
                    ),
            ),
    )

    /**
     * 更換主題並回報結果。已經在使用時只說明沒有改變。
     *
     * @param themeId 要啟用的主題。null 表示預設外觀。
     * @return 接受更換或不需要更換時為成功值，不代表已經載入完成。
     */
    private fun change(themeId: String?): Int {
        if (switcher.isBusy) {
            ClientCommandFeedback.error(Component.translatable(MinecraftMessageKeys.THEME_BUSY))
            return COMMAND_FAILURE
        }
        val title = title(themeId)
        if (switcher.activeTheme()?.id == themeId) {
            ClientCommandFeedback.send(Component.translatable(MinecraftMessageKeys.THEME_UNCHANGED, title).withStyle(ChatFormatting.YELLOW))
            return COMMAND_SUCCESS
        }
        var failed = false
        val accepted = switcher.switchTo(themeId) { result ->
            val failureKey = result.messageKey
            if (failureKey == null) {
                reportChanged(themeId, title)
            } else {
                failed = true
                ClientCommandFeedback.error(Component.translatable(failureKey))
            }
        }
        if (!accepted) ClientCommandFeedback.error(Component.translatable(MinecraftMessageKeys.THEME_BUSY))
        return if (accepted && !failed) COMMAND_SUCCESS else COMMAND_FAILURE
    }

    /**
     * 回報已經換好的主題。其他資源包蓋住主題的部分外觀時一併說明。
     *
     * @param themeId 已啟用的主題。null 表示預設外觀。
     * @param title 主題名稱。
     */
    private fun reportChanged(themeId: String?, title: Component) {
        ClientCommandFeedback.send(Component.translatable(MinecraftMessageKeys.THEME_CHANGED, title).withStyle(ChatFormatting.GREEN))
        val covering = themeId?.let(switcher::coveringPacks).orEmpty()
        if (covering.isEmpty()) return
        val names = ComponentUtils.formatList(covering, Component.translatable(MinecraftMessageKeys.LIST_SEPARATOR))
        ClientCommandFeedback.send(Component.translatable(MinecraftThemeScreenKeys.COVERED, names).withStyle(ChatFormatting.YELLOW))
    }

    /**
     * 主題的顯示名稱。
     *
     * @param themeId 主題。null 表示預設外觀。
     * @return 主題名稱。找不到主題時為輸入的識別碼。
     */
    private fun title(themeId: String?): Component = if (themeId == null) {
        Component.translatable(MinecraftThemeScreenKeys.DEFAULT)
    } else {
        switcher.availableThemes().find { it.id == themeId }?.title ?: Component.literal(themeId)
    }

    /**
     * 列出可以使用的主題，提示框顯示主題名稱。
     *
     * @param builder 收集候選並建立建議結果。
     * @return 主題候選。
     */
    private fun suggestThemes(builder: SuggestionsBuilder): CompletableFuture<Suggestions> {
        switcher.availableThemes().forEach { builder.suggestMatching(it.id, it.title) }
        return builder.buildFuture()
    }

    private companion object {
        /** `theme` 子指令節點。 */
        const val THEME_SUBCOMMAND: String = "theme"

        /** 開啟畫面的子指令節點。 */
        const val SCREEN_SUBCOMMAND: String = "screen"

        /** 更換主題的子指令節點。 */
        const val SET_SUBCOMMAND: String = "set"

        /** 代表預設外觀的選項。 */
        const val DEFAULT_LITERAL: String = "default"

        /** 主題識別碼引數名稱。 */
        const val THEME_ARGUMENT: String = "theme"
    }
}
