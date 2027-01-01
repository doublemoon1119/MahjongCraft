package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world

import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceUpdateMode
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.C2SChannel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry.WorldEntryKind
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.network.ServerGamePacketListenerImpl
import java.util.UUID

/**
 * 客戶端→伺服器頻道的程序層路由。
 *
 * - 每個頻道只向載入器註冊一次接收器；共用的頻率限制、驗證、解碼與排程維持在 [C2SChannel.registerServerReceiver] 內。
 * - 收件時（載入器的回呼，可能在網路執行緒）以封包的伺服器找出就緒的存檔，記下這個執行環境、收件的連線處理器與收件時的玩家 UUID；
 *   找不到就丟棄，不計入頻率限制也不解碼。
 * - 主執行緒處理前重驗，任何一項不符就丟棄：
 *   - 伺服器目前就緒的存檔仍是收件時的同一個執行環境；
 *   - 玩家表中收件時那個 UUID 的玩家目前的連線就是收件的處理器（重新登入的舊連線封包丟棄；同一條連線上重生時處理器不變）；
 *   - 這個處理器仍接受訊息（連線已關閉、登出清理還沒更新玩家表時丟棄）。
 * - 通過時以玩家表中目前的玩家物件交給存檔在 [WorldPacketHandlers] 登記的處理；存檔沒有登記這個頻道的處理時丟棄。
 */
internal object WorldPacketRoutes {
    /** 伺服器會處理的全部客戶端→伺服器頻道。 */
    val serverChannels: List<C2SChannel<*>> = listOf(
        MahjongChannels.roomAction,
        MahjongChannels.roomInvitationRequest,
        MahjongChannels.acceptRoomInvitations,
        MahjongChannels.decisionSelection,
        MahjongChannels.managedTileClick,
        MahjongChannels.settlementPageConfirmation,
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
        MahjongChannels.playerStatisticsRequest,
        MahjongChannels.statisticsSharingRequest,
        MahjongChannels.statisticsBadgePinsRequest,
        MahjongChannels.statisticsPlayersRequest,
        MahjongChannels.serverConfigRequest,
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
     * @param holder 找出開啟中存檔的 [OpenWorlds]。
     */
    fun install(json: NetworkJson, holder: OpenWorlds) {
        serverChannels.forEach { channel -> route(channel, json, holder) }
    }

    /**
     * 為一個頻道註冊轉送到所屬存檔的接收器。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param channel 頻道。
     * @param json 線路序列化設定。
     * @param holder 找出開啟中存檔的 [OpenWorlds]。
     */
    private fun <T> route(channel: C2SChannel<T>, json: NetworkJson, holder: OpenWorlds) {
        channel.registerServerReceiver(json) { server, listener, playerId ->
            val runtime = holder.find(server, WorldEntryKind.BUSINESS)
            if (runtime == null) {
                null
            } else {
                { value: T -> deliver(holder, runtime, channel, server, listener, playerId, value) }
            }
        }
    }

    /**
     * 在主執行緒重驗後把解碼後的封包交給收件時的存檔處理。
     *
     * @param T 頻道的線路 DTO 型別。
     * @param holder 找出開啟中存檔的 [OpenWorlds]。
     * @param runtime 收件時找到的執行環境。
     * @param channel 頻道。
     * @param server 收到封包的伺服器。
     * @param listener 收件的連線處理器。
     * @param playerId 收件時的玩家 UUID。
     * @param value 解碼後的線路資料。
     * @return 重驗通過、存檔有處理並已呼叫時為 `true`。
     */
    internal fun <T> deliver(
        holder: OpenWorlds,
        runtime: OpenWorld,
        channel: C2SChannel<T>,
        server: MinecraftServer,
        listener: ServerGamePacketListenerImpl,
        playerId: UUID,
        value: T,
    ): Boolean {
        if (holder.find(server, WorldEntryKind.BUSINESS) !== runtime) return false
        val player = currentPlayerOf(server, listener, playerId) ?: return false
        return runtime.packets.dispatch(channel, server, player, value)
    }

    /**
     * 取得這條連線目前的玩家。必須在伺服器主執行緒呼叫。
     *
     * @param server 伺服器。
     * @param listener 連線處理器。
     * @param playerId 收件或建立回覆對象時記下的玩家 UUID。
     * @return 玩家表中 [playerId] 的玩家目前的連線就是 [listener]、而且它仍接受訊息時，回傳玩家表中的玩家；否則為 null。
     */
    internal fun currentPlayerOf(server: MinecraftServer, listener: ServerGamePacketListenerImpl, playerId: UUID): ServerPlayer? {
        val player = server.playerList.getPlayer(playerId) ?: return null
        return player.takeIf { it.connection === listener && listener.isAcceptingMessages }
    }
}
