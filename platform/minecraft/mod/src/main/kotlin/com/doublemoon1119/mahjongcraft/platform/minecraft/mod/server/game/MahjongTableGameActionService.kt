@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuidOrNull
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.CommandAdoption
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.guarding
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerActionContext
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSelectionKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionSubmissionResultKindDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.ClientRequestIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.MahjongDataStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room.MahjongTableRoomService
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.PlayerReplyTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldReplyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.GameTurnStatus
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid
import kotlin.uuid.toKotlinUuid

/**
 * 把 Minecraft 玩家的對局階段操作（出牌／立直／吃碰槓胡過／九種九牌）路由到 [GameFlowCoordinator]。
 *
 * - 比照 [MahjongTableRoomService]，直接呼叫 use case／coordinator。
 * - 客戶端只能送出伺服器目前 prompt 列出的候選，沒有直接送出對局命令的頻道。
 * - 摸牌（[GameCommand.Draw]）不在這裡開放，由 [MahjongAutoDrawService]／`AiTurnDriver` 自動觸發，玩家不能手動摸牌。
 *
 * @property scope 承接指令觸發的 suspend 呼叫。
 * @property gameRepository 權威對局數據倉庫，用於解析手牌／桌況。
 * @property membershipRepository 玩家目前桌子（房間／對局共用同一個 Uuid）的歸屬查詢。
 * @property gameFlowCoordinator 對局命令的分派與自動銜接入口。
 * @property advanceManager 命令分派後請求推進 AI／強制自動操作玩家，推進的最後會補做真人玩家的自動摸牌。
 * @property candidateResolver 查詢目前合法動作清單，供 [showHand] 使用。與 `action` 指令 Tab 補全共用同一份查詢，
 *   手牌畫面顯示的候選與玩家實際能輸入的候選一致。
 * @property feedbackPublisher 操作結果的一次性回饋。
 * @property busyTracker 查詢該桌是否正在播放呈現動畫（例如擲骰），播放期間擋下玩家操作，避免畫面出現
 *   跟動畫不一致的桌況。
 * @property promptFactory 從權威狀態建立私人操作 prompt。
 * @property presentationPublisher 選牌需要多選（`maxCount > 1`）時，通知平台呈現層生成／清除選牌確認
 *   面板 entity。
 * @property actionContextResolver 玩家目前操作情境的權威解析器。
 * @property actionCommandMapper 將合法動作與選牌結果轉成 Flow 命令的共用 mapper。
 * @property moduleRegistry 依對局設定解析規則模組。
 * @property json 決策提交回覆使用的序列化設定。
 * @property failurePolicy 判斷命令執行中丟出的失敗能否記錄後回覆拒絕。協程取消與無法隔離的失敗原樣往外傳。
 * @property dataStatus 麻將資料無法讀取時拒絕操作並提示玩家。
 * @property visibilityPolicy 依本人的讀取權裁切手牌與副露牌面。
 * @property replyGate 建立請求的回覆對象；提交結果只送回原提交的連線。
 * @property gameplayAdmission 是否准許遊戲推進。不准許時（例如世界暫停）拒絕操作，提示稍後再試。
 */
