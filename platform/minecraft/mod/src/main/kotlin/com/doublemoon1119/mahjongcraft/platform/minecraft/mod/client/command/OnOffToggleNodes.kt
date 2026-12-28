package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command

import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal

/** 開啟開關的子節點。 */
internal const val ON_LITERAL: String = "on"

/** 關閉開關的子節點。 */
internal const val OFF_LITERAL: String = "off"

/** 切換成相反狀態的子節點。 */
internal const val TOGGLE_LITERAL: String = "toggle"

/**
 * 替一個本機開關加上 `on`、`off` 與 `toggle` 三個子節點。
 *
 * @param S 指令來源的型別。
 * @param current 讀取執行當下的開關狀態。
 * @param set 將開關設成指定狀態並回報結果，回傳 Brigadier 結果碼。與目前狀態相同時也會呼叫。
 * @return 加上子節點的同一個節點。
 */
internal fun <S : Any> LiteralArgumentBuilder<S>.thenOnOffToggle(current: () -> Boolean, set: (Boolean) -> Int): LiteralArgumentBuilder<S> = this
    .then(literal<S>(ON_LITERAL).executes { set(true) })
    .then(literal<S>(OFF_LITERAL).executes { set(false) })
    .then(literal<S>(TOGGLE_LITERAL).executes { set(!current()) })
