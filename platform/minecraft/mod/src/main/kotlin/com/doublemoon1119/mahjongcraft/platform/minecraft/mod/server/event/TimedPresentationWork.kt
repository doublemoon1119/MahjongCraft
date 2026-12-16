package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.queue.MinecraftPresentationServerThread
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldTickWaiter
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import kotlin.uuid.Uuid

/**
 * 在指定的世界時間執行一段呈現工作，例如發牌之後更新局況、桌況步驟之後的落地與音效。
 *
 * @property ownership 呈現工作的場次歸屬與加入呈現佇列的入口。
 * @property worldTickWaiter 等待指定世界時間的工具。
 */
class TimedPresentationWork(
    private val ownership: TablePresentationOwnership<MinecraftPresentationServerThread>,
    private val worldTickWaiter: WorldTickWaiter,
) {
    /**
     * 加入一個在 [gameTime] 執行 [block] 的工作。時間已到時不等待。開始時確認場地仍是 [matchId] 這一場的 [openingGeneration] 這個開局，
     * 不符就略過；[block] 在效果區段內執行，區段的條件再確認一次。
     *
     * @param world 計時使用的世界。
     * @param gameTime 執行的遊戲時間。
     * @param gameId 桌子識別碼。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @param operation 診斷記錄使用的名稱。
     * @param block 不掛起的工作，收到這個工作擷取的伺服器與確認過的對局。
     */
    fun at(
        world: ServerLevel,
        gameTime: Long,
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        operation: String,
        block: (MinecraftServer, Game) -> Unit,
    ) {
        ownership.launchSuspending(gameId, matchId, openingGeneration, operation, blocksTable = false) { work ->
            if (gameTime > world.gameTime) worldTickWaiter.await(world, gameTime)
            work.effect { game -> block(work.world.server, game) }
        }
    }
}
