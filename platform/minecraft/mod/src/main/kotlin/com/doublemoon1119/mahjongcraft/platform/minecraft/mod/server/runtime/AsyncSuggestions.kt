package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.CompletableFuture

/**
 * 在這個作用域非同步收集指令補全候選，補全一定會完成。
 *
 * - [collect] 正常結束時以它回傳的候選完成。
 * - 工作被取消（包含尚未開始就取消，例如存檔停止時作用域被取消）或失敗時，以空的候選完成，補全不會一直等待。
 *
 * @receiver 執行查詢的作用域。
 * @param builder 補全建構器；失敗或取消時以它的位置建立空的候選。
 * @param collect 查詢並建立候選。
 * @return 補全結果。
 */
@MahjongCraftInternalApi
fun CoroutineScope.suggestAsync(builder: SuggestionsBuilder, collect: suspend () -> Suggestions): CompletableFuture<Suggestions> {
    val future = CompletableFuture<Suggestions>()
    val job = launch { future.complete(collect()) }
    job.invokeOnCompletion { future.complete(SuggestionsBuilder(builder.input, builder.start).build()) }
    return future
}
