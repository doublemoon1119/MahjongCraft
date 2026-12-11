package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.debug.DebugOptionKeys
import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.RequiredArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.exceptions.CommandSyntaxException
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.network.chat.Component
import java.util.concurrent.CompletableFuture

/**
 * 建立 `[key=value,...]` 選項的指令引數：整段剩餘文字由 [syntax] 補全，執行時再以 [parseDebugOptions] 解析。
 *
 * @param name 引數名稱。
 * @param syntax 選項語法。
 * @return 選項引數節點。
 */
internal fun debugOptionsArgument(name: String, syntax: DebugOptionSyntax): RequiredArgumentBuilder<CommandSourceStack, String> = argument(name, StringArgumentType.greedyString()).suggests { _, builder ->
    CompletableFuture.completedFuture(debugOptionSuggestions(builder, syntax))
}

/**
 * 依 [syntax] 補全 [builder] 剩餘的選項文字。[builder] 的剩餘文字必須是整段選項文字。
 *
 * @param builder 選項引數的補全建構器。
 * @param syntax 選項語法。
 * @return 補全結果。
 */
internal fun debugOptionSuggestions(builder: SuggestionsBuilder, syntax: DebugOptionSyntax): Suggestions {
    val suggestions = syntax.suggest(builder.remaining)
    val offset = builder.createOffset(builder.start + suggestions.start)
    val typed = offset.remainingLowerCase
    suggestions.candidates.filter { it.text.startsWith(typed) }.forEach { candidate ->
        if (candidate.tooltip == null) offset.suggest(candidate.text) else offset.suggest(candidate.text, Component.literal(candidate.tooltip))
    }
    return offset.build()
}

/**
 * 解析 [name] 引數中的選項。引數必須是指令的最後一段。
 *
 * @param name 以 [debugOptionsArgument] 建立的引數名稱。
 * @param syntax 選項語法。
 * @return 寫出的選項。
 * @throws CommandSyntaxException 選項有誤；訊息指出錯誤在指令中的位置。
 */
internal fun CommandContext<CommandSourceStack>.parseDebugOptions(name: String, syntax: DebugOptionSyntax): ParsedDebugOptions {
    val text = StringArgumentType.getString(this, name)
    return when (val parsed = syntax.parse(text)) {
        is DebugOptionParse.Parsed -> parsed.options
        is DebugOptionParse.Failed -> throw debugOptionException(name, parsed.error.cursor, debugOptionErrorMessage(parsed.error, syntax))
    }
}

/**
 * 以選項文字中的位置建立指令錯誤，訊息後面會標出指令中的位置。
 *
 * @param name 選項引數名稱。
 * @param cursor 錯誤在選項文字中的位置。
 * @param message 錯誤訊息。
 * @return 指令錯誤。
 */
internal fun CommandContext<CommandSourceStack>.debugOptionException(name: String, cursor: Int, message: Component): CommandSyntaxException {
    // 選項引數是整段剩餘文字，所以它在指令中的起點是指令長度減去它的長度。
    val start = input.length - StringArgumentType.getString(this, name).length
    val reader = StringReader(input).apply { this.cursor = start + cursor }
    return SimpleCommandExceptionType(message).createWithContext(reader)
}

/**
 * 「選項值不能大於另一個選項的值」的錯誤訊息。
 *
 * @param key 值太大的選項。
 * @param limitKey 作為上限的選項。
 * @param limit 上限。
 * @return 錯誤訊息。
 */
internal fun debugOptionNotMoreThan(key: String, limitKey: String, limit: Int): Component = Component.translatableWithFallback(DebugOptionKeys.NOT_MORE_THAN, "Option %s must not be more than %s (%s)", key, limitKey, limit)

/**
 * 選項文字錯誤的訊息。
 *
 * @param error 錯誤。
 * @param syntax 提供可用名稱的語法。
 * @return 錯誤訊息。
 */
internal fun debugOptionErrorMessage(error: DebugOptionError, syntax: DebugOptionSyntax): Component {
    val keys = syntax.options.joinToString(", ") { it.key }
    return when (error) {
        is DebugOptionError.ExpectedOpen -> Component.translatableWithFallback(DebugOptionKeys.EXPECTED_OPEN, "Options start with [, for example [key=value]")
        is DebugOptionError.ExpectedOption -> Component.translatableWithFallback(DebugOptionKeys.EXPECTED_OPTION, "Expected an option name; use %s", keys)
        is DebugOptionError.UnknownOption -> Component.translatableWithFallback(DebugOptionKeys.UNKNOWN_OPTION, "Unknown option: %s; use %s", error.key, keys)
        is DebugOptionError.DuplicateOption -> Component.translatableWithFallback(DebugOptionKeys.DUPLICATE_OPTION, "Option %s is given more than once", error.key)
        is DebugOptionError.ExpectedEquals -> Component.translatableWithFallback(DebugOptionKeys.EXPECTED_EQUALS, "Option %s needs = and a value", error.key)
        is DebugOptionError.MissingValue -> Component.translatableWithFallback(DebugOptionKeys.MISSING_VALUE, "Option %s needs a value", error.key)
        is DebugOptionError.InvalidValue -> Component.translatableWithFallback(
            DebugOptionKeys.INVALID_VALUE,
            "Option %s does not accept %s; use %s",
            error.key,
            error.value,
            error.hint,
        )
        is DebugOptionError.ExpectedSeparator -> Component.translatableWithFallback(DebugOptionKeys.EXPECTED_SEPARATOR, "Expected , or ] after an option")
        is DebugOptionError.TrailingText -> Component.translatableWithFallback(DebugOptionKeys.TRAILING_TEXT, "Nothing may follow ]")
    }
}
