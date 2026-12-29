package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.command

import com.mojang.brigadier.StringReader
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.network.chat.Component

/**
 * 加入一個指令補全候選。候選的開頭和已經輸入的文字不同時不加入，不分大小寫。
 *
 * 用在不需要引號的引數。可以加引號的引數使用 [suggestMatchingText]。
 *
 * @param token 選取後填入指令的文字。
 * @param tooltip 候選的說明。null 表示沒有說明。
 */
internal fun SuggestionsBuilder.suggestMatching(token: String, tooltip: Component? = null) {
    if (!token.startsWith(remaining, ignoreCase = true)) return
    if (tooltip == null) suggest(token) else suggest(token, tooltip)
}

/**
 * 加入一個可以加引號的字串引數候選，選取後在需要時加上引號。
 *
 * 比對時不看引號，因此已經輸入的文字有沒有加引號、用單引號或雙引號都能找到候選。
 *
 * @param text 引數的內容，不含引號。
 * @param tooltip 候選的說明。null 表示沒有說明。
 */
internal fun SuggestionsBuilder.suggestMatchingText(text: String, tooltip: Component? = null) {
    val typed = if (remaining.firstOrNull()?.let(StringReader::isQuotedStringStart) == true) remaining.drop(1) else remaining
    if (!text.startsWith(typed, ignoreCase = true)) return
    val token = StringArgumentType.escapeIfRequired(text)
    if (tooltip == null) suggest(token) else suggest(token, tooltip)
}
