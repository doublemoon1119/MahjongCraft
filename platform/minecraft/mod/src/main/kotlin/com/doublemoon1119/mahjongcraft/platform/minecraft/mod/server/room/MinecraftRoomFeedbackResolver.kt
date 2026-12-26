package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback

/** 將 Minecraft Room 互動結果轉換成不含呈現方式的玩家回饋。 */
internal object MinecraftRoomFeedbackResolver {
    /**
     * 將加入 Room 的 [error] 轉成可呈現的回饋。
     *
     * @param error 加入房間操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun joinError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.RoomLayoutConflict -> MinecraftPlayerFeedback.RoomLayoutConflict
        is RoomError.ParticipantExcluded -> MinecraftPlayerFeedback.RoomParticipantExcluded
        is RoomError.PlayerAlreadyInAnotherGame -> MinecraftPlayerFeedback.PlayerAlreadyInGame
        else -> MinecraftPlayerFeedback.GameJoinFailed
    }

    /**
     * 依離開者是否為 [wasHost] 回傳解散或一般離開回饋。
     *
     * @param wasHost 離開者是否為房主。
     * @return 房主離開時為解散回饋，否則為一般離開回饋。
     */
    fun successfulLeave(wasHost: Boolean): MinecraftPlayerFeedback = if (wasHost) {
        MinecraftPlayerFeedback.GameDissolved
    } else {
        MinecraftPlayerFeedback.GameLeft
    }

    /**
     * 將切換準備狀態的 [error] 轉成可呈現的回饋。
     *
     * @param error 準備狀態操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun readyError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.RoomNotFound, is RoomError.PlayerNotInRoom -> MinecraftPlayerFeedback.PlayerNotInGame
        else -> MinecraftPlayerFeedback.GameJoinFailed
    }

    /**
     * 將開始遊戲的 [error] 轉成可呈現的回饋。
     *
     * @param error 開始遊戲操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun startError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.RoomLayoutConflict -> MinecraftPlayerFeedback.RoomLayoutConflict
        is RoomError.NotHost -> MinecraftPlayerFeedback.NotGameHost
        is RoomError.RoomPlayerCountInvalid -> MinecraftPlayerFeedback.InvalidPlayerCount
        is RoomError.RoomNotReadyToStart -> MinecraftPlayerFeedback.NotAllPlayersReady
        else -> MinecraftPlayerFeedback.GameStartFailed
    }

    /**
     * 將新增 AI 玩家的 [error] 轉成可呈現的回饋。
     *
     * @param error 新增 AI 操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun addAiError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.RoomLayoutConflict -> MinecraftPlayerFeedback.RoomLayoutConflict
        is RoomError.NotHost -> MinecraftPlayerFeedback.NotGameHost
        is RoomError.RoomIsFull -> MinecraftPlayerFeedback.GameFull
        is RoomError.UnknownAiStrategy -> MinecraftPlayerFeedback.AiStrategyNotFound
        is RoomError.AiStrategyNotForRule -> MinecraftPlayerFeedback.AiStrategyNotForRule
        else -> MinecraftPlayerFeedback.AddAiFailed
    }

    /**
     * 將剔除玩家的 [error] 轉成可呈現的回饋。
     *
     * @param error 踢除成員操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun kickError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.ExclusionListFull -> MinecraftPlayerFeedback.RoomExclusionListFull
        is RoomError.RoomLayoutConflict -> MinecraftPlayerFeedback.RoomLayoutConflict
        is RoomError.NotHost -> MinecraftPlayerFeedback.NotGameHost
        is RoomError.PlayerNotInRoom -> MinecraftPlayerFeedback.PlayerNotInGame
        is RoomError.HostCannotKickSelf -> MinecraftPlayerFeedback.CannotKickSelf
        else -> MinecraftPlayerFeedback.KickFailed
    }

    /**
     * 將更換 AI 策略的 [error] 轉成可呈現的回饋。
     *
     * @param error 策略變更操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun changeAiStrategyError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.NotHost -> MinecraftPlayerFeedback.NotGameHost
        is RoomError.PlayerNotInRoom -> MinecraftPlayerFeedback.PlayerNotInGame
        is RoomError.NotAiPlayer -> MinecraftPlayerFeedback.TargetNotAi
        is RoomError.UnknownAiStrategy -> MinecraftPlayerFeedback.AiStrategyNotFound
        is RoomError.AiStrategyNotForRule -> MinecraftPlayerFeedback.AiStrategyNotForRule
        else -> MinecraftPlayerFeedback.ChangeAiStrategyFailed
    }

    /**
     * 將變更遊戲設定的 [error] 轉成可呈現的回饋。
     *
     * @param error 設定變更操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun updateConfigError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.RoomLayoutConflict -> MinecraftPlayerFeedback.RoomLayoutConflict
        is RoomError.NotHost -> MinecraftPlayerFeedback.NotGameHost
        else -> MinecraftPlayerFeedback.ChangeGameConfigFailed
    }

    /**
     * 將解除排除的 [error] 轉成可呈現的回饋。
     *
     * @param error 解除排除操作回傳的錯誤。
     * @return 對應的玩家回饋。
     */
    fun allowRejoiningError(error: RoomError): MinecraftPlayerFeedback = when (error) {
        is RoomError.NotHost -> MinecraftPlayerFeedback.NotGameHost
        is RoomError.RoomNotFound -> MinecraftPlayerFeedback.PlayerNotInAnyGame
        else -> MinecraftPlayerFeedback.RoomLayoutConflict
    }
}
