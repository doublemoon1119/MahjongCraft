@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldCommandLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import java.util.concurrent.CompletableFuture

/**
 * 讓程序常駐的 debug 指令樹在執行與補全時，取得指令來源所屬存檔的 debug 處理物件。
 *
 * - 每次執行或補全只查找一次；長時間工作在開始時取得的處理物件之後一直沿用。
 * - 找不到存檔時的結果與 [WorldCommandLookup] 相同：執行回覆失敗並回傳失敗碼，補全不加入候選。
 *
 * @property lookup 以指令來源找出所屬存檔的查找。
 */
internal class DebugWorldCommands(private val lookup: WorldCommandLookup) {
    /**
     * 以所屬存檔的 debug 處理物件執行指令。
     *
     * @param source 指令來源。
     * @param action 以 debug 處理物件執行指令，回傳 Brigadier 結果碼。
     * @return [action] 的結果碼；沒有開啟中的存檔時為失敗碼。
     */
    fun execute(source: CommandSourceStack, action: (DebugWorldServices) -> Int): Int = lookup.execute(source) { action(it.debugServices()) }

    /**
     * 以所屬存檔的 debug 處理物件提供補全。
     *
     * @param source 指令來源。
     * @param builder 補全建構器。
     * @param action 以 debug 處理物件提供補全。
     * @return [action] 的結果；沒有開啟中的存檔時不加入候選。
     */
    fun suggest(
        source: CommandSourceStack,
        builder: SuggestionsBuilder,
        action: (DebugWorldServices) -> CompletableFuture<Suggestions>,
    ): CompletableFuture<Suggestions> = lookup.suggest(source, builder) { action(it.debugServices()) }

    /**
     * 取得存檔組裝時附加的 debug 處理物件。
     *
     * @return debug 處理物件。
     * @throws IllegalStateException 存檔沒有附加時拋出；開發環境的每次開啟都會附加。
     */
    private fun WorldRuntime.debugServices(): DebugWorldServices = checkNotNull(attachment(DebugWorldServices.KEY)) { "The open world has no debug services attached" }
}
