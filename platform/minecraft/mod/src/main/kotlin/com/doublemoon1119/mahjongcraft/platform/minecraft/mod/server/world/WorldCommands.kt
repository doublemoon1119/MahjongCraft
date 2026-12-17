package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import java.util.concurrent.CompletableFuture

/**
 * 以指令來源所屬存檔的處理者執行指令與補全。
 *
 * 找不到存檔時的結果、補全完成時的再次確認，與建立它的指令查找相同。
 *
 * @param T 處理者的型別。
 */
@MahjongCraftPlatformApi
interface WorldCommands<T> {
    /**
     * 以所屬存檔的處理者執行指令。
     *
     * @param source 指令來源。
     * @param action 以處理者執行指令，回傳 Brigadier 結果碼。
     * @return [action] 的結果碼；找不到收業務入口的存檔時為失敗碼。
     */
    fun execute(source: CommandSourceStack, action: (T) -> Int): Int

    /**
     * 以所屬存檔的處理者補全指令。
     *
     * @param source 指令來源。
     * @param builder 補全建構器。
     * @param action 以處理者產生補全。
     * @return 補全結果；找不到存檔、或完成時已不是同一個存檔時為空的候選。
     */
    fun suggest(
        source: CommandSourceStack,
        builder: SuggestionsBuilder,
        action: (T) -> CompletableFuture<Suggestions>,
    ): CompletableFuture<Suggestions>
}
