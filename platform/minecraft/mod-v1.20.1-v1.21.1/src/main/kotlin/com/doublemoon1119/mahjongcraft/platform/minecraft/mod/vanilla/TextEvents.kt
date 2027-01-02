package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla

import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * 點擊文字時執行指令。
 *
 * @param command 以 `/` 開頭的指令。
 * @return 點擊動作。
 */
fun runCommandOnClick(command: String): ClickEvent = ClickEvent(ClickEvent.Action.RUN_COMMAND, command)

/**
 * 點擊文字時把指令填入聊天輸入框，不直接執行。
 *
 * @param command 以 `/` 開頭的指令。
 * @return 點擊動作。
 */
fun suggestCommandOnClick(command: String): ClickEvent = ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command)

/**
 * 點擊文字時複製到剪貼簿。
 *
 * @param text 要複製的文字。
 * @return 點擊動作。
 */
fun copyOnClick(text: String): ClickEvent = ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, text)

/**
 * 游標指向文字時顯示說明。
 *
 * @param text 說明。
 * @return 游標指向時的動作。
 */
fun showTextOnHover(text: Component): HoverEvent = HoverEvent(HoverEvent.Action.SHOW_TEXT, text)

/** 點擊時執行的指令。不是執行指令的動作時為 null。 */
val ClickEvent.commandToRun: String? get() = value.takeIf { action == ClickEvent.Action.RUN_COMMAND }

/** 點擊時複製的文字。不是複製的動作時為 null。 */
val ClickEvent.textToCopy: String? get() = value.takeIf { action == ClickEvent.Action.COPY_TO_CLIPBOARD }

/** 游標指向時顯示的說明。不是顯示文字的動作時為 null。 */
val HoverEvent.shownText: Component? get() = getValue(HoverEvent.Action.SHOW_TEXT)
