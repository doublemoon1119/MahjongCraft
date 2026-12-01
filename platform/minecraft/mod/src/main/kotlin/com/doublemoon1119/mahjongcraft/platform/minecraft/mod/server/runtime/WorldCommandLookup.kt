package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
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
 * - 每次執行或補全只查找一次，之後用同一份結果。
 * - 找不到時：執行回覆 [MinecraftMessageKeys.WORLD_NOT_READY] 並回傳失敗碼；補全不加入候選，直接回傳補全建構器的結果。
 *
 * @property holder 保存目前執行環境的 [WorldRuntimeHolder]。
 */
@MahjongCraftInternalApi
class WorldCommandLookup(private val holder: WorldRuntimeHolder) {
    /**
     * 取得指令來源所屬存檔的執行環境。
     *
     * @param source 指令來源。
     * @return 執行環境；沒有開啟中的存檔時為 null。
     */
    fun runtime(source: CommandSourceStack): WorldRuntime? = holder.find(source.server)

    /**
     * 以所屬存檔執行指令。
     *
     * @param source 指令來源。
     * @param action 以執行環境執行指令，回傳 Brigadier 結果碼。
     * @return [action] 的結果碼；沒有開啟中的存檔時為失敗碼。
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
     * @return [action] 的結果；沒有開啟中的存檔時不加入候選，直接回傳 [builder] 的結果。
     */
    fun suggest(
        source: CommandSourceStack,
        builder: SuggestionsBuilder,
        action: (WorldRuntime) -> CompletableFuture<Suggestions>,
    ): CompletableFuture<Suggestions> = runtime(source)?.let(action) ?: builder.buildFuture()

    /** Brigadier 結果碼。 */
    private companion object {
        /** Brigadier 失敗回傳值。 */
        const val COMMAND_FAILURE: Int = 0
    }
}
