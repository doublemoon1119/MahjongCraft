package com.doublemoon1119.mahjongcraft.platform.minecraft.text

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigInputProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomSettingDetails
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation.RoomInvitationObstacle
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import kotlin.uuid.Uuid

/**
 * Minecraft 玩家完成麻將操作後收到的一次性回饋語意。
 *
 * 此模型只描述發生的結果與呈現該結果所需的資料，不攜帶 translation key、重要程度或 chat、title、HUD 等顯示位置。
 * 這些資訊會限制不同 Minecraft 版本能採用的呈現能力，因此由各版本 adapter 自行映射。
 * 例如 1.20.1 可以將 [GameAlreadyStarted] 顯示於 chat，未來版本則可同時顯示新版 bar 並播放音效，Room／Game 呼叫端不需要改動：
 *
 * ```kotlin
 * feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.GameAlreadyStarted)
 *
 * // 1.20.1 adapter
 * GameAlreadyStarted -> player.sendMessage(Text.translatable(GAME_ALREADY_STARTED_KEY), true)
 *
 * // future-version adapter
 * GameAlreadyStarted -> {
 *     player.showNewBar(localizedText)
 *     player.playConfirmationSound()
 * }
 * ```
 *
 * 不屬於此模型的內容：
 *
 * - 持續存在的 HUD 狀態，由 snapshot／client store 驅動。
 * - 需要玩家回答的動作詢問，使用具備識別碼、合法動作與逾時資訊的 request／response 協議。
 * - 輪到自己、可執行動作、決策倒數等狀態，由房間等待室 GUI（`RoomScreen`）與對局操作 HUD 呈現。
 *
 * 回饋都是一次性訊息：
 *
 * - 指令明確要求的輸出，例如 [ShowHand]／[ShowGameConfig]。
 * - 操作被拒絕的原因，例如 [NotYourTurn]／[IllegalGameAction]／[GameJoinFailed]／[KickFailed]。
 * - 遊戲建立、加入、離開與設定變更的結果，例如 [GameCreated]／[ReadyToggled]／[AiStrategyChanged]／[GameConfigChanged]。
 *
 * 捨牌、摸牌這類高頻操作的回饋建議走 action bar 而非聊天欄，避免洗版。實際呈現方式由各 Minecraft 版本 adapter 決定。
 */
sealed interface MinecraftPlayerFeedback {
    /** 對局已開始，玩家無法中途加入。 */
    data object GameAlreadyStarted : MinecraftPlayerFeedback

    /**
     * 已建立麻將遊戲。
     *
     * @property location 麻將桌所在位置。理論上一定查得到，查不到時（例如位置索引與方塊實體出現
     *   競態）呈現端會退回不含位置的純文字訊息，不影響「已建立」這件事本身的通知。
     */
    data class GameCreated(val location: TableLocation?) : MinecraftPlayerFeedback

    /** 已加入麻將遊戲。 */
    data object GameJoined : MinecraftPlayerFeedback

    /** 玩家不在指定麻將遊戲中。 */
    data object PlayerNotInGame : MinecraftPlayerFeedback

    /** 玩家目前不屬於任何麻將遊戲。 */
    data object PlayerNotInAnyGame : MinecraftPlayerFeedback

    /** 對局進行中禁止主動離開。 */
    data object GameLeaveDeniedWhilePlaying : MinecraftPlayerFeedback

    /** 房主已解散麻將遊戲。 */
    data object GameDissolved : MinecraftPlayerFeedback

    /** 玩家已離開麻將遊戲。 */
    data object GameLeft : MinecraftPlayerFeedback

    /** 離開麻將遊戲失敗。 */
    data object GameLeaveFailed : MinecraftPlayerFeedback

    /** 玩家已參與另一場麻將遊戲。 */
    data object PlayerAlreadyInGame : MinecraftPlayerFeedback

    /** 加入麻將遊戲失敗。 */
    data object GameJoinFailed : MinecraftPlayerFeedback

    /**
     * 已切換準備狀態。
     *
     * @property isReady 切換後是否為已準備。
     */
    data class ReadyToggled(val isReady: Boolean) : MinecraftPlayerFeedback

    /** 遊戲主持人不參與準備機制，開局請直接使用開始對局的操作。 */
    data object HostReadyNotRequired : MinecraftPlayerFeedback

    /** 只有遊戲主持人可以開始對局。 */
    data object NotGameHost : MinecraftPlayerFeedback

    /** 目前人數不符合規則限制的人數區間，無法開始對局。 */
    data object InvalidPlayerCount : MinecraftPlayerFeedback

