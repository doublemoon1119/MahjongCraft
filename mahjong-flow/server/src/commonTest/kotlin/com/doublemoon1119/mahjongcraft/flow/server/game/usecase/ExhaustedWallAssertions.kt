package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import kotlin.test.assertEquals

/**
 * 確認命令回報了寫入前局面的牌山已摸完，而且同一筆寫入只在 [before] 上掛上 [PendingGameTransition.ResolveExhaustedWall]。
 *
 * @receiver 保存受測對局的倉庫。
 * @param before 命令執行前的對局。
 * @param error 命令回報的錯誤。
 */
internal fun FakeGameRepository.assertExhaustedWallRecorded(before: Game, error: GameError) {
    assertEquals(GameError.WallExhausted(before.id, RoundDecisionBasis.of(before)), error)
    val revision = before.nextDecisionRevision()
    assertEquals(before.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(revision), decisionRevision = revision), peekGame(before.id))
}
