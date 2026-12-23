package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.integration.touhoulittlemaid

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MahjongCraftEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MatchEndedListener
import com.github.tartaricacid.touhoulittlemaid.entity.favorability.Type
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid
import net.minecraft.server.MinecraftServer
import java.lang.ref.WeakReference
import java.util.UUID
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/** 打麻將增加的好感度。只在伺服器主執行緒使用。 */
internal object MaidFavorability {
    /** 女僕自己打麻將：與她使用其他娛樂方塊相同，一天一次。 */
    private val PLAYING = Type("MahjongCraftPlaying", 2, 24_000)

    /** 主人與女僕同桌打完整場，不看輸贏。冷卻 10 分鐘。 */
    private val MATCH_WITH_OWNER = Type("MahjongCraftMatchWithOwner", 8, 12_000)

    /** 對局中的女僕，以玩家 UUID 查詢。對局結束時移除。 */
    private val players = mutableMapOf<Uuid, MaidReference>()

    /** 訂閱對局結束事件。啟動時呼叫一次。 */
    fun registerEvents() {
        MahjongCraftEvents.MATCH_ENDED.register(MatchEndedListener { event, _ -> matchEnded(event) })
    }

    /**
     * 記下女僕在對局中的玩家 UUID，對局結束時用來找到她。
     *
     * @param playerId 她在對局中的玩家 UUID。
     * @param maid 女僕。
     */
    fun rememberPlayer(playerId: Uuid, maid: EntityMaid) {
        players.values.removeIf { it.server.get() == null }
        players[playerId] = MaidReference(WeakReference(maid.server), maid.uuid)
    }

    /**
     * 女僕正坐在進行中的對局。
     *
     * @param maid 女僕。
     */
    fun playing(maid: EntityMaid) = maid.favorabilityManager.apply(PLAYING)

    /**
     * 打完整場時，為主人也打完這場的女僕增加好感度。這時沒有載入的女僕不增加。
     *
     * @param event 對局結束事件。中途終止時沒有完成的玩家。
     */
    private fun matchEnded(event: MatchEndedEvent) = TouhouLittleMaidIntegration.calls.call(Unit) {
        event.standings.forEach { standing ->
            val maid = players.remove(standing.playerId)?.find() ?: return@forEach
            if (standing.playerId in event.completedPlayerIds && maid.ownerUUID?.toKotlinUuid() in event.completedPlayerIds) maid.favorabilityManager.apply(MATCH_WITH_OWNER)
        }
    }

    /**
     * 指向一隻女僕。區塊重新載入後女僕是另一個物件，因此以 UUID 尋找。
     *
     * @property server 她所在的伺服器。
     * @property maidId 她的實體 UUID。
     */
    private class MaidReference(val server: WeakReference<MinecraftServer>, private val maidId: UUID) {
        /** @return 目前載入的女僕。沒有載入時為 null。 */
        fun find(): EntityMaid? = server.get()?.allLevels?.firstNotNullOfOrNull { it.getEntity(maidId) } as? EntityMaid
    }
}