    /** 還有玩家尚未準備好，無法開始對局。 */
    data object NotAllPlayersReady : MinecraftPlayerFeedback

    /** 開始遊戲失敗。 */
    data object GameStartFailed : MinecraftPlayerFeedback

    /** 房間設定的規則目前無法在麻將桌上使用，設定未套用或無法開始對局。 */
    data object RuleUnavailable : MinecraftPlayerFeedback

    /** 伺服器設定沒有開放房間設定的規則，設定未套用或無法開始對局。 */
    data object RuleNotOpen : MinecraftPlayerFeedback

    /** 送來的房間設定包含房間畫面無法產生的內容，未套用。 */
    data object GameConfigInvalid : MinecraftPlayerFeedback

    /** 指定的 AI 策略沒有登記。 */
    data object AiStrategyNotFound : MinecraftPlayerFeedback

    /** 指定的 AI 策略不適用房間目前的規則。 */
    data object AiStrategyNotForRule : MinecraftPlayerFeedback

    /** 房主尚未解除此房間的暫時排除。 */
    data object RoomParticipantExcluded : MinecraftPlayerFeedback

    /** 暫時排除名單已滿，必須先解除部分排除。 */
    data object RoomExclusionListFull : MinecraftPlayerFeedback

    /** 房間已變更，或這次操作無法保留既有外部成員的實際席位。 */
    data object RoomLayoutConflict : MinecraftPlayerFeedback

    /** 開局前不能確認已綁定角色仍在指定席位或仍可參加。 */
    data object SeatedParticipantUnavailable : MinecraftPlayerFeedback

    /** 指定的麻將桌不存在，或已超出目前可互動的範圍。 */
    data object TableNotReachable : MinecraftPlayerFeedback

    /**
     * 部分非 AI 成員（含房主）目前離線或距離桌子太遠，無法開始對局。兩份清單依情況可能同時有內容。
     *
     * @property offlinePlayerIds 目前離線的成員 Uuid。
     * @property distantPlayerIds 目前在線、但距離桌子太遠的成員 Uuid。
     */
    data class StartBlockedByPlayers(
        val offlinePlayerIds: List<Uuid>,
        val distantPlayerIds: List<Uuid>,
    ) : MinecraftPlayerFeedback

    /** 依房間選項排出的牌桌放不下所有的牌，例如牌牆超出桌面，無法開始對局。 */
    data object StartBlockedByTableLayout : MinecraftPlayerFeedback

    /** 桌面上方第一層有方塊擋住牌、牌牆或骰子，無法開始對局。 */
    data object StartBlockedByTableSpace : MinecraftPlayerFeedback

    /**
     * 已新增 AI 玩家。
     *
     * @property strategyKey 該 AI 實際使用的策略登記 key，供呈現端顯示策略名稱。
     */
    data class AiAdded(val strategyKey: String) : MinecraftPlayerFeedback

    /** 新增 AI 玩家失敗。 */
    data object AddAiFailed : MinecraftPlayerFeedback

    /** 遊戲人數已滿，無法再新增 AI 玩家。 */
    data object GameFull : MinecraftPlayerFeedback

    /**
     * 收到房主的房間邀請。
     *
     * @property invitationId 邀請的識別碼，加入按鈕使用。
     * @property hostName 房主的名稱。
     * @property ruleModuleId 房間的規則。
     * @property tableLocation 牌桌位置。
     * @property inOtherDimension 牌桌是否在收件玩家目前維度以外的維度。
     * @property teleports 離牌桌太遠時，加入是否會傳送到牌桌旁。
     */
    data class RoomInvitationReceived(
        val invitationId: Uuid,
        val hostName: String,
        val ruleModuleId: String,
        val tableLocation: TableLocation,
        val inOtherDimension: Boolean,
        val teleports: Boolean,
    ) : MinecraftPlayerFeedback

    /**
     * 已送出房間邀請（房主視角）。
     *
     * @property playerName 被邀請玩家的名稱。
     */
    data class RoomInvitationSent(val playerName: String) : MinecraftPlayerFeedback

    /**
     * 目前不能邀請這位玩家，沒有送出（房主視角）。
     *
     * @property playerName 玩家名稱。
     * @property obstacle 不能邀請的原因。
     */
    data class RoomInvitationRefused(val playerName: String, val obstacle: RoomInvitationObstacle) : MinecraftPlayerFeedback

    /** 要邀請的玩家不在線上（房主視角）。 */
    data object RoomInvitationPlayerOffline : MinecraftPlayerFeedback

    /** 房間已滿，不能邀請或以邀請加入。 */
    data object RoomInvitationRoomFull : MinecraftPlayerFeedback