class MahjongTableGameActionService(
    private val scope: AppCoroutineScope,
    private val gameRepository: GameRepository,
    private val membershipRepository: PlayerMembershipRepository,
    private val gameFlowCoordinator: GameFlowCoordinator,
    private val advanceManager: AutomatedAdvanceManager,
    private val candidateResolver: GameActionCandidateResolver,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val busyTracker: TablePresentationBusyTracker,
    private val promptFactory: PlayerDecisionPromptFactory,
    private val presentationPublisher: GamePresentationPublisher,
    private val actionContextResolver: PlayerActionContextResolver,
    private val actionCommandMapper: GameActionCommandMapper,
    private val moduleRegistry: MahjongModuleRegistry,
    private val json: NetworkJson,
    private val failurePolicy: ExtensionFailurePolicy,
    private val dataStatus: MahjongDataStatus,
    private val visibilityPolicy: GameVisibilityPolicy,
    private val replyGate: WorldReplyGate,
    private val gameplayAdmission: GameplayAdmission,
) {
    /** 對局命令與自動銜接失敗時的專用 logger。 */
    private val logger = mahjongCraftLogger(MahjongTableGameActionService::class)

    /**
     * 處理實體手牌右鍵。立直等「宣告 + 選牌」動作由操作 HUD 端在進入選牌模式後直接送出
     * [PlayerDecisionSelectionKindDto.ACTION]（見 [select]），不會經過這裡，故一律視為一般捨牌。
     *
     * @param player 執行互動的玩家。
     * @param tileId 被互動的手牌識別碼。
     * @param matchId 被互動的牌所屬的場次。場地已不是這一場時不執行，見 [discard]。
     */
    fun interactWithHandTile(player: ServerPlayer, tileId: Uuid, matchId: Uuid) {
        if (dataStatus.rejectIfUnavailable(player)) return
        discard(player, tileId, expectedMatchId = matchId)
    }

    /**
     * 驗證 decision key 後執行操作 HUD 提交的受控選擇。
     *
     * @param player 提交選擇的玩家。
     * @param selection HUD 傳來的決策選擇與識別資料。
     */
    fun select(player: ServerPlayer, selection: PlayerDecisionSelectionDto) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        val reply = replyGate.replyTo(player)
        scope.launch {
            if (selection.kind == PlayerDecisionSelectionKindDto.BEGIN_TILE_SELECTION) {
                try {
                    resolveSelectionPrompt(playerId, selection)?.let { resolved ->
                        handleBeginTileSelection(resolved.gameId, resolved.matchId, playerId, resolved.prompt, selection)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (throwable: Throwable) {
                    if (!failurePolicy.isIsolatable(throwable)) throw throwable
                    logger.error("Failed to begin tile selection for player {}", playerId, throwable)
                }
                return@launch
            }
            val adoption = CommandAdoption()
            replyingAcceptedOnFailure(
                isAccepted = { adoption.accepted },
                replyAccepted = { replyToFinalSubmission(reply, selection, PlayerDecisionSubmissionResultKindDto.ACCEPTED) },
            ) {
                val result = resolveFinalDecisionSubmission(
                    failurePolicy = failurePolicy,
                    isAccepted = { adoption.accepted },
                    onFailure = { throwable ->
                        logger.error("Failed to process decision submission for player {}", playerId, throwable)
                    },
                ) {
                    processFinalSelection(playerId, selection, adoption)
                }
                replyToFinalSubmission(reply, selection, result)
            }
        }
    }

    /**
     * 完整驗證並執行一筆 final selection，所有正常拒絕路徑只回傳結果，不自行傳送 ACK。
     *
     * 送到驗證時那份 prompt 所屬的場地，並附上它所屬的決策；對局已不在等這個決策時不執行，回覆過期，見 [GameFlowCoordinator.dispatch]。
     * 經選牌確認面板送出而面板不屬於提示的場次時回覆拒絕，不改狀態；提示仍有效，客戶端因此解除提交鎖。
     *
     * - ACTION：動作取自那份 prompt 列出的合法動作，命令依送出前再讀到、仍在等同一個決策的對局建立。
     * - 規則選擇的三種提交：直接沿用那份 prompt 的規則視窗。
     *
     * @param playerId 提交選擇的玩家識別碼。
     * @param selection HUD 傳來的最終決策選擇。
     * @param adoption 這次提交的命令採用紀錄。
     * @return 可回覆給 client 的提交結果種類。
     */
    private suspend fun processFinalSelection(
        playerId: Uuid,
        selection: PlayerDecisionSelectionDto,
        adoption: CommandAdoption,
    ): PlayerDecisionSubmissionResultKindDto {
        val resolved = resolveSelectionPrompt(playerId, selection)
            ?: return PlayerDecisionSubmissionResultKindDto.STALE
        if (!ClientRequestIds.isValid(selection.submissionId)) return PlayerDecisionSubmissionResultKindDto.REJECTED
        // 經選牌確認面板送出時，面板必須屬於這份提示的場次；提示鍵已含場次，等於場地目前的場次。
        // 不符時回覆拒絕而不是過期：提示仍有效，客戶端要解除提交鎖，才能改用這一場的面板送出。
        selection.panelMatchId?.let { serialized ->
            if (parseCanonicalUuidOrNull(serialized) != resolved.matchId) return PlayerDecisionSubmissionResultKindDto.REJECTED
        }
        // 規則選擇只提交到這份提示所屬的視窗；視窗已換掉時回報過期。
        suspend fun submitRuleDecision(submission: RuleDecisionSubmission): PlayerDecisionSubmissionResultKindDto {
            val windowId = resolved.ruleDecisionWindowId ?: return PlayerDecisionSubmissionResultKindDto.STALE
            return execute(resolved.gameId, playerId, GameCommand.SubmitRuleDecision(windowId, submission), adoption, resolved.decision)
        }
        return when (selection.kind) {
            PlayerDecisionSelectionKindDto.ACTION -> {
                val candidate = resolved.actions.firstOrNull { it.token == selection.token }
                val tileIds = selection.tileIds.map { serializedId ->
                    parseCanonicalUuidOrNull(serializedId)
                }
                if (candidate == null || tileIds.any { it == null }) {
                    PlayerDecisionSubmissionResultKindDto.REJECTED
                } else {
                    val actionResult = submitAction(
                        playerId = playerId,
                        candidate = candidate,
                        selectedTileIds = tileIds.filterNotNull(),
                        adoption = adoption,
                        decision = ActionDecision(resolved.gameId, resolved.decision),
                    )
                    if (actionResult == PlayerDecisionSubmissionResultKindDto.ACCEPTED) {
                        presentationPublisher.publishTileSelectionEnded(resolved.gameId, resolved.matchId, playerId)
                    }
                    actionResult
                }
            }

            PlayerDecisionSelectionKindDto.DECISION_CONFIRM -> submitRuleDecision(RuleDecisionSubmission.Confirmed)

            PlayerDecisionSelectionKindDto.DECISION_CHOICE -> selection.token?.let { option ->
                submitRuleDecision(RuleDecisionSubmission.Choice(option))
            } ?: PlayerDecisionSubmissionResultKindDto.REJECTED

            PlayerDecisionSelectionKindDto.DECISION_TILES -> {
                val parsedIds = selection.tileIds.map { parseCanonicalUuidOrNull(it) }
                if (parsedIds.any { it == null }) {
                    PlayerDecisionSubmissionResultKindDto.REJECTED
                } else {
                    val commandResult = submitRuleDecision(RuleDecisionSubmission.Tiles(parsedIds.filterNotNull().toSet()))
                    if (commandResult == PlayerDecisionSubmissionResultKindDto.ACCEPTED) {
                        presentationPublisher.publishTileSelectionEnded(resolved.gameId, resolved.matchId, playerId)
                    }
                    commandResult
                }
            }

            PlayerDecisionSelectionKindDto.BEGIN_TILE_SELECTION -> error("Handled before final submission")
        }
    }

    /**
     * 解析並驗證 selection 所指向的目前權威 prompt。任一項已失效時回傳 null。
     *
     * @param playerId 提交選擇的玩家識別碼。
     * @param selection 待驗證的選擇。
     * @return 當前有效的 prompt 與對局。已過期或無效時為 null。
     */
    private suspend fun resolveSelectionPrompt(
        playerId: Uuid,
        selection: PlayerDecisionSelectionDto,
    ): ResolvedSelectionPrompt? {
        val gameId = parseCanonicalUuidOrNull(selection.gameId) ?: return null
        val game = gameRepository.getGame(gameId) ?: return null
        val resolved = promptFactory.resolve(game, playerId) ?: return null
        if (resolved.prompt.decisionKey != selection.decisionKey) return null
        val phase = resolved.decision.phase
        val ruleDecision = phase == PlayerDecisionPhase.RULE_DECISION || phase == PlayerDecisionPhase.RULE_ACTION
        return ResolvedSelectionPrompt(
            gameId = gameId,
            matchId = game.matchId,
            prompt = resolved.prompt,
            decision = resolved.decision,
            actions = resolved.actions,
            ruleDecisionWindowId = resolved.decision.occasionId.takeIf { ruleDecision },
        )
    }

    /**
     * 已驗證且仍有效的 prompt 與所屬對局。
     *
     * @property gameId prompt 所屬對局識別碼。
     * @property matchId prompt 所屬的場次，選牌呈現的開始與結束都歸屬這一場。
     * @property prompt 目前權威 prompt。
     * @property decision prompt 所屬的決策。
     * @property actions prompt 列出的合法動作。
     * @property ruleDecisionWindowId prompt 屬於規則選擇時，它對應的視窗。其他決策為 null。
     */
    private data class ResolvedSelectionPrompt(
        val gameId: Uuid,
        val matchId: Uuid,
        val prompt: PlayerDecisionPromptDto,
        val decision: PlayerDecisionIdentity,
        val actions: List<GameActionCandidate>,
        val ruleDecisionWindowId: Uuid?,
    )

    /**
     * 驗證開始多選的呈現意圖。此訊號不屬於最終提交，因此不回傳 submission ACK。
     *
     * @param gameId 對局識別碼。
     * @param matchId prompt 所屬的場次。
     * @param playerId 玩家識別碼。
     * @param prompt 已驗證的目前 prompt。
     * @param selection 開始多選的請求。
     */
    private fun handleBeginTileSelection(
        gameId: Uuid,
        matchId: Uuid,
        playerId: Uuid,
        prompt: PlayerDecisionPromptDto,
        selection: PlayerDecisionSelectionDto,
    ) {
        val maxCount = if (selection.token == null) {
            (prompt.ruleDecision as? RuleDecisionPromptDto.TileSelection)?.maxCount
        } else {
            prompt.actions.firstOrNull { it.token == selection.token }?.tileSelection?.maxCount
        }
        if (maxCount != null && maxCount > 1) presentationPublisher.publishTileSelectionStarted(gameId, matchId, playerId)
    }

    /**
     * 每一筆最終提交都回傳處理結果。空 ID 也會原樣回覆，讓無效 client 封包得到確定結果。
     *
     * - 只送回原提交的連線：送出前在主執行緒重驗，連線已換、離線或存檔不再就緒時不送。
     * - 每個請求最多開始一次回覆，見 [PlayerReplyTarget.sendOnce]。
     *
     * @param reply 原提交的回覆對象。
     * @param selection 原始提交資料，回覆沿用其中的識別欄位。
     * @param result 提交處理結果。
     */
    private suspend fun replyToFinalSubmission(
        reply: PlayerReplyTarget,
        selection: PlayerDecisionSelectionDto,
        result: PlayerDecisionSubmissionResultKindDto,
    ) {
        if (selection.kind == PlayerDecisionSelectionKindDto.BEGIN_TILE_SELECTION) return
        val value = PlayerDecisionSubmissionResultDto(selection.gameId, selection.decisionKey, selection.submissionId, result)
        reply.sendOnce { player -> MahjongChannels.decisionSubmissionResult.sendTo(player = player, json = json, value = value) }
    }

    /**
     * 打出 [tileId] 這張牌。
     *
     * @param player 執行捨牌的玩家。
     * @param tileId 要打出的手牌識別碼。
     * @param expectedMatchId 送出依據的那一場，例如被點的牌所屬的場次；場地已不是這一場時不執行，回報局面已改變。null 時不檢查。
     */
    fun discard(player: ServerPlayer, tileId: Uuid, expectedMatchId: Uuid? = null) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            val gameId = resolveGameId(playerId) ?: return@launch
            execute(gameId, playerId, GameCommand.Discard(tileId), expectedMatchId = expectedMatchId)
        }
    }

    /**
     * 執行玩家從某個決策的合法動作中選出的候選動作。
     *
     * @param player 執行動作的玩家。
     * @param candidate 玩家選取的候選動作。
     * @param selectedTileIds 契約要求額外選取的手牌識別碼。
     * @param decision 候選動作所屬的場地與決策。
     */
    internal fun act(
        player: ServerPlayer,
        candidate: GameActionCandidate,
        selectedTileIds: List<Uuid>,
        decision: ActionDecision,
    ) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            submitAction(playerId, candidate, selectedTileIds, decision = decision)
        }
    }

    /**
     * 重新驗證選牌契約，將候選動作轉成命令並執行。
     *
     * 對局已不在等 [decision] 時不建命令，回覆過期並告訴玩家局面已改變；命令只依確認時讀到的對局建立。
     *
     * @param playerId 執行動作的玩家識別碼。
     * @param candidate 已選取的動作候選。
     * @param selectedTileIds 額外選取的手牌識別碼。
     * @param adoption 這次提交的命令採用紀錄。
     * @param decision 候選動作所屬的場地與決策。
     * @return 可回覆給 client 的提交結果種類。
     */
    private suspend fun submitAction(
        playerId: Uuid,
        candidate: GameActionCandidate,
        selectedTileIds: List<Uuid>,
        adoption: CommandAdoption = CommandAdoption(),
        decision: ActionDecision,
    ): PlayerDecisionSubmissionResultKindDto {
        val gameId = decision.gameId
        val game = gameRepository.getGame(gameId)
        if (game?.playerDecisionIdentity(playerId, actionContextResolver) != decision.identity) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.TableChanged)
            return PlayerDecisionSubmissionResultKindDto.STALE
        }
        val state = game.tableState
        val requirement = candidate.tileSelectionRequirement
        val selectionIsValid = if (requirement == null) {
            selectedTileIds.isEmpty()
        } else {
            selectedTileIds.size in requirement.minCount..requirement.maxCount &&
                selectedTileIds.distinct().size == selectedTileIds.size &&
                selectedTileIds.all { it in requirement.eligibleTileIds }
        }
        if (!selectionIsValid) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.IllegalGameAction)
            return PlayerDecisionSubmissionResultKindDto.REJECTED
        }
        val context = actionContextResolver.resolveFor(state, playerId)
        val command = context?.let { actionCommandMapper.toCommand(it, candidate.action, selectedTileIds) }
        if (command == null) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.IllegalGameAction)
            return PlayerDecisionSubmissionResultKindDto.REJECTED
        }
        return execute(gameId, playerId, command, adoption, decision.identity)
    }

    /**
     * 顯示玩家目前的手牌、副露與可執行的特殊動作。
     *
     * @param player 要顯示手牌資訊的玩家。
     */
    fun showHand(player: ServerPlayer) {
        if (dataStatus.rejectIfUnavailable(player)) return
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            val gameId = resolveGameId(playerId) ?: return@launch
            val game = gameRepository.getGame(gameId)
            if (game == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            val state = game.tableState
            val playerState = state.players.firstOrNull { it.id == playerId }
            if (playerState == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
                return@launch
            }
            val legalActions = candidateResolver.listActionCandidates(playerId).map { it.action to it.referenceTile }
            val meldTiles = playerState.hand.exposedMelds.map { it.tiles }
            val faces = visibilityPolicy.tileFacesFor(game, playerId, playerState.hand.standingTiles.map { it.id } + meldTiles.flatten().map { it.id })
            feedbackPublisher.publish(
                playerId = playerId,
                feedback = MinecraftPlayerFeedback.ShowHand(
                    ruleModuleId = moduleRegistry.getModule(state.config).id,
                    standingTiles = playerState.hand.standingTiles.map { faces.getValue(it.id) },
                    melds = meldTiles.map { tiles -> tiles.map { faces.getValue(it.id) } },
                    turnStatus = actionContextResolver.resolveFor(state, playerId).toTurnStatus(),
                    legalActions = legalActions,
                ),
            )
        }
    }

    /**
     * 分派動作並驅動後續流程。實體捨牌本身已提供明確回饋，因此不再額外傳送成功聊天訊息。
     *
     * - 動畫進行中或世界暫停時拒絕；帶 [expectedDecision] 而決策已改變、或帶 [expectedMatchId] 而場地已不是那一場時回覆過期。
     * - 分派在遊戲推進的守門下執行（見 [GameplayAdmission.guarding]）：命令還沒被接受就遇到世界暫停時拒絕，什麼都沒有改變；
     *   命令已被接受、之後的銜接遇到暫停時回覆已接受，請求一次推進，推進等到再次准許。
     * - 取得命令結果之後的回饋與推進見 [completeCommandSubmission]；它們的可以隔離的失敗不改變依命令結果回覆的提交結果。
     * - 分派本身發生可以隔離的失敗、沒有取得命令結果時，依 [adoption] 回覆；對局已接受命令時請求一次推進。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 要提交給對局流程的命令。
     * @param adoption 這次命令的採用紀錄。
     * @param expectedDecision 玩家送出時看到的決策，見 [GameFlowCoordinator.dispatch]。null 時依送出當下的局面執行。
     * @param expectedMatchId 送出依據的那一場，見 [GameFlowCoordinator.dispatch]。null 時不檢查。
     * @return 可回覆給 client 的提交結果種類。
     */
    private suspend fun execute(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        adoption: CommandAdoption = CommandAdoption(),
        expectedDecision: PlayerDecisionIdentity? = null,
        expectedMatchId: Uuid? = null,
    ): PlayerDecisionSubmissionResultKindDto {
        val paused = !gameplayAdmission.isOpen()
        if (paused || busyTracker.isBusy(gameId)) {
            return rejectWhileWaiting(
                gameId = gameId,
                playerId = playerId,
                expectedDecision = expectedDecision,
                expectedMatchId = expectedMatchId,
                feedback = if (paused) MinecraftPlayerFeedback.WorldPaused else MinecraftPlayerFeedback.TableAnimationBusy,
            )
        }
        val result = try {
            gameplayAdmission.guarding {
                gameFlowCoordinator.dispatch(gameId, playerId, command, adoption = adoption, expectedDecision = expectedDecision, expectedMatchId = expectedMatchId)
            } ?: return heldDispatchResult(gameId, playerId, adoption, expectedDecision, expectedMatchId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            if (!failurePolicy.isIsolatable(throwable)) throw throwable
            logger.error("Failed to execute game command {} for player {} in game {}", command, playerId, gameId, throwable)
            if (adoption.accepted) advanceManager.request(gameId)
            return isolatedFailureResult(accepted = adoption.accepted)
        }
        return completeCommandSubmission(
            result = result,
            failurePolicy = failurePolicy,
            onFailure = { throwable ->
                logger.error("Failed to finish game command {} for player {} in game {}", command, playerId, gameId, throwable)
            },
            publishRejection = { error ->
                val ruleModuleId = gameRepository.getGame(gameId)?.let { game -> moduleRegistry.getModule(game.tableState.config).id }
                feedbackPublisher.publish(playerId, MinecraftGameFeedbackResolver.actionError(error, ruleModuleId))
            },
            // 推進的最後會補做真人自動摸牌。
            requestAdvance = { advanceManager.request(gameId) },
        )
    }

    /**
     * 暫時不能操作（世界暫停或動畫進行中）時的回覆。決策或場次已改變時以過期為準，否則以 [feedback] 提示稍後再試。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param expectedDecision 玩家送出時看到的決策。null 時不檢查。
     * @param expectedMatchId 送出依據的那一場。null 時不檢查。
     * @param feedback 暫時不能操作的原因。
     * @return 可回覆給 client 的提交結果種類。
     */
    private suspend fun rejectWhileWaiting(
        gameId: Uuid,
        playerId: Uuid,
        expectedDecision: PlayerDecisionIdentity?,
        expectedMatchId: Uuid?,
        feedback: MinecraftPlayerFeedback,
    ): PlayerDecisionSubmissionResultKindDto {
        val current = if (expectedDecision != null || expectedMatchId != null) gameRepository.getGame(gameId) else null
        val decisionChanged = expectedDecision != null && current?.playerDecisionIdentity(playerId, actionContextResolver) != expectedDecision
        if (decisionChanged || (expectedMatchId != null && current?.matchId != expectedMatchId)) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.TableChanged)
            return PlayerDecisionSubmissionResultKindDto.STALE
        }
        feedbackPublisher.publish(playerId, feedback)
        return PlayerDecisionSubmissionResultKindDto.REJECTED
    }

    /**
     * 分派途中遇到世界暫停時的回覆。命令已被接受時回覆已接受並請求一次推進；否則同 [rejectWhileWaiting]，決策或場次已改變時
     * 回覆過期，不然提示稍後再試。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param adoption 這次命令的採用紀錄。
     * @param expectedDecision 玩家送出時看到的決策。null 時不檢查。
     * @param expectedMatchId 送出依據的那一場。null 時不檢查。
     * @return 可回覆給 client 的提交結果種類。
     */
    private suspend fun heldDispatchResult(
        gameId: Uuid,
        playerId: Uuid,
        adoption: CommandAdoption,
        expectedDecision: PlayerDecisionIdentity?,
        expectedMatchId: Uuid?,
    ): PlayerDecisionSubmissionResultKindDto {
        if (adoption.accepted) {
            advanceManager.request(gameId)
            return PlayerDecisionSubmissionResultKindDto.ACCEPTED
        }
        return rejectWhileWaiting(
            gameId = gameId,
            playerId = playerId,
            expectedDecision = expectedDecision,
            expectedMatchId = expectedMatchId,
            feedback = MinecraftPlayerFeedback.WorldPaused,
        )
    }

    /**
     * 以玩家目前的房間歸屬解析目標對局。不在任何桌子或桌況不是對局時發布 [MinecraftPlayerFeedback.PlayerNotInGame] 並回傳 null。
     *
     * @param playerId 玩家識別碼。
     * @return 對局識別碼。玩家未在對局桌上時為 null。
     */
    private suspend fun resolveGameId(playerId: Uuid): Uuid? {
        val tableId = membershipRepository.getVenueId(playerId)
        if (tableId == null || gameRepository.getTableState(tableId) == null) {
            feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.PlayerNotInGame)
            return null
        }
        return tableId
    }
}

/**
 * 對應到手牌查詢顯示使用的粗粒度回合狀態。
 *
 * @return 對應反應中、自己的回合，或等待狀態的顯示分類。
 */
internal fun PlayerActionContext?.toTurnStatus(): GameTurnStatus = when (this) {
    is PlayerActionContext.RobbingReaction, is PlayerActionContext.DiscardReaction -> GameTurnStatus.AWAITING_RESPONSE
    is PlayerActionContext.OwnTurn -> GameTurnStatus.OWN_TURN
    null -> GameTurnStatus.WAITING
}

/**
 * 候選動作所屬的場地與決策。
 *
 * @property gameId 場地識別碼。
 * @property identity 列出候選動作時對局正在等玩家做的決策。
 */
internal data class ActionDecision(val gameId: Uuid, val identity: PlayerDecisionIdentity)
