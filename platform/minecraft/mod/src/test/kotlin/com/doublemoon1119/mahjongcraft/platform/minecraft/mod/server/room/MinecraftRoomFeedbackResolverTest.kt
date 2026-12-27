package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** [MinecraftRoomFeedbackResolver] 的回饋路由測試。 */
class MinecraftRoomFeedbackResolverTest {
    /** 玩家已在其他遊戲時應使用明確回饋。 */
    @Test
    fun `player membership conflict uses already in game feedback`() {
        val feedback = MinecraftRoomFeedbackResolver.joinError(
            error = RoomError.PlayerAlreadyInAnotherGame(Uuid.random(), Uuid.random()),
        )

        assertEquals(MinecraftPlayerFeedback.PlayerAlreadyInGame, feedback)
    }

    /** 其他加入錯誤應使用通用失敗回饋，避免暴露內部錯誤種類。 */
    @Test
    fun `other join errors use generic failure feedback`() {
        val feedback = MinecraftRoomFeedbackResolver.joinError(
            error = RoomError.RoomNotFound(Uuid.random()),
        )

        assertEquals(MinecraftPlayerFeedback.GameJoinFailed, feedback)
    }

    /** 策略不適用房間規則時，新增與更換 AI 策略都說明原因。 */
    @Test
    fun `a strategy for another rule has its own feedback`() {
        val error = RoomError.AiStrategyNotForRule(Uuid.random())

        assertEquals(MinecraftPlayerFeedback.AiStrategyNotForRule, MinecraftRoomFeedbackResolver.addAiError(error))
        assertEquals(MinecraftPlayerFeedback.AiStrategyNotForRule, MinecraftRoomFeedbackResolver.changeAiStrategyError(error))
    }

    /** 解除排除失敗時說明操作者不是房主，或房間已經不在。 */
    @Test
    fun `allow errors tell a guest from a missing room`() {
        assertEquals(MinecraftPlayerFeedback.NotGameHost, MinecraftRoomFeedbackResolver.allowRejoiningError(RoomError.NotHost(Uuid.random())))
        assertEquals(MinecraftPlayerFeedback.PlayerNotInAnyGame, MinecraftRoomFeedbackResolver.allowRejoiningError(RoomError.RoomNotFound(Uuid.random())))
    }

    /** 房主成功離開時應回饋遊戲解散。 */
    @Test
    fun `host leave uses game dissolved feedback`() {
        assertEquals(
            expected = MinecraftPlayerFeedback.GameDissolved,
            actual = MinecraftRoomFeedbackResolver.successfulLeave(wasHost = true),
        )
    }

    /** 非房主成功離開時應使用一般離開回饋。 */
    @Test
    fun `member leave uses game left feedback`() {
        assertEquals(
            expected = MinecraftPlayerFeedback.GameLeft,
            actual = MinecraftRoomFeedbackResolver.successfulLeave(wasHost = false),
        )
    }
}