    /** 邀請已過期、用過或不存在。 */
    data object RoomInvitationExpired : MinecraftPlayerFeedback

    /** 邀請的房間已經解散。 */
    data object RoomInvitationRoomGone : MinecraftPlayerFeedback

    /**
     * 離牌桌太遠，沒有加入。邀請仍然有效。
     *
     * @property tableLocation 牌桌位置。
     * @property distance 到牌桌的距離，以格為單位。牌桌在另一個維度時為 null。
     */
    data class RoomInvitationTooFar(val tableLocation: TableLocation, val distance: Int?) : MinecraftPlayerFeedback

    /** 牌桌旁沒有可以安全站立的位置，沒有加入也沒有傳送。 */
    data object RoomInvitationNoSafePlace : MinecraftPlayerFeedback

    /** 已將指定玩家移出遊戲（房主視角）。 */
    data object PlayerKicked : MinecraftPlayerFeedback

    /** 已被遊戲主持人移出遊戲（被踢玩家視角）。 */
    data object KickedFromGame : MinecraftPlayerFeedback

    /** 房主不能將自己移出遊戲。 */
    data object CannotKickSelf : MinecraftPlayerFeedback

    /** 將玩家移出遊戲失敗。 */
    data object KickFailed : MinecraftPlayerFeedback

    /**
     * 已更換 AI 策略。
     *
     * @property aiSequence 該 AI 目前在房間內的顯示序號，供呈現端指出換的是哪一個 AI。
     * @property oldStrategyKey 更換前的策略登記 key。
     * @property newStrategyKey 更換後的策略登記 key。
     */
    data class AiStrategyChanged(
        val aiSequence: Int,
        val oldStrategyKey: String,
        val newStrategyKey: String,
    ) : MinecraftPlayerFeedback

    /**
     * 房間改成 AI 的策略不適用的規則，那位 AI 已改用新規則的預設策略。
     *
     * @property aiName AI 的名稱，或沒有自訂名稱時的編號。
     * @property aiNameTranslationKey 由客戶端翻譯的角色名稱，有值時取代 [aiName]。
     * @property oldStrategyKey 不適用新規則的策略。
     * @property newStrategyKey 改用的策略。
     * @property ruleModuleId 房間的新規則。
     */
    data class AiStrategyReplaced(
        val aiName: String,
        val aiNameTranslationKey: String?,
        val oldStrategyKey: String,
        val newStrategyKey: String,
        val ruleModuleId: String,
    ) : MinecraftPlayerFeedback

    /** 目標玩家不是 AI，無法更換策略。 */
    data object TargetNotAi : MinecraftPlayerFeedback

    /** 更換 AI 策略失敗。 */
    data object ChangeAiStrategyFailed : MinecraftPlayerFeedback

    /**
     * 已變更遊戲設定。呈現端可以將 [oldConfigJson]／[newConfigJson] 解析、轉換成 hover 顯示 TOML、
     * 點擊複製 JSON 的可互動文字。攜帶已序列化字串而非設定領域物件，是因為序列化需要的
     * `NetworkDtoRegistries`／`Json` 屬於協定格式模組（`mahjong-format-protocol`），這個模組不依賴該層。
     *
     * @property oldConfigJson 變更前設定的 JSON 序列化文字。
     * @property newConfigJson 變更後設定的 JSON 序列化文字。
     */
    data class GameConfigChanged(val oldConfigJson: String, val newConfigJson: String) : MinecraftPlayerFeedback

    /**
     * 提供的新設定與目前設定相同，操作本身仍算成功（冪等），呈現端不應顯示成「舊設定 → 新設定」。
     *
     * @property configJson 目前設定的 JSON 序列化文字。
     */
    data class GameConfigUnchanged(val configJson: String) : MinecraftPlayerFeedback

    /** 變更遊戲設定失敗。 */
    data object ChangeGameConfigFailed : MinecraftPlayerFeedback

    /**
     * 顯示所在麻將遊戲目前的設定。呈現端可將 [configJson] 組成可 hover 顯示 TOML、點擊開啟設定編輯
     * 畫面的可互動文字。
     *
     * @property configJson 目前設定的 JSON 序列化文字。
     */
    data class ShowGameConfig(val configJson: String) : MinecraftPlayerFeedback

    /** 還沒輪到該玩家的回合。 */
    data object NotYourTurn : MinecraftPlayerFeedback

    /** 玩家已逾時，後續操作交由伺服器自動處理。 */
    data object ForcedAutoPlayActive : MinecraftPlayerFeedback

    /** 該動作在目前桌況下不合法。 */
    data object IllegalGameAction : MinecraftPlayerFeedback

