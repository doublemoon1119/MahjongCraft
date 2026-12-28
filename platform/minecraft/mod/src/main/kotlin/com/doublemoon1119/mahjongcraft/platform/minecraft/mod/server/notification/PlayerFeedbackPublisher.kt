package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.ai.AiStrategyDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.text.v0.BuiltInRuleWordingIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.room.RoomConfigScreenCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.player.ServerPlayerIdentityStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.bracketedInteractiveLabel
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.displayText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.gameConfigPresentationText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.roomSettingValuesText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.toDisplayText
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.MinecraftRoomScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomConfigInputProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.RoomSettingDetails
import com.doublemoon1119.mahjongcraft.platform.minecraft.rule.RuleModuleDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.GameTurnStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionInputProblem
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionQuestion
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleWordingRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.minecraftAbortReasonTranslationKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistry
import kotlinx.coroutines.launch
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import net.minecraft.network.chat.MutableComponent
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * 使用 Minecraft 呈現一次性玩家回饋。
 *
 * - 目前所有回饋都轉成本地化的聊天訊息。
 * - 每個 `when` 分支可執行零到多個版本特有的效果，不要求回饋與 translation key 一對一。
 * - 其他版本能使用新的 bar、title、音效或多種效果並行時，可以在自己的實作中重新解釋同一個 [MinecraftPlayerFeedback]，
 *   不必讓共用模型列出所有版本 UI API 的聯集。
 *
 * @property serverHolder 目前伺服器與有效收件玩家。
 * @property playerIdentities 真人最後已知普通名稱來源。
 * @property aiStrategyDisplayNames AI 策略的顯示名稱註冊表。
 * @property ruleNames 規則模組的顯示名稱註冊表。
 * @property actionVocabulary 規則動作的用語註冊表。
 * @property exhaustiveDrawReasonDisplayNames 流局原因的顯示名稱註冊表。
 * @property ruleWordings 依規則選擇共用文字說法的註冊表。
 * @property ruleDecisionDisplayNames 規則選擇步驟與選項的顯示名稱註冊表。
 * @property tileDisplayNames 牌種的顯示名稱註冊表。
 * @property tileAssetRegistry 牌面資產註冊表。
 * @property tileEmojiRegistry 聊天牌面圖示註冊表。
 * @property gameConfigFormatter 遊戲設定的聊天文字格式化器。
 * @property scope 玩家回饋工作的伺服器作用域。
 * @property dispatchers 伺服器主執行緒排程。
 */
