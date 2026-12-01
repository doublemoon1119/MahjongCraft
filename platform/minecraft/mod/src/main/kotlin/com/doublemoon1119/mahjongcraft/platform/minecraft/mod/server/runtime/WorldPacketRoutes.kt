@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.HandSortPreferenceUpdateMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer

/**
 * 客戶端→伺服器頻道的程序層路由。
 *
 * - 每個頻道只向載入器註冊一次接收器；共用的頻率限制、驗證、解碼與排程維持在 [C2SChannel.registerServerReceiver] 內。
 * - 排程到主執行緒之後，才以封包的伺服器找出所屬存檔，交給它在 [WorldPacketHandlers] 登記的處理。
 * - 執行時沒有開啟中的存檔，或存檔沒有登記這個頻道的處理時，封包直接丟棄。
 */
internal object WorldPacketRoutes {
    /** 伺服器會處理的全部客戶端→伺服器頻道。 */
    val serverChannels: List<C2SChannel<*>> = listOf(
        MahjongChannels.roomAction,
        MahjongChannels.decisionSelection,
        MahjongChannels.requestSnapshot,
        MahjongChannels.restoreAutoSortHand,
        MahjongChannels.setAutoSortHand,
        MahjongChannels.automaticControlUpdate,
        MahjongChannels.requestAutomaticControlSnapshot,
        MahjongChannels.historyListRequest,
        MahjongChannels.historySummaryRequest,
        MahjongChannels.historyRuleSettingsRequest,
        MahjongChannels.historyArchiveStatusRequest,
        MahjongChannels.historyRoundEventsRequest,
        MahjongChannels.historyRoundStateRequest,
    )

    /** 兩個手牌自動整理頻道各自的更新方式。兩者線路型別相同，以這張表固定對應，避免接反。 */
    val handSortModes: Map<C2SChannel<Boolean>, HandSortPreferenceUpdateMode> = mapOf(
        MahjongChannels.restoreAutoSortHand to HandSortPreferenceUpdateMode.RESTORE,
        MahjongChannels.setAutoSortHand to HandSortPreferenceUpdateMode.USER_CHANGE,
    )

    /**
     * 為每個頻道向載入器註冊轉送到所屬存檔的接收器。
     *
     * @param json 線路序列化設定。
     * @param holder 保存目前執行環境的 [WorldRuntimeHolder]。
     */
    fun install(json: NetworkJson, holder: WorldRuntimeHolder) {
        serverChannels.forEach { channel -> route(channel, json, holder) }
    }

    /**
     * 為一個頻道註冊轉送到所屬存檔的接收器。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param channel 頻道。
     * @param json 線路序列化設定。
     * @param holder 保存目前執行環境的 [WorldRuntimeHolder]。
     */
    private fun <T> route(channel: C2SChannel<T>, json: NetworkJson, holder: WorldRuntimeHolder) {
        channel.registerServerReceiver(json) { server, player, value -> deliver(holder, channel, server, player, value) }
    }

    /**
     * 在主執行緒把解碼後的封包交給所屬存檔的處理。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param holder 保存目前執行環境的 [WorldRuntimeHolder]。
     * @param channel 頻道。
     * @param server 收到封包的伺服器。
     * @param player 送出封包的玩家。
     * @param value 解碼後的線路資料。
     * @return 有存檔處理並已呼叫時為 `true`。
     */
    internal fun <T> deliver(holder: WorldRuntimeHolder, channel: C2SChannel<T>, server: MinecraftServer, player: ServerPlayer, value: T): Boolean = holder.find(server)?.packets?.dispatch(channel, server, player, value) == true
}
