package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersionedOrNull
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.abortIfCurrent
import kotlin.uuid.Uuid

/**
 * 中止因所有真人都離線而暫停太久的對局。
 *
 * - 暫停的累計時間（`Game.offlinePauseElapsed`）達到 [MatchAbsenceSettings.offlinePauseLimit] 時，以
 *   [GameAbortReasonIds.PLAYERS_OFFLINE] 中止，不計成績，參與者回到房間。
 * - 時限為 0 時不中止任何對局。已經結束的對局不處理。
 * - 只在對局的版本仍是判斷累計時間時讀到的版本時中止，判斷之後同一場地有改變對局的寫入（例如有人重新上線）就不中止。
 *   倉庫沒有提供版本讀取時，改以讀到的對局值比對。
 *
 * @property gameRepository 列出進行中的對局。
 * @property settings 暫停時限的伺服器設定。
 * @property abortHandler 中止對局並還原房間。
 */
class OfflinePauseExpiryService(
    private val gameRepository: GameRepository,
    private val settings: MatchAbsenceSettings,
    private val abortHandler: GameAbortHandler,
) {
    /** 中止所有暫停超過時限的對局，逐場以 [abortExpired] 處理。 */
    suspend fun abortExpired() {
        if (!settings.offlinePauseLimit.isPositive()) return
        gameRepository.getAllGameIds().forEach { gameId -> abortExpired(gameId) }
    }

    /**
     * 暫停超過時限時中止 [gameId] 的對局。
     *
     * @param gameId 場地。
     * @return 對局已超過時限時為 true，不論中止是否因版本不符而沒有生效；呼叫端這一輪不再處理這個場地。
     */
    suspend fun abortExpired(gameId: Uuid): Boolean {
        val limit = settings.offlinePauseLimit
        if (!limit.isPositive()) return false
        // 倉庫沒有提供版本讀取時（例如自訂的倉庫），退回以讀到的對局值比對中止。
        val read = gameRepository.getGameVersionedOrNull(gameId)
        val game = (if (read != null) read.game else gameRepository.getGame(gameId)) ?: return false
        if (game.isMatchOver || game.offlinePauseElapsed < limit) return false
        val reasonId = GameAbortReasonIds.PLAYERS_OFFLINE
        val diagnostic = "Every human player was offline for ${game.offlinePauseElapsed}; the limit is $limit"
        if (read != null) {
            abortHandler.abortIfCurrent(basis = read, reasonId = reasonId, diagnostic = diagnostic)
        } else {
            abortHandler.abort(expectedGame = game, reasonId = reasonId, diagnostic = diagnostic)
        }
        return true
    }
}