    /**
     * 牌已摸完，無法再摸牌。
     *
     * @property ruleModuleId 這局採用的規則模組 ID，決定牌堆的說法。找不到對局時為 null。
     */
    data class WallExhausted(val ruleModuleId: String?) : MinecraftPlayerFeedback

    /** 目前規則不支援這個動作。 */
    data object UnsupportedGameAction : MinecraftPlayerFeedback

    /** 送出的規則選擇不符合規則，例如選了不同花色的牌。 */
    data object InvalidRuleDecisionSubmission : MinecraftPlayerFeedback

    /** 桌面正在播放呈現動畫（例如擲骰），暫時無法送出操作，請稍候再試。 */
    data object TableAnimationBusy : MinecraftPlayerFeedback

    /** 送出操作時看到的局面已被換掉，操作沒有生效，請重新操作。 */
    data object TableChanged : MinecraftPlayerFeedback

    /** 世界暫停中（例如凍結），對局不推進，操作沒有生效，請稍候再試。 */
    data object WorldPaused : MinecraftPlayerFeedback

    /**
     * 對局因無法安全繼續而提前終止。
     *
     * @property reasonId 平台提供的終止原因識別碼。呈現端應將未知值降級為通用文字。
     */
    data class MatchAborted(val reasonId: String) : MinecraftPlayerFeedback

    /**
     * 顯示玩家目前的手牌、副露與可執行的特殊動作，供 `/mahjongcraft game hand` 使用。
     *
     * @property ruleModuleId 這局採用的規則模組 ID，決定動作用語。
     * @property standingTiles 立牌（含剛摸到的牌）的牌面與外觀。
     * @property melds 副露，每組依顯示順序列出本人可讀的牌面。
     * @property turnStatus 目前是否輪到自己／有資格回應／純粹等待，決定 [legalActions] 為空時要顯示
     *   哪一種提示（例如區分「輪到你但沒有特殊動作」與「還沒輪到你」，避免誤導玩家以為隨時都能
     *   `discard`）。
     * @property legalActions 目前可執行的特殊動作清單（不含永遠合法的捨牌），
     *   與 [LegalActionValidator] 既有的「空清單不代表
     *   不能捨牌」慣例一致。每個項目額外帶上該動作涉及的牌面（可能為 null），且與
     *   `/mahjongcraft game action` 指令 Tab 補全候選項目使用同一份查詢結果、同一個順序。
     * @property ruleDecision 規則目前要玩家回答的選擇。沒有時為 null。
     */
    data class ShowHand(
        val ruleModuleId: String,
        val standingTiles: List<TileFaceView>,
        val melds: List<List<TileFaceView>>,
        val turnStatus: GameTurnStatus,
        val legalActions: List<Pair<GameAction, TileFaceView?>>,
        val ruleDecision: RuleDecisionQuestion?,
    ) : MinecraftPlayerFeedback

    /** 目前沒有需要玩家回答的規則選擇。 */
    data object NoOpenRuleDecision : MinecraftPlayerFeedback

    /**
     * 指令回答規則選擇的輸入不符合目前的選擇，沒有送出。
     *
     * @property problem 不符合的原因。
     */
    data class RuleDecisionInputRejected(val problem: RuleDecisionInputProblem) : MinecraftPlayerFeedback

    /**
     * 房主已允許一位被排除的參與者重新加入。
     *
     * @property name 參與者的名稱。
     * @property nameTranslationKey 名稱的翻譯鍵，有值時取代 [name]。
     */
    data class RejoinAllowed(val name: String, val nameTranslationKey: String?) : MinecraftPlayerFeedback

    /**
     * 房主已解除全部排除。
     *
     * @property count 原本被排除的人數。
     */
    data class RejoinAllowedForAll(val count: Int) : MinecraftPlayerFeedback

    /** 房間目前沒有被排除的參與者。 */
    data object NoExcludedParticipants : MinecraftPlayerFeedback

    /**
     * 指令指定的對象不在排除名單上。
     *
     * @property token 輸入的文字。
     */
    data class ExcludedParticipantNotFound(val token: String) : MinecraftPlayerFeedback

    /**
     * 指令修改房間設定的輸入不能套用，設定保持不變。
     *
     * @property problem 不能套用的原因。
     */
    data class RoomConfigInputRejected(val problem: RoomConfigInputProblem) : MinecraftPlayerFeedback

    /**
     * 指令要求顯示的一個房間設定。
     *
     * @property setting 設定的說明、目前的值與可以輸入的值。
     */
    data class ShowRoomSetting(val setting: RoomSettingDetails) : MinecraftPlayerFeedback
}
