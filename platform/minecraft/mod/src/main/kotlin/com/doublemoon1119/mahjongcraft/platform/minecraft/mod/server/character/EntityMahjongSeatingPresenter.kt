package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSeatRiders
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatCollisionScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.seating.SeatingSessionFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.seating.MahjongSeatingPresenter
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 讓完整名冊中的在線玩家與已啟用角色共用入座流程。
 *
 * @property sessions 共用的標準席位建立入口。
 * @property server 這個世界的伺服器，查詢在線玩家。
 * @property characters 查詢本場有效的世界角色。
 */
internal class EntityMahjongSeatingPresenter(
    private val sessions: SeatingSessionFactory,
    private val server: MinecraftServer,
    private val characters: AiCharacterBindings,
) : MahjongSeatingPresenter {
    /**
     * 依完整席位順序解析玩家或角色。
     *
     * - 不把離線或暫時沒有角色的 AI 擠到其他席位。
     * - 入座前先清除上一場留下的角色，玩家換到的新席位不會被已結束場次的角色擋住。
     */
    override fun present(tableId: Uuid, seatedPlayerIds: List<Uuid>) {
        characters.releaseStale()
        val session = sessions.prepare(tableId, seatedPlayerIds) ?: return
        val riders = AiCharacterSeatRiders.resolve<Entity>(
            roster = seatedPlayerIds,
            includePlayers = true,
            player = { playerId -> server.playerList.getPlayer(playerId.toJavaUuid()) },
            character = { playerId -> characters.find(tableId, playerId)?.entity },
        )
        val tableRequests = sessions.prepareTable(tableId)?.requests ?: return
        SeatCollisionScope.with(riders, session.requests) {
            session.coordinator.seatAll(session.world, riders, session.requests, tableRequests)
        }.forEachIndexed { index, result ->
            val player = riders[index] as? ServerPlayer ?: return@forEachIndexed
            if (result != null) session.notify(player, result)
        }
    }
}
