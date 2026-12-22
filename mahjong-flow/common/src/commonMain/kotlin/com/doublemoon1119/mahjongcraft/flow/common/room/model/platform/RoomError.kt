package com.doublemoon1119.mahjongcraft.flow.common.room.model.platform

import com.doublemoon1119.mahjongcraft.flow.common.error.ApplicationError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import kotlin.uuid.Uuid

/**
 * 與房間操作相關的應用層錯誤定義。
 *
 * 涵蓋所有房間相關 use case 中可能出現的業務邏輯錯誤情境，供 [Outcome] 的錯誤型別使用。
 *
 * 每種錯誤皆包含足夠的上下文資訊（如 roomId、playerId），
 * 方便呼叫端進行細緻的錯誤處理或使用者提示。
 */
@MahjongCraftPlatformApi
sealed interface RoomError : ApplicationError {
    /**
     * 暫時排除名單已滿，須先解除部分排除才可加入新記錄。
     *
     * @property roomId 欲更新的房間。
     */
    @MahjongCraftPlatformApi
    data class ExclusionListFull(val roomId: Uuid) : RoomError

    /**
     * 變更後的名冊無法維持既有成員的固定位置。
     *
     * @property roomId 正在操作的房間。
     */
    @MahjongCraftPlatformApi
    data class RoomLayoutConflict(val roomId: Uuid) : RoomError

    /**
     * 參與者被房主暫時排除，須先允許重新加入。
     *
     * @property roomId 欲加入的房間。
     */
    @MahjongCraftPlatformApi
    data class ParticipantExcluded(val roomId: Uuid) : RoomError

    /**
     * 找不到指定的房間。
     *
     * @property roomId 欲操作的房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class RoomNotFound(val roomId: Uuid) : RoomError

    /**
     * 房間已經存在，無法重複創建。
     *
     * @property roomId 已存在的房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class RoomAlreadyExists(val roomId: Uuid) : RoomError

    /**
     * 目標玩家不在指定的房間內。
     *
     * @property playerId 目標玩家 Uuid。
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class PlayerNotInRoom(val playerId: Uuid, val roomId: Uuid) : RoomError

    /**
     * 玩家已在房間內，無法重複加入。
     *
     * @property playerId 玩家 Uuid。
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class PlayerAlreadyInRoom(val playerId: Uuid, val roomId: Uuid) : RoomError

    /**
     * 玩家已參與另一個場地的房間或對局，無法同時加入目前房間。
     *
     * @property playerId 玩家 Uuid。
     * @property venueId 玩家目前占用的場地 Uuid。
     */
    @MahjongCraftPlatformApi
    data class PlayerAlreadyInAnotherGame(val playerId: Uuid, val venueId: Uuid) : RoomError

    /**
     * 房間人數已滿，無法再加入新成員。
     *
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class RoomIsFull(val roomId: Uuid) : RoomError

    /**
     * 操作者不具備房主權限。
     *
     * @property playerId 發起操作的玩家 Uuid。
     */
    @MahjongCraftPlatformApi
    data class NotHost(val playerId: Uuid) : RoomError

    /**
     * 房主不能對自己執行踢出操作。
     *
     * @property playerId 房主玩家的 Uuid。
     */
    @MahjongCraftPlatformApi
    data class HostCannotKickSelf(val playerId: Uuid) : RoomError

    /**
     * 房間目前人數不落在規則配置允許的區間內（對應 [Room.isPlayerCountValid] 為 false）。
     *
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class RoomPlayerCountInvalid(val roomId: Uuid) : RoomError

    /**
     * 房間人數符合規則限制，但仍有除房主外的玩家尚未準備完成。
     *
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class RoomNotReadyToStart(val roomId: Uuid) : RoomError

    /**
     * 該識別碼對應的遊戲已在進行中，無法建立新房間或重複開局。
     *
     * @property roomId 房間（同時也是對應遊戲）的 Uuid。
     */
    @MahjongCraftPlatformApi
    data class GameAlreadyInProgress(val roomId: Uuid) : RoomError

    /**
     * 目標玩家在房間內，但不是 AI，無法變更 AI 策略。
     *
     * @property playerId 目標玩家 Uuid。
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class NotAiPlayer(val playerId: Uuid, val roomId: Uuid) : RoomError

    /**
     * 指定的 AI 策略沒有登記。不保留送來的 key，因為它可能是任意長度的輸入。
     *
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class UnknownAiStrategy(val roomId: Uuid) : RoomError

    /**
     * 指定的 AI 策略已登記，但不適用房間目前的規則。
     *
     * @property roomId 房間 Uuid。
     */
    @MahjongCraftPlatformApi
    data class AiStrategyNotForRule(val roomId: Uuid) : RoomError

    /**
     * 規則在開局時違反契約，例如局前流程需要玩家選擇卻沒有時間設定。沒有開局，房間保持原狀。
     *
     * @property roomId 房間 Uuid。
     * @property reasonId 可公開的原因識別碼。
     */
    @MahjongCraftPlatformApi
    data class StartRejectedByRule(val roomId: Uuid, val reasonId: String) : RoomError
}
