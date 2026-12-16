package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldCommandLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import java.util.concurrent.CompletableFuture

/**
 * 讓程序常駐的 debug 指令樹在執行與補全時，取得指令來源所屬存檔中某個子指令的處理物件。
 *
 * - 每次執行或補全只查找一次；長時間工作在開始時取得的處理物件之後一直沿用。
 * - 找不到存檔時的結果與 [WorldCommandLookup] 相同：執行回覆失敗並回傳失敗碼，補全不加入候選。
 *
 * @param T 子指令的處理物件型別。
 * @property lookup 以指令來源找出所屬存檔的查找。
 * @property handler 從所屬存檔取得子指令處理物件。
 */
internal class DebugWorldCommands<T>(private val lookup: WorldCommandLookup, private val handler: (WorldRuntime) -> T) {
    /**
     * 以所屬存檔的處理物件執行指令。
     *
     * @param source 指令來源。
     * @param action 以處理物件執行指令，回傳 Brigadier 結果碼。
     * @return 找得到指令來源伺服器的就緒存檔時為 [action] 的結果碼；否則為失敗碼。
     */
    fun execute(source: CommandSourceStack, action: (T) -> Int): Int = lookup.execute(source) { action(handler(it)) }

    /**
     * 以所屬存檔的處理物件提供補全。
     *
     * @param source 指令來源。
     * @param builder 補全建構器。
     * @param action 以處理物件提供補全。
     * @return 找得到指令來源伺服器的就緒存檔時為 [action] 的結果；否則不加入候選。
     */
    fun suggest(
        source: CommandSourceStack,
        builder: SuggestionsBuilder,
        action: (T) -> CompletableFuture<Suggestions>,
    ): CompletableFuture<Suggestions> = lookup.suggest(source, builder) { action(handler(it)) }
}
