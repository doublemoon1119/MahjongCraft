package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.shownText
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents

/**
 * 這則訊息或其中任何部分是否使用 [key] 翻譯。
 *
 * @receiver 訊息。
 * @param key 翻譯鍵。
 * @return 使用時為 true。
 */
internal fun Component.hasKey(key: String): Boolean = parts().any { (it.contents as? TranslatableContents)?.key == key }

/**
 * 訊息中每個以 [key] 翻譯的部分的參數文字，依出現順序。
 *
 * @receiver 訊息。
 * @param key 翻譯鍵。
 * @return 每個部分的參數文字。
 */
internal fun Component.arguments(key: String): List<List<String>> = parts()
    .mapNotNull { (it.contents as? TranslatableContents)?.takeIf { contents -> contents.key == key } }
    .map { contents -> contents.args.map { argument -> (argument as? Component)?.string ?: argument.toString() } }
    .toList()

/**
 * 訊息顯示的部分，再接上滑鼠移上去時顯示的說明文字的部分。
 *
 * - 同一段說明掛在好幾個部分上（例如「[詳細]」的括號與文字）時只算一次。
 *
 * @receiver 訊息。
 * @return 全部部分。
 */
private fun Component.parts(): Sequence<Component> {
    val shown = shownParts().toList()
    val hovers = shown.mapNotNull { it.style.hoverEvent?.shownText }.distinct()
    return shown.asSequence() + hovers.asSequence().flatMap { it.shownParts() }
}

/**
 * 訊息本身、後接的部分與翻譯參數中的訊息，依出現順序。
 *
 * @receiver 訊息。
 * @return 顯示的部分。
 */
private fun Component.shownParts(): Sequence<Component> = sequence {
    yield(this@shownParts)
    (contents as? TranslatableContents)?.args?.forEach { argument -> if (argument is Component) yieldAll(argument.shownParts()) }
    siblings.forEach { yieldAll(it.shownParts()) }
}
