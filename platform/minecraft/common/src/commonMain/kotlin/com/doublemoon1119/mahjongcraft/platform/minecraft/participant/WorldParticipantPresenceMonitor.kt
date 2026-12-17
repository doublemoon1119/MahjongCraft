package com.doublemoon1119.mahjongcraft.platform.minecraft.participant

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MinecraftMatchAbortReasonIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MissingAiPlayerPolicy

/**
 * 檢查正在進行的對局，找不到參與遊戲的 AI 玩家時依設定中止對局。
 *
 * 只檢查桌子已載入、且透過擴充模組接入既有實體的 AI 玩家。
 *
 * @property active 發起本輪檢查的伺服器是否仍在運作，而且對局可以推進（例如世界沒有凍結）。
 * @property policy 找不到 AI 玩家時採用的處理方式。
 * @property tableActive 對局的桌子是否已載入、來源已就緒且可正常使用。
 * @property available 對應的 AI 玩家是否仍存活、已載入，且位於桌子附近。
 *
 * 各判斷在持有場地寫入期間與權威交易內呼叫：須快、不可掛起、只讀，並與呼叫端在同一個執行緒（伺服器執行緒）上執行。
 * @property abortWhile 持有同桌寫入、對局仍符合條件時中止對局並讓玩家返回房間，見
 *   [com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase.abortWhile]。
 */
class WorldParticipantPresenceMonitor(
    private val active: () -> Boolean,
    private val policy: () -> MissingAiPlayerPolicy,
    private val tableActive: (Game) -> Boolean,
    private val available: (Game, RoomParticipantIdentity) -> Boolean,
    private val abortWhile: WorldParticipantAbort,
) {
    /**
     * 依序檢查各場對局，有一名 AI 玩家不在時中止該場對局。繼續對局政策、已結束的對局、沒有世界參與者與未載入的桌子會略過。
     *
     * - [games] 只用來挑出有世界參與者的場地與場次；政策、桌子與 AI 玩家是否在場都在持有該場地的寫入時判斷，
     *   中止的交易內再判斷一次。判斷之後參與者回來就不中止；同桌無關的寫入不會擋下中止。
     * - 只中止讀到的那一場：等待寫入期間場地換了新場時不中止新場。
     *
     * @param games 本輪讀到的對局。
     */
    suspend fun reconcile(games: List<Game>) {
        for (listed in games) {
            if (!active() || policy() != MissingAiPlayerPolicy.ABORT_MATCH) return
            if (worldParticipants(listed).isEmpty()) continue
            abortWhile.abort(
                gameId = listed.id,
                reasonId = MinecraftMatchAbortReasonIds.AI_PLAYER_MISSING,
                // 交易內判斷的缺席者可能與持有期間讀到的不同，說明不列出是哪一位。
                diagnostic = { game -> "World participant is unavailable matchId=${game.matchId}" },
                eligible = { game ->
                    game.matchId == listed.matchId &&
                        active() &&
                        policy() == MissingAiPlayerPolicy.ABORT_MATCH &&
                        missingParticipant(game) != null
                },
            )
        }
    }

    /**
     * [game] 中第一名不在的世界參與者。對局已結束、沒有世界參與者或桌子未載入時為 null。
     *
     * @param game 對局。
     * @return 成員識別碼與身分。
     */
    private fun missingParticipant(game: Game): Map.Entry<*, RoomParticipantIdentity>? {
        if (game.isMatchOver) return null
        val participants = worldParticipants(game)
        if (participants.isEmpty() || !tableActive(game)) return null
        return participants.entries.firstOrNull { (_, identity) -> !available(game, identity) }
    }

    /**
     * [game] 中透過擴充模組接入既有實體的參與者。
     *
     * @param game 對局。
     * @return 依成員識別碼的身分。
     */
    private fun worldParticipants(game: Game) = game.roomAdmission.memberIdentities.filterValues { it.sourceId == SeatedParticipantSources.WORLD_ENTITY }
}
