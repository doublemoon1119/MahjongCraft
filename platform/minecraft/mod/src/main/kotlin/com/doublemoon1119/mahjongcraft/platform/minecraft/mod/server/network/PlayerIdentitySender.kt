@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.network

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerIdentityEntry
import com.doublemoon1119.mahjongcraft.platform.minecraft.player.PlayerIdentityPayload
import kotlinx.coroutines.withContext
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 將已授權快照或查詢結果涉及的真人名稱分批同步，不提供任意 UUID 查詢入口。
 *
 * @property names 目前存檔的最後已知玩家名稱。
 * @property serverHolder 查找目前有效的收件玩家。
 * @property dispatchers 伺服器主執行緒排程。
 * @property json 線路序列化設定。
 */
class PlayerIdentitySender(
    private val names: ServerPlayerIdentityStore,
    private val serverHolder: ServerHolder,
    private val dispatchers: CoroutineDispatchers,
    private val json: NetworkJson,
) {
    /**
     * 只同步呼叫端已授權內容涉及的真人，所有原生名稱讀取均在主執行緒執行。
     *
     * @param targetId 已驗證的收件玩家。
     * @param playerIds 已授權內容中的真人 UUID，不得傳入全伺服器名單。
     * @return 此函式完成時，所有可解析名稱均已分批送出。玩家離線時不送出資料。
     */
    suspend fun send(targetId: Uuid, playerIds: Collection<Uuid>) = withContext(dispatchers.main) {
        val player = serverHolder.findPlayer(targetId) ?: return@withContext
        val entries = playerIds.distinct().mapNotNull { id -> names.resolveKnownName(id)?.let { PlayerIdentityEntry(id.toString(), it) } }
        entries.chunked(PlayerIdentityPayload.MAX_ENTRIES).forEach { batch ->
            MahjongChannels.playerIdentity.sendTo(player, json, PlayerIdentityPayload(batch))
        }
    }

    /**
     * 立即把已授權內容涉及的真人名稱送給已驗證的收件者。必須在伺服器主執行緒呼叫，供同一段不中斷的交付在使用名稱的內容之前送出。
     *
     * @param player 已驗證的收件者。
     * @param playerIds 已授權內容中的真人 UUID，不得傳入全伺服器名單。
     */
    fun sendNow(player: ServerPlayer, playerIds: Collection<Uuid>) {
        check(player.server.isSameThread) { "Player identity delivery requires the server thread" }
        val entries = playerIds.distinct().mapNotNull { id -> names.resolveKnownName(id)?.let { PlayerIdentityEntry(id.toString(), it) } }
        entries.chunked(PlayerIdentityPayload.MAX_ENTRIES).forEach { batch ->
            MahjongChannels.playerIdentity.sendTo(player, json, PlayerIdentityPayload(batch))
        }
    }

    /**
     * 把請求結果涉及的玩家名稱只送給原請求的連線；連線已換、離線或存檔不再就緒時不送。
     *
     * @param reply 原請求的回覆對象。
     * @param playerIds 要同步名稱的玩家。
     */
    suspend fun send(reply: PlayerReplyTarget, playerIds: Collection<Uuid>) = withContext(dispatchers.main) {
        val entries = playerIds.distinct().mapNotNull { id -> names.resolveKnownName(id)?.let { PlayerIdentityEntry(id.toString(), it) } }
        val player = reply.currentPlayer() ?: return@withContext
        entries.chunked(PlayerIdentityPayload.MAX_ENTRIES).forEach { batch ->
            MahjongChannels.playerIdentity.sendTo(player, json, PlayerIdentityPayload(batch))
        }
    }
}
