package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.network.chat.Component
import java.util.concurrent.CompletableFuture

/**
 * 讓程序常駐的指令樹在執行與補全時，以指令來源的伺服器找出所屬存檔。
 *
 * - 指令回呼在 mod 初始化時登記一次，載入器每建立一個指令分派器（首次開服前、`/reload`）就重建一次指令樹，所以樹本身不保存任何存檔的物件。
 * - 入口：每次執行或補全開始時，以指令來源的伺服器找出收業務入口的執行環境（屬於這個伺服器、而且就緒）。
 *   找不到（沒有開啟、尚未就緒或已開始停止）時：執行回覆 [MinecraftMessageKeys.WORLD_NOT_READY] 並回傳失敗碼；
 *   補全不加入候選，直接回傳補全建構器的結果。
 * - 執行：之後用入口找到的那一個執行環境。
 * - 補全完成時再查一次：結果仍須是入口找到的同一個執行環境，否則（例如開始停止或被另一個取代）改以空的候選完成。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
@MahjongCraftPlatformApi
class WorldCommandLookup(private val holder: WorldRuntimeHolder) {
    /**
     * 取得指令來源所屬存檔的執行環境。
     *
     * @param source 指令來源。
     * @return 收業務入口的執行環境；沒有開啟、尚未就緒或已開始停止時為 null。
     */
    fun runtime(source: CommandSourceStack): WorldRuntime? = holder.find(source.server, WorldEntryKind.BUSINESS)

    /**
     * 以所屬存檔執行指令。
     *
     * @param source 指令來源。
     * @param action 以執行環境執行指令，回傳 Brigadier 結果碼。
     * @return [action] 的結果碼；找不到收業務入口的執行環境時為失敗碼。
     */
    fun execute(source: CommandSourceStack, action: (WorldRuntime) -> Int): Int {
        val runtime = runtime(source)
        if (runtime == null) {
            source.sendFailure(Component.translatable(MinecraftMessageKeys.WORLD_NOT_READY))
            return COMMAND_FAILURE
        }
        return action(runtime)
    }

    /**
     * 以所屬存檔提供補全。
     *
     * @param source 指令來源。
     * @param builder 補全建構器。
     * @param action 以執行環境提供補全。
     * @return [action] 的結果；入口找不到收業務入口的執行環境時直接回傳 [builder] 的結果；完成時已不是同一個執行環境時為空的候選。
     */
    fun suggest(
        source: CommandSourceStack,
        builder: SuggestionsBuilder,
        action: (WorldRuntime) -> CompletableFuture<Suggestions>,
    ): CompletableFuture<Suggestions> {
        val runtime = runtime(source) ?: return builder.buildFuture()
        return action(runtime).thenApply { suggestions ->
            if (runtime(source) === runtime) suggestions else SuggestionsBuilder(builder.input, builder.start).build()
        }
    }

    /** Brigadier 結果碼。 */
    /**
     * 建立以所屬存檔某個處理者執行指令的入口。
     *
     * @param T 處理者的型別。
     * @param handler 從執行環境取出處理者。
     * @return 找不到存檔時的結果與補全的再次確認都與這個查找相同的指令入口。
     */
    fun <T> select(handler: (WorldRuntime) -> T): WorldCommands<T> = object : WorldCommands<T> {
        override fun execute(source: CommandSourceStack, action: (T) -> Int): Int = this@WorldCommandLookup.execute(source) { action(handler(it)) }

        override fun suggest(
            source: CommandSourceStack,
            builder: SuggestionsBuilder,
            action: (T) -> CompletableFuture<Suggestions>,
        ): CompletableFuture<Suggestions> = this@WorldCommandLookup.suggest(source, builder) { action(handler(it)) }
    }

    private companion object {
        /** Brigadier 失敗回傳值。 */
        const val COMMAND_FAILURE: Int = 0
    }
}