class PlayerFeedbackPublisher(
    private val serverHolder: ServerHolder,
    private val playerIdentities: ServerPlayerIdentityStore,
    private val aiStrategyDisplayNames: AiStrategyDisplayNameRegistry,
    private val ruleNames: RuleModuleDisplayNameRegistry,
    private val actionVocabulary: GameActionVocabularyRegistry,
    private val exhaustiveDrawReasonDisplayNames: ExhaustiveDrawReasonDisplayNameRegistry,
    private val ruleWordings: RuleWordingRegistry,
    private val ruleDecisionDisplayNames: RuleDecisionDisplayNameRegistry,
    private val tileDisplayNames: TileDisplayNameRegistry,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val tileEmojiRegistry: TileEmojiRegistry,
    private val gameConfigFormatter: GameConfigTextFormatter,
    private val scope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatchers,
) : MinecraftPlayerFeedbackPublisher,
    ImmediatePlayerFeedback {
    /** 記錄包含大量 hover 資訊的正式回饋原始資料。 */
    private val logger = mahjongCraftLogger(PlayerFeedbackPublisher::class)

    /**
     * 切換至 server thread，並在玩家仍在線時傳送目前版本選定的回饋。
     *
     * @param playerId 回饋目標玩家 UUID。
     * @param feedback 要呈現的一次性玩家回饋。
     */
    override fun publish(playerId: Uuid, feedback: MinecraftPlayerFeedback) {
        if (serverHolder.current() == null) return
        scope.launch(dispatchers.main) {
            val player = serverHolder.findPlayer(playerId) ?: return@launch
            deliver(player, playerId, feedback)
        }
    }

    override fun publishNow(server: MinecraftServer, playerId: Uuid, feedback: MinecraftPlayerFeedback) {
        val player = server.playerList.getPlayer(playerId.toJavaUuid()) ?: return
        deliver(player, playerId, feedback)
    }

    /**
     * 依目前版本選定的方式把回饋送給 [player]。在伺服器主執行緒呼叫。
     *
     * @param player 在線的目標玩家。
     * @param playerId 目標玩家 UUID，診斷記錄使用。
     * @param feedback 要呈現的一次性玩家回饋。
     */
    private fun deliver(player: ServerPlayer, playerId: Uuid, feedback: MinecraftPlayerFeedback) {
        when (feedback) {
            MinecraftPlayerFeedback.GameAlreadyStarted ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.GAME_ALREADY_STARTED), true)
            is MinecraftPlayerFeedback.GameCreated -> {
                feedback.location?.let { location ->
                    logger.trace(
                        "Game-created hover playerId={} dimension={} position=({}, {}, {})",
                        playerId,
                        location.dimensionId,
                        location.x,
                        location.y,
                        location.z,
                    )
                }
                player.sendSystemMessage(gameCreatedMessage(feedback.location))
            }
            MinecraftPlayerFeedback.GameJoined ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.GAME_JOINED))
            MinecraftPlayerFeedback.PlayerNotInGame ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.PLAYER_NOT_IN_GAME), true)
            MinecraftPlayerFeedback.PlayerNotInAnyGame ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.PLAYER_NOT_IN_ANY_GAME), true)
            MinecraftPlayerFeedback.GameLeaveDeniedWhilePlaying ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.GAME_LEAVE_DENIED_WHILE_PLAYING), true)
            MinecraftPlayerFeedback.GameDissolved ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.GAME_DISSOLVED))
            MinecraftPlayerFeedback.GameLeft ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.GAME_LEFT))
            MinecraftPlayerFeedback.GameLeaveFailed ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.GAME_LEAVE_FAILED), true)
            MinecraftPlayerFeedback.PlayerAlreadyInGame ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.PLAYER_ALREADY_IN_GAME), true)
            MinecraftPlayerFeedback.GameJoinFailed ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.GAME_JOIN_FAILED), true)
            is MinecraftPlayerFeedback.ReadyToggled ->
                player.sendSystemMessage(readyToggledMessage(feedback.isReady))
            MinecraftPlayerFeedback.HostReadyNotRequired ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.HOST_READY_NOT_REQUIRED), true)
            MinecraftPlayerFeedback.NotGameHost ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.NOT_GAME_HOST), true)
            MinecraftPlayerFeedback.InvalidPlayerCount ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.INVALID_PLAYER_COUNT), true)
            MinecraftPlayerFeedback.NotAllPlayersReady ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.NOT_ALL_PLAYERS_READY), true)
            MinecraftPlayerFeedback.GameStartFailed ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.GAME_START_FAILED), true)
            MinecraftPlayerFeedback.RuleUnavailable ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.RULE_UNAVAILABLE), true)
            MinecraftPlayerFeedback.RuleNotOpen ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.RULE_NOT_OPEN), true)
            MinecraftPlayerFeedback.GameConfigInvalid ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.GAME_CONFIG_INVALID), true)
            MinecraftPlayerFeedback.AiStrategyNotFound ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.AI_STRATEGY_NOT_FOUND), true)
            MinecraftPlayerFeedback.RoomExclusionListFull -> player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_EXCLUSION_LIST_FULL), true)
            MinecraftPlayerFeedback.RoomParticipantExcluded ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_PARTICIPANT_EXCLUDED), true)
            MinecraftPlayerFeedback.RoomLayoutConflict ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_LAYOUT_CONFLICT), true)
            MinecraftPlayerFeedback.SeatedParticipantUnavailable ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.SEATED_PARTICIPANT_UNAVAILABLE), true)
            MinecraftPlayerFeedback.TableNotReachable ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.TABLE_NOT_REACHABLE), true)
            is MinecraftPlayerFeedback.StartBlockedByPlayers ->
                player.displayClientMessage(startBlockedByPlayersMessage(feedback), true)
            MinecraftPlayerFeedback.StartBlockedByTableLayout ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.START_BLOCKED_TABLE_LAYOUT).withStyle(ChatFormatting.RED))
            MinecraftPlayerFeedback.StartBlockedByTableSpace ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.START_BLOCKED_TABLE_SPACE).withStyle(ChatFormatting.RED))
            is MinecraftPlayerFeedback.AiAdded ->
                player.sendSystemMessage(aiAddedMessage(feedback.strategyKey))
            MinecraftPlayerFeedback.AddAiFailed ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ADD_AI_FAILED), true)
            MinecraftPlayerFeedback.GameFull ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.GAME_FULL), true)
            is MinecraftPlayerFeedback.RoomInvitationReceived ->
                player.sendSystemMessage(roomInvitationMessage(feedback))
            is MinecraftPlayerFeedback.RoomInvitationSent ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_SENT, feedback.playerName))
            is MinecraftPlayerFeedback.RoomInvitationRefused -> player.displayClientMessage(
                Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_REFUSED, feedback.playerName, Component.translatable(feedback.obstacle.translationKey)),
                true,
            )
            MinecraftPlayerFeedback.RoomInvitationPlayerOffline ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_PLAYER_OFFLINE), true)
            MinecraftPlayerFeedback.RoomInvitationRoomFull ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_ROOM_FULL), true)
            MinecraftPlayerFeedback.RoomInvitationExpired ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_EXPIRED), true)
            MinecraftPlayerFeedback.RoomInvitationRoomGone ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_ROOM_GONE), true)
            is MinecraftPlayerFeedback.RoomInvitationTooFar ->
                player.sendSystemMessage(roomInvitationTooFarMessage(feedback))
            MinecraftPlayerFeedback.RoomInvitationNoSafePlace ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_NO_SAFE_PLACE), true)
            MinecraftPlayerFeedback.PlayerKicked ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.PLAYER_KICKED))
            MinecraftPlayerFeedback.KickedFromGame ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.KICKED_FROM_GAME))
            MinecraftPlayerFeedback.CannotKickSelf ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.CANNOT_KICK_SELF), true)
            MinecraftPlayerFeedback.KickFailed ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.KICK_FAILED), true)
            is MinecraftPlayerFeedback.AiStrategyChanged ->
                player.sendSystemMessage(aiStrategyChangedMessage(feedback))
            is MinecraftPlayerFeedback.AiStrategyReplaced ->
                player.sendSystemMessage(aiStrategyReplacedMessage(feedback))
            MinecraftPlayerFeedback.AiStrategyNotForRule ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.AI_STRATEGY_NOT_FOR_RULE), true)
            MinecraftPlayerFeedback.TargetNotAi ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.TARGET_NOT_AI), true)
            MinecraftPlayerFeedback.ChangeAiStrategyFailed ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.CHANGE_AI_STRATEGY_FAILED), true)
            is MinecraftPlayerFeedback.GameConfigChanged -> {
                logger.trace(
                    "Game-config-changed hover playerId={} oldConfig={} newConfig={}",
                    playerId,
                    feedback.oldConfigJson,
                    feedback.newConfigJson,
                )
                player.sendSystemMessage(gameConfigChangedMessage(feedback))
            }
            is MinecraftPlayerFeedback.GameConfigUnchanged -> {
                logger.trace("Game-config-unchanged hover playerId={} config={}", playerId, feedback.configJson)
                player.sendSystemMessage(gameConfigUnchangedMessage(feedback))
            }
            MinecraftPlayerFeedback.ChangeGameConfigFailed ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.CHANGE_GAME_CONFIG_FAILED), true)
            is MinecraftPlayerFeedback.ShowGameConfig -> {
                logger.trace("Game-config-show hover playerId={} config={}", playerId, feedback.configJson)
                player.sendSystemMessage(showGameConfigMessage(feedback))
            }
            MinecraftPlayerFeedback.NotYourTurn ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.NOT_YOUR_TURN), true)
            MinecraftPlayerFeedback.ForcedAutoPlayActive ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.FORCED_AUTO_PLAY_ACTIVE), true)
            MinecraftPlayerFeedback.IllegalGameAction ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.ILLEGAL_GAME_ACTION), true)
            is MinecraftPlayerFeedback.WallExhausted -> {
                val key = requireNotNull(ruleWordings.find(feedback.ruleModuleId, BuiltInRuleWordingIds.WALL_EXHAUSTED)) { "Wall exhausted has a built-in wording" }
                player.displayClientMessage(Component.translatable(key), true)
            }
            MinecraftPlayerFeedback.UnsupportedGameAction ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.UNSUPPORTED_GAME_ACTION), true)
            MinecraftPlayerFeedback.InvalidRuleDecisionSubmission ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.INVALID_RULE_DECISION_SUBMISSION), true)
            MinecraftPlayerFeedback.TableAnimationBusy ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.TABLE_ANIMATION_BUSY), true)
            MinecraftPlayerFeedback.WorldPaused ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.WORLD_PAUSED), true)
            MinecraftPlayerFeedback.TableChanged ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.TABLE_CHANGED), true)
            is MinecraftPlayerFeedback.MatchAborted ->
                player.sendSystemMessage(matchAbortedMessage(feedback.reasonId))
            is MinecraftPlayerFeedback.ShowHand ->
                player.sendSystemMessage(showHandMessage(feedback))
            MinecraftPlayerFeedback.NoOpenRuleDecision ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.NO_OPEN_RULE_DECISION), true)
            is MinecraftPlayerFeedback.RuleDecisionInputRejected ->
                player.displayClientMessage(ruleDecisionProblemMessage(feedback.problem), true)
            is MinecraftPlayerFeedback.RejoinAllowed -> {
                val name = feedback.nameTranslationKey?.let(Component::translatable) ?: Component.literal(feedback.name)
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.REJOIN_ALLOWED, name))
            }
            is MinecraftPlayerFeedback.RejoinAllowedForAll ->
                player.sendSystemMessage(Component.translatable(MinecraftMessageKeys.REJOIN_ALLOWED_FOR_ALL, feedback.count))
            MinecraftPlayerFeedback.NoExcludedParticipants ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.NO_EXCLUDED_PARTICIPANTS), true)
            is MinecraftPlayerFeedback.ExcludedParticipantNotFound ->
                player.displayClientMessage(Component.translatable(MinecraftMessageKeys.EXCLUDED_PARTICIPANT_NOT_FOUND, feedback.token), true)
            is MinecraftPlayerFeedback.RoomConfigInputRejected ->
                player.sendSystemMessage(roomConfigProblemMessage(feedback.problem).withStyle(ChatFormatting.RED))
            is MinecraftPlayerFeedback.ShowRoomSetting -> player.sendSystemMessage(roomSettingMessage(feedback.setting))
        }
    }

    /**
     * 建立「已建立麻將遊戲」訊息。[location] 存在時句尾附上可 hover 顯示座標的 `[位置]` 標籤，主世界
     * 以外的維度會額外多顯示一行維度 ID（多數桌子都在主世界，省略維度可以維持提示簡潔）。
     *
     * @param location 可選的桌子位置。為 null 時只顯示建立成功文字。
     * @return 可供玩家閱讀的建立成功訊息。
     */
    private fun gameCreatedMessage(location: TableLocation?): MutableComponent {
        val message = Component.translatable(MinecraftMessageKeys.GAME_CREATED)
        if (location == null) return message

        var hoverText: MutableComponent = Component.literal("${location.x}, ${location.y}, ${location.z}")
        if (location.dimensionId != OVERWORLD_DIMENSION_ID) {
            hoverText = hoverText.append("\n").append(Component.literal(location.dimensionId))
        }
        return message.append(Component.literal(" "))
            .append(bracketedInteractiveLabel(Component.translatable(MinecraftMessageKeys.GAME_CREATED_LOCATION_LABEL), hoverText))
    }

    /**
     * 建立收到房間邀請的訊息，句尾是可以點擊的加入按鈕。牌桌在另一個維度時連同維度 ID 一起顯示。
     *
     * @param feedback 邀請的內容。
     * @return 房主、規則、牌桌位置與加入按鈕。
     */
    private fun roomInvitationMessage(feedback: MinecraftPlayerFeedback.RoomInvitationReceived): MutableComponent = Component.translatable(
        MinecraftMessageKeys.ROOM_INVITATION_RECEIVED,
        feedback.hostName,
        ruleNames.find(feedback.ruleModuleId)?.let(Component::translatable) ?: Component.literal(feedback.ruleModuleId),
        positionText(feedback.tableLocation, withDimension = feedback.inOtherDimension),
    ).append(" ").append(
        bracketedInteractiveLabel(
            label = Component.translatable(
                if (feedback.teleports) MinecraftMessageKeys.ROOM_INVITATION_TELEPORT_AND_JOIN else MinecraftMessageKeys.ROOM_INVITATION_JOIN,
            ),
            hoverText = Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_JOIN_HINT),
            clickEvent = ClickEvent(ClickEvent.Action.RUN_COMMAND, "$ACCEPT_INVITATION_COMMAND ${feedback.invitationId}"),
            color = ChatFormatting.GREEN,
        ),
    )

    /**
     * 建立離牌桌太遠而沒有加入的訊息。
     *
     * @param feedback 牌桌位置與距離。
     * @return 同一個維度時帶距離；另一個維度時帶維度 ID。
     */
    private fun roomInvitationTooFarMessage(feedback: MinecraftPlayerFeedback.RoomInvitationTooFar): MutableComponent {
        val distance = feedback.distance
        return if (distance == null) {
            Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_OTHER_DIMENSION, positionText(feedback.tableLocation, withDimension = true))
        } else {
            Component.translatable(MinecraftMessageKeys.ROOM_INVITATION_TOO_FAR, positionText(feedback.tableLocation, withDimension = false), distance)
        }
    }

    /**
     * 牌桌位置的文字。
     *
     * @param location 牌桌位置。
     * @param withDimension 是否在座標後面加上維度 ID。
     * @return 例如 `12, 64, -3` 或 `12, 64, -3 (minecraft:the_nether)`。
     */
    private fun positionText(location: TableLocation, withDimension: Boolean): String {
        val coordinates = "${location.x}, ${location.y}, ${location.z}"
        return if (withDimension) "$coordinates (${location.dimensionId})" else coordinates
    }

    /**
     * 建立「已新增 AI 玩家」訊息，策略名稱與 `kick` 補全 tooltip 使用同一套顯示名稱解析。
     *
     * @param strategyKey AI 策略註冊 key。
     * @return 含策略顯示名稱的新增訊息。
     */
    private fun aiAddedMessage(strategyKey: String): MutableComponent = Component.translatable(
        MinecraftMessageKeys.AI_ADDED,
        aiStrategyDisplayNames.resolveDisplayText(strategyKey),
    )

    /**
     * 建立「部分成員離線或太遠，無法開始對局」訊息。兩種原因各自成行，只有真的有內容的那一種才會出現。
     *
     * @param feedback 開局遭阻擋的離線與距離過遠玩家 UUID。
     * @return 分別列出有問題成員的訊息。
     */
    private fun startBlockedByPlayersMessage(feedback: MinecraftPlayerFeedback.StartBlockedByPlayers): MutableComponent {
        val lines = buildList {
            if (feedback.offlinePlayerIds.isNotEmpty()) {
                add(Component.translatable(MinecraftMessageKeys.START_BLOCKED_OFFLINE_PLAYERS, joinPlayerNames(feedback.offlinePlayerIds)))
            }
            if (feedback.distantPlayerIds.isNotEmpty()) {
                add(Component.translatable(MinecraftMessageKeys.START_BLOCKED_DISTANT_PLAYERS, joinPlayerNames(feedback.distantPlayerIds)))
            }
        }
        val message = Component.empty()
        lines.forEachIndexed { index, line ->
            if (index > 0) message.append("\n")
            message.append(line)
        }
        return message
    }

    /**
     * 用逗號串接每個玩家目前已知的名稱。查不到名稱時顯示未知玩家文字。
     *
     * @param playerIds 要顯示的玩家 UUID 清單。
     * @return 以逗號分隔的名稱文字。
     */
    private fun joinPlayerNames(playerIds: List<Uuid>): String = playerIds.joinToString {
        playerIdentities.resolveKnownName(it) ?: Component.translatable(MinecraftPlayerKeys.UNKNOWN).string
    }

    /**
     * 建立「已更換 AI 策略」訊息，格式為「舊策略 → 新策略」，比照使用者對「舊 → 新」類訊息的配色慣例：
     * 舊值紅色、新值綠色。新舊策略相同時改用 [MinecraftMessageKeys.AI_STRATEGY_UNCHANGED]——這個操作
     * 本身仍是成功的冪等操作，只是換一句不會出現「同一個策略 → 同一個策略」這種容易讓人誤以為系統
     * 異常的說法，此時維持無色。
     *
     * @param feedback AI 策略變更結果與策略序號。
     * @return 本地化的新舊策略訊息。
     */
    private fun aiStrategyChangedMessage(feedback: MinecraftPlayerFeedback.AiStrategyChanged): MutableComponent {
        if (feedback.oldStrategyKey == feedback.newStrategyKey) {
            return Component.translatable(
                MinecraftMessageKeys.AI_STRATEGY_UNCHANGED,
                feedback.aiSequence,
                aiStrategyDisplayNames.resolveDisplayText(feedback.newStrategyKey),
            )
        }
        return Component.translatable(
            MinecraftMessageKeys.AI_STRATEGY_CHANGED,
            feedback.aiSequence,
            aiStrategyDisplayNames.resolveDisplayText(feedback.oldStrategyKey).copy().withStyle(ChatFormatting.RED),
            aiStrategyDisplayNames.resolveDisplayText(feedback.newStrategyKey).copy().withStyle(ChatFormatting.GREEN),
        )
    }

    /**
     * 建立「AI 的策略不適用新規則，已改用預設策略」訊息。原策略紅色、改用的策略綠色，和 [aiStrategyChangedMessage] 相同。
     *
     * @param feedback 更換的 AI、策略與規則。
     * @return 本地化的更換訊息。
     */
    private fun aiStrategyReplacedMessage(feedback: MinecraftPlayerFeedback.AiStrategyReplaced): MutableComponent = Component.translatable(
        MinecraftMessageKeys.AI_STRATEGY_REPLACED,
        feedback.aiNameTranslationKey?.let(Component::translatable) ?: Component.literal(feedback.aiName),
        aiStrategyDisplayNames.resolveDisplayText(feedback.oldStrategyKey).copy().withStyle(ChatFormatting.RED),
        ruleNames.find(feedback.ruleModuleId)?.let(Component::translatable) ?: Component.literal(feedback.ruleModuleId),
        aiStrategyDisplayNames.resolveDisplayText(feedback.newStrategyKey).copy().withStyle(ChatFormatting.GREEN),
    )

    /**
     * 建立「已變更遊戲設定」訊息。實際的「舊值 → 新值」差異位於可互動標籤的 hover。
     *
     * @param feedback 含舊、新設定 JSON 的回饋。
     * @return 可點擊並顯示設定差異的訊息。
     */
    private fun gameConfigChangedMessage(feedback: MinecraftPlayerFeedback.GameConfigChanged): MutableComponent = Component.translatable(
        MinecraftMessageKeys.GAME_CONFIG_CHANGED,
        bracketedInteractiveLabel(
            label = Component.translatable(MinecraftMessageKeys.GAME_CONFIG_LABEL),
            hoverText = gameConfigFormatter.changes(feedback.oldConfigJson, feedback.newConfigJson),
            clickEvent = ClickEvent(ClickEvent.Action.RUN_COMMAND, OPEN_ROOM_CONFIG_SCREEN_COMMAND),
            color = ChatFormatting.AQUA,
        ),
    )

    /**
     * 建立「新設定與目前設定相同」訊息，比照 [aiStrategyChangedMessage] 對新舊相同時的特殊處理，維持無色。
     *
     * @param feedback 含目前設定 JSON 的回饋。
     * @return 顯示目前設定的訊息。
     */
    private fun gameConfigUnchangedMessage(feedback: MinecraftPlayerFeedback.GameConfigUnchanged): MutableComponent = Component.translatable(
        MinecraftMessageKeys.GAME_CONFIG_UNCHANGED,
        gameConfigText(feedback.configJson),
    )

    /**
     * 建立「顯示目前遊戲設定」訊息。可互動文字點擊後透過 [ClickEvent.Action.RUN_COMMAND] 觸發
     * client-only 指令開啟設定編輯畫面（見 [RoomConfigScreenCommand]），
     * 不是複製 JSON。
     *
     * @param feedback 含要呈現之設定 JSON 的回饋。
     * @return 可點擊開啟設定編輯畫面的訊息。
     */
    private fun showGameConfigMessage(feedback: MinecraftPlayerFeedback.ShowGameConfig): MutableComponent = Component.translatable(
        MinecraftMessageKeys.SHOW_GAME_CONFIG,
        bracketedInteractiveLabel(
            label = Component.translatable(MinecraftMessageKeys.GAME_CONFIG_LABEL),
            hoverText = gameConfigHoverText(feedback.configJson),
            clickEvent = ClickEvent(ClickEvent.Action.RUN_COMMAND, OPEN_ROOM_CONFIG_SCREEN_COMMAND),
        ),
    )

    /**
     * 將設定轉成可開啟 RoomScreen 的互動標籤，hover 顯示本地化完整內容。
     *
     * @param configJson 遊戲設定 JSON。
     * @param color 互動標籤顏色。
     * @return 可開啟設定畫面的互動文字。
     */
    private fun gameConfigText(configJson: String, color: ChatFormatting = ChatFormatting.AQUA): MutableComponent = bracketedInteractiveLabel(
        label = Component.translatable(MinecraftMessageKeys.GAME_CONFIG_LABEL),
        hoverText = gameConfigHoverText(configJson),
        clickEvent = ClickEvent(ClickEvent.Action.RUN_COMMAND, OPEN_ROOM_CONFIG_SCREEN_COMMAND),
        color = color,
    )

    /**
     * 將設定轉成本地化 hover 文字，與 RoomScreen 共用宣告式設定 schema。
     *
     * @param configJson 遊戲設定 JSON。
     * @return 完整設定的本地化 hover 文字。
     */
    private fun gameConfigHoverText(configJson: String): MutableComponent = gameConfigFormatter.full(configJson)

    /** 建立中止訊息，讓平台已知原因使用既有翻譯，未知原因則顯示通用結果文字。 */
    private fun matchAbortedMessage(reasonId: String): MutableComponent = Component.translatable(
        MinecraftMessageKeys.GAME_ABORTED,
        Component.translatable(minecraftAbortReasonTranslationKey(reasonId)),
    )

    /**
     * 建立 `/mahjongcraft game hand` 的手牌畫面：手牌列表、副露（有的話）、目前可執行的特殊動作
     * （沒有的話顯示 [MinecraftMessageKeys.HAND_NO_LEGAL_ACTIONS] 提示玩家改用 `discard`）。規則正在等玩家回答選擇時列出選擇的
     * 內容；這時沒有特殊動作就不顯示動作那一行，因為玩家要先回答，還不能打牌。
     *
     * @param feedback 手牌、副露、回合狀態與合法動作資料。
     * @return 組合後的手牌及可執行動作訊息。
     */
    private fun showHandMessage(feedback: MinecraftPlayerFeedback.ShowHand): MutableComponent {
        val message = Component.translatable(MinecraftMessageKeys.HAND_TITLE)
        feedback.standingTiles.forEach { tile ->
            message.append(Component.literal(" ")).append(tile.toDisplayText(tileDisplayNames, tileAssetRegistry, tileEmojiRegistry))
        }

        if (feedback.melds.isNotEmpty()) {
            message.append(Component.literal("\n")).append(Component.translatable(MinecraftMessageKeys.HAND_MELDS_TITLE))
            feedback.melds.forEach { meld ->
                message.append(Component.literal(" ["))
                meld.forEachIndexed { index, tile ->
                    if (index > 0) message.append(Component.literal(" "))
                    message.append(tile.toDisplayText(tileDisplayNames, tileAssetRegistry, tileEmojiRegistry))
                }
                message.append(Component.literal("]"))
            }
        }

        feedback.ruleDecision?.let { question ->
            message.append(Component.literal("\n")).append(ruleDecisionQuestionMessage(question))
            if (feedback.legalActions.isEmpty()) return message
        }

        message.append(Component.literal("\n")).append(Component.translatable(MinecraftMessageKeys.HAND_LEGAL_ACTIONS_TITLE))
        if (feedback.legalActions.isEmpty()) {
            val emptyKey = when (feedback.turnStatus) {
                GameTurnStatus.OWN_TURN -> MinecraftMessageKeys.HAND_NO_LEGAL_ACTIONS
                GameTurnStatus.AWAITING_RESPONSE -> MinecraftMessageKeys.HAND_NO_RESPONSE_AVAILABLE
                GameTurnStatus.WAITING -> MinecraftMessageKeys.HAND_WAITING
            }
            message.append(Component.literal(" ")).append(Component.translatable(emptyKey))
        } else {
            feedback.legalActions.forEachIndexed { index, (action, referenceTile) ->
                message.append(Component.literal(" ${index + 1}:"))
                    .append(
                        action.toDisplayText(
                            referenceTile = referenceTile,
                            ruleModuleId = feedback.ruleModuleId,
                            actionVocabularyRegistry = actionVocabulary,
                            displayNameRegistry = tileDisplayNames,
                            tileAssetRegistry = tileAssetRegistry,
                            tileEmojiRegistry = tileEmojiRegistry,
                            exhaustiveDrawReasonDisplayNameRegistry = exhaustiveDrawReasonDisplayNames,
                        ),
                    )
            }
        }
        return message
    }

    /**
     * 建立手牌查詢中規則選擇的內容：要選什麼、選項或可選的牌與張數，以及回答用的指令。
     *
     * @param question 規則目前要玩家回答的選擇。
     * @return 選擇的內容。
     */
    private fun ruleDecisionQuestionMessage(question: RuleDecisionQuestion): MutableComponent {
        val message = Component.translatable(MinecraftMessageKeys.HAND_DECISION_TITLE, ruleDecisionDisplayNames.displayText(question.stepId))
        when (question) {
            is RuleDecisionQuestion.Confirmation -> Unit
            is RuleDecisionQuestion.Choice -> {
                val options = question.options.map { option ->
                    Component.literal("${option.token} (").append(ruleDecisionDisplayNames.displayText(option.optionId)).append(")")
                }
                message.append("\n")
                    .append(Component.translatable(MinecraftMessageKeys.HAND_DECISION_OPTIONS, ComponentUtils.formatList(options, Component.literal(", "))))
            }
            is RuleDecisionQuestion.TileSelection -> {
                val tiles = ComponentUtils.formatList(question.tiles.map { it.toDisplayText(tileDisplayNames, tileAssetRegistry, tileEmojiRegistry) }, Component.literal(" "))
                message.append("\n").append(
                    if (question.minCount == question.maxCount) {
                        Component.translatable(MinecraftMessageKeys.HAND_DECISION_TILES, question.minCount, tiles)
                    } else {
                        Component.translatable(MinecraftMessageKeys.HAND_DECISION_TILES_RANGE, question.minCount, question.maxCount, tiles)
                    },
                )
            }
        }
        val command = if (question is RuleDecisionQuestion.Confirmation) CONFIRM_DECISION_COMMAND else DECIDE_COMMAND
        return message.append("\n").append(Component.translatable(MinecraftMessageKeys.HAND_DECISION_HINT, command))
    }

    /**
     * 說明指令回答規則選擇的輸入為什麼不符合。
     *
     * @param problem 不符合的原因。
     * @return 給玩家的說明。
     */
    private fun ruleDecisionProblemMessage(problem: RuleDecisionInputProblem): Component = when (problem) {
        RuleDecisionInputProblem.ConfirmationOnly -> Component.translatable(MinecraftMessageKeys.RULE_DECISION_CONFIRMATION_ONLY, CONFIRM_DECISION_COMMAND)
        RuleDecisionInputProblem.SingleOptionOnly -> Component.translatable(MinecraftMessageKeys.RULE_DECISION_SINGLE_OPTION_ONLY)
        is RuleDecisionInputProblem.UnknownOption -> Component.translatable(MinecraftMessageKeys.RULE_DECISION_UNKNOWN_OPTION, problem.token)
        is RuleDecisionInputProblem.TileNotSelectable -> Component.translatable(MinecraftMessageKeys.RULE_DECISION_TILE_NOT_SELECTABLE, problem.token)
        is RuleDecisionInputProblem.RepeatedTile -> Component.translatable(MinecraftMessageKeys.RULE_DECISION_REPEATED_TILE, problem.token)
        is RuleDecisionInputProblem.WrongTileCount -> if (problem.minCount == problem.maxCount) {
            Component.translatable(MinecraftMessageKeys.RULE_DECISION_WRONG_TILE_COUNT, problem.minCount, problem.selectedCount)
        } else {
            Component.translatable(MinecraftMessageKeys.RULE_DECISION_WRONG_TILE_COUNT_RANGE, problem.minCount, problem.maxCount, problem.selectedCount)
        }
        RuleDecisionInputProblem.MixedGroups -> Component.translatable(MinecraftMessageKeys.RULE_DECISION_MIXED_GROUPS)
    }

    /**
     * 說明指令為什麼沒有修改房間設定。
     *
     * @param problem 不能套用的原因。
     * @return 本地化的說明。
     */
    private fun roomConfigProblemMessage(problem: RoomConfigInputProblem): MutableComponent = when (problem) {
        is RoomConfigInputProblem.UnknownRule -> Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_UNKNOWN_RULE, problem.token)
        is RoomConfigInputProblem.UnknownVariant -> Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_UNKNOWN_VARIANT, problem.token)
        is RoomConfigInputProblem.UnknownSetting -> Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_UNKNOWN_SETTING, problem.token)
        is RoomConfigInputProblem.SettingUnavailable -> settingUnavailableMessage(problem.setting, problem.reasonTranslationKey)
        is RoomConfigInputProblem.ValueNotAccepted -> Component.translatable(
            MinecraftMessageKeys.ROOM_CONFIG_VALUE_NOT_ACCEPTED,
            Component.translatable(problem.setting.nameTranslationKey),
            problem.input,
            roomSettingValuesText(problem.setting),
        )
        is RoomConfigInputProblem.TooManyPlayers -> Component.translatable(
            MinecraftRoomScreenKeys.PLAYER_LIMIT_EXCEEDED,
            problem.playerCount,
            ruleNames.find(problem.ruleModuleId)?.let(Component::translatable) ?: Component.literal(problem.ruleModuleId),
            problem.maxPlayers,
        )
    }

    /**
     * 顯示一個房間設定的名稱、目前的值、說明與可以輸入的值。
     *
     * @param setting 要顯示的設定。
     * @return 本地化的多行說明。
     */
    private fun roomSettingMessage(setting: RoomSettingDetails): MutableComponent {
        val message = Component.empty()
            .append(Component.translatable(setting.nameTranslationKey).withStyle(ChatFormatting.GOLD))
            .append(Component.literal(": ")).append(gameConfigPresentationText(setting.value, setting.editor))
            .append("\n").append(Component.translatable(setting.descriptionTranslationKey).withStyle(ChatFormatting.GRAY))
            .append("\n").append(Component.translatable(MinecraftMessageKeys.ROOM_CONFIG_SETTING_VALUES, roomSettingValuesText(setting)))
        setting.unavailableReasonTranslationKey?.let { reason ->
            message.append("\n").append(settingUnavailableMessage(setting, reason).withStyle(ChatFormatting.RED))
        }
        return message
    }

    /**
     * 說明房間設定目前不能修改。
     *
     * @param setting 設定。
     * @param reasonTranslationKey 原因的翻譯鍵。
     * @return 本地化的說明。
     */
    private fun settingUnavailableMessage(setting: RoomSettingDetails, reasonTranslationKey: String): MutableComponent = Component.translatable(
        MinecraftMessageKeys.ROOM_CONFIG_SETTING_UNAVAILABLE,
        Component.translatable(setting.nameTranslationKey),
        Component.translatable(reasonTranslationKey),
    )

    /**
     * 組合準備狀態切換訊息：前綴 + 切換前狀態 → 切換後狀態，「準備」亮綠、「尚未準備」亮紅。
     *
     * @param isReady 切換完成後是否已準備。
     * @return 顯示狀態變化的訊息。
     */
    private fun readyToggledMessage(isReady: Boolean): MutableComponent {
        val fromKey = if (isReady) MinecraftMessageKeys.READY_STATE_NOT_READY else MinecraftMessageKeys.READY_STATE_READY
        val fromColor = if (isReady) ChatFormatting.RED else ChatFormatting.GREEN
        val toKey = if (isReady) MinecraftMessageKeys.READY_STATE_READY else MinecraftMessageKeys.READY_STATE_NOT_READY
        val toColor = if (isReady) ChatFormatting.GREEN else ChatFormatting.RED

        return Component.translatable(MinecraftMessageKeys.READY_TOGGLE_PREFIX)
            .append(Component.translatable(fromKey).withStyle(fromColor))
            .append(Component.literal(" → "))
            .append(Component.translatable(toKey).withStyle(toColor))
    }

    private companion object {
        /** 主世界的 dimension registry identifier。hover 顯示位置時，這個維度不額外標示。 */
        const val OVERWORLD_DIMENSION_ID: String = "minecraft:overworld"

        /** 回答規則選擇的指令。 */
        const val DECIDE_COMMAND: String = "/mahjongcraft game decide"

        /** 確認規則選擇的指令。 */
        const val CONFIRM_DECISION_COMMAND: String = "$DECIDE_COMMAND ${RuleDecisionQuestion.Confirmation.TOKEN}"

        /** 以邀請加入房間的指令，後面接邀請的識別碼。 */
        const val ACCEPT_INVITATION_COMMAND: String = "/mahjongcraft room accept"

        /** 開啟房間規則設定編輯畫面的 client-only 指令。點擊這個訊息或玩家自己手動輸入都能觸發，見 [RoomConfigScreenCommand] 的類別 KDoc。 */
        const val OPEN_ROOM_CONFIG_SCREEN_COMMAND: String = "/mahjongcraft_client room_config screen"
    }
}
