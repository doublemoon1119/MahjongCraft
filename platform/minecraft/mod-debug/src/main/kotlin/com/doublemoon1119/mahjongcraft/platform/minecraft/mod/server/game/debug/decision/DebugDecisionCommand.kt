package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.session.ServerSessionAuthority
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.format.protocol.message.DiscardReadinessAnalysisDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.WaitingTileAvailabilityDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.SuitDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.TileDto
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.metadata.MahjongCraftMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.MinecraftKanActionTokenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.v0.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionPlayerRelationDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionPreviewPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.DecisionTimerStatusDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionActionTileSelectionDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPhaseDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.PlayerDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionPromptDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTileEntity
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.registry.entity.ModEntities
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPlayerTableScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewEntityLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.suggestAsync
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.IdentifierArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.placeAt
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.decision.DebugDecisionActionIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.action.RiichiGameAction
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanDiscardReadinessAnalyzer
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.network.chat.Component
import java.util.UUID
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid
import kotlin.uuid.toKotlinUuid

/**
 * 建立 `/mahjongcraft debug` 底下的玩家決策互動預覽子指令：`decision_hud` 與 `rule decision`。
 *
 * `decision_hud`：
 *
 * - 只把固定的 prompt DTO 與計時器狀態直接送給呼叫者的 client，不建立對局、也不經過 coordinator。
 * - 需要分析面板的情境會在玩家眼前生成一張臨時牌當作分析目標，由 [DebugPreviewEntityLifecycle] 在預覽時間結束後清除。
 * - 每位測試者最後一次預覽使用的虛擬 game ID 保存在 [debugDecisionGameIds]，讓 `clear` 只停止同一位測試者自己的 client state。
 *
 * `rule decision`：
 *
 * - 直接寫入真實牌桌的 pending rule decision 狀態，再呼叫 [GameDecisionAvailabilityService.reconcile] 校正決策狀態。
 *   計時器、逾時與強制 fallback 都走正式路徑，因此要求呼叫者已入座。
 * - 這是開發專用的權威狀態注入，只在 development build 註冊。
 *
 * @param authority 這個世界 session 的權威狀態、對局、房間與玩家佔用關係，全部屬於同一個 session。
 * @property gameFlowCoordinator 送出 rule decision 的正式指令。
 * @property advanceManager 送出後請求推進，讓 AI 與逾時代打接著行動。
 * @property decisionAvailabilityService 重新計算 rule decision 的決策可用性與計時器。
 * @property scope 執行 tab 補全所需的非同步查詢。
 * @property playerTableScope 解析呼叫者目前入座的桌子，世界暫停時不改變對局。
 * @property entityLifecycle 排定分析預覽牌的到期清除。
 * @property json 序列化送往 client 的 HUD payload。
 */
class DebugDecisionCommand(
    authority: ServerSessionAuthority,
    private val gameFlowCoordinator: GameFlowCoordinator,
    private val advanceManager: AutomatedAdvanceManager,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val scope: AppCoroutineScope,
    private val playerTableScope: DebugPlayerTableScope,
    private val entityLifecycle: DebugPreviewEntityLifecycle,
    private val json: NetworkJson,
) {
    /** [authority] 的對局倉庫。 */
    private val gameRepository = authority.games

    /** [authority] 的玩家佔用關係。 */
    private val membershipRepository = authority.memberships

    /** 每位測試者最後一次 HUD 預覽的虛擬 game ID，供 clear 精確停止同一份 client state。 */
    private val debugDecisionGameIds = mutableMapOf<UUID, String>()

    /** 各牌桌最近一次開啟的規則選擇預覽視窗，取消時只在它仍開著時關閉。 */
    private val previewWindows = RuleDecisionPreviewWindows()

    /**
     * `decision_hud` 預覽的規則分組。
     *
     * @property commandName 分組 literal。
     * @property ruleModuleId 分組內預覽使用的規則模組 ID。
     */
    internal enum class DecisionHudRuleGroup(val commandName: String, val ruleModuleId: String) {
        RIICHI("riichi", RiichiRuleModuleIds.RIICHI),
        RIICHI_THREE_PLAYER("riichi_three_player", RiichiRuleModuleIds.THREE_PLAYER),
        TAIWAN("taiwan", TaiwanRuleModuleIds.TAIWAN),
    }

    /**
     * 直接傳送正式 S2C prompt DTO，讓 client 使用與真實對局相同的 HUD renderer。
     *
     * @param source 執行指令的玩家來源。
     * @param preview 要展示的固定決策情境。
     * @return Brigadier 指令結果碼。
     */
    private fun previewDecisionHud(source: CommandSourceStack, preview: DecisionHudPreview): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val gameId = Uuid.random().toString()
        debugDecisionGameIds[player.uuid] = gameId
        val analysisTileId = if (preview.isDiscardAnalysis) {
            val direction = player.lookAngle
            MahjongTileEntity(type = ModEntities.mahjongTile, world = source.level).also { tile ->
                tile.setUUID(Uuid.random().toJavaUuid())
                tile.placeAt(
                    x = player.x + direction.x * 2.0,
                    y = player.eyeY - 0.5,
                    z = player.z + direction.z * 2.0,
                    yRot = player.yRot,
                    xRot = 0f,
                )
                tile.tilePose = MahjongTilePose.FACE_UP
                tile.tileAssetKey = "m9"
                source.level.addFreshEntity(tile)
                entityLifecycle.schedule(source.level, source.level.gameTime + DEBUG_HUD_DURATION_TICKS, listOf(tile))
            }.uuid.toString()
        } else {
            null
        }
        MahjongChannels.decisionPreview.sendTo(
            player = player,
            json = json,
            value = DecisionPreviewPayloadDto(
                previewId = gameId,
                status = DecisionTimerStatusDto(
                    phase = preview.phase,
                    baseRemaining = 8.seconds,
                    reserveRemaining = 15.seconds,
                    pace = 1.0,
                    prompt = preview.prompt("debug:$gameId", analysisTileId),
                ),
            ),
        )
        source.sendSuccess({ Component.literal("Decision HUD preview: ${preview.ruleGroup.commandName} ${preview.commandName}") }, false)
        return COMMAND_SUCCESS
    }

    /**
     * 清除 HUD 預覽使用的 client timer/prompt。
     *
     * @param source 執行指令的玩家來源。
     * @return Brigadier 指令結果碼。
     */
    private fun clearDecisionHud(source: CommandSourceStack): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val gameId = debugDecisionGameIds.remove(player.uuid) ?: return COMMAND_SUCCESS
        MahjongChannels.decisionPreview.sendTo(
            player = player,
            json = json,
            value = DecisionPreviewPayloadDto(gameId, null),
        )
        return COMMAND_SUCCESS
    }

    /**
     * 只補全執行者目前 rule decision 步驟允許選擇的完整 option ID。
     *
     * @param context Brigadier 指令內容。
     * @param builder 補全結果建構器。
     * @return 非同步補全結果。
     */
    private fun suggestRuleDecisionOptions(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> = suggestFromPlayerRuleDecision(context.source, builder) { input, _, suggestions ->
        val options = (input as? RuleDecisionInputSpec.SingleChoice)?.optionIds.orEmpty()
        options
            .filter { it.startsWith(suggestions.remaining, ignoreCase = true) }
            .forEach(suggestions::suggest)
    }

    /**
     * 只補全執行者目前可選的手牌 UUID。已輸入的 UUID 不重複建議，達到最大張數後停止補全。
     *
     * @param context Brigadier 指令內容。
     * @param builder 補全結果建構器。
     * @return 非同步補全結果。
     */
    private fun suggestRuleDecisionTileIds(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> = suggestFromPlayerRuleDecision(context.source, builder) { input, _, suggestions ->
        val tileSelection = input as? RuleDecisionInputSpec.TileSelection ?: return@suggestFromPlayerRuleDecision
        val rawInput = suggestions.remaining
        val endsWithSpace = rawInput.lastOrNull()?.isWhitespace() == true
        val tokens = rawInput.trim().split(Regex("\\s+")).filter(String::isNotBlank)
        val completedTokens = if (endsWithSpace) tokens else tokens.dropLast(1)
        if (completedTokens.size >= tileSelection.maxCount) return@suggestFromPlayerRuleDecision

        val currentToken = if (endsWithSpace) "" else tokens.lastOrNull().orEmpty()
        tileSelection.eligibleTileIds
            .asSequence()
            .map(Uuid::toString)
            .filterNot(completedTokens::contains)
            .filter { it.startsWith(currentToken, ignoreCase = true) }
            .sorted()
            .map { (completedTokens + it).joinToString(" ") }
            .forEach(suggestions::suggest)
    }

    /**
     * 非同步查詢執行者尚未提交的規則選擇，只補全該玩家的候選，不阻塞伺服器執行緒。沒有玩家或待提交的選擇、查詢失敗或工作取消時，
     * 結果不新增候選。
     *
     * @param source 提供目前玩家資訊的指令來源。
     * @param builder 補全結果建構器。
     * @param appendSuggestions 依目前 input spec 加入允許選項的函式。
     * @return 非同步補全結果。
     */
    private fun suggestFromPlayerRuleDecision(
        source: CommandSourceStack,
        builder: SuggestionsBuilder,
        appendSuggestions: (
            input: RuleDecisionInputSpec,
            pending: PendingRuleDecision,
            builder: SuggestionsBuilder,
        ) -> Unit,
    ): CompletableFuture<Suggestions> {
        val player = source.player ?: return builder.buildFuture()
        return scope.suggestAsync(builder) {
            val playerId = player.uuid.toKotlinUuid()
            val tableId = membershipRepository.getVenueId(playerId)
            val pending = tableId?.let { gameRepository.getGame(it)?.pendingRuleDecision }
            val input = pending?.inputSpecsByPlayerId?.get(playerId)
            if (input != null && playerId !in pending.submissionsByPlayerId) {
                appendSuggestions(input, pending, builder)
            }
            builder.build()
        }
    }

    /**
     * 在呼叫者已入座的對局建立測試用的規則選擇。[RuleDecisionPreview.TILES] 以該玩家的手牌預覽，張數範圍由 [minCount]／[maxCount]
     * 指定，預設須選三張。已有規則選擇開著或已排定收尾流程時不建立，見 [openRuleDecisionPreview]。建立後以
     * [GameDecisionAvailabilityService.reconcile] 校正決策狀態與 [PlayerDecisionPhase.RULE_DECISION] 的計時器（呈現忙碌或離線暫停時計時暫停）。
     *
     * @param source 執行指令的玩家來源。
     * @param preview 要建立的 rule decision 輸入種類。
     * @param minCount 選牌情境允許的最少張數。其他情境忽略。
     * @param maxCount 選牌情境允許的最多張數。其他情境忽略。
     * @return Brigadier 指令結果碼。
     */
    private fun startRuleDecision(source: CommandSourceStack, preview: RuleDecisionPreview, minCount: Int = 3, maxCount: Int = 3): Int = playerTableScope.runGameplay(source) { tableId, playerId ->
        val written = openRuleDecisionPreview(
            tableId = tableId,
            gameRepository = gameRepository,
            playerId = playerId,
            stepId = preview.stepId,
            inputFor = { game ->
                when (preview) {
                    RuleDecisionPreview.CONFIRM -> RuleDecisionInputSpec.Confirmation
                    RuleDecisionPreview.CHOICE -> RuleDecisionInputSpec.SingleChoice(DEBUG_OPTION_IDS)
                    RuleDecisionPreview.TILES -> RuleDecisionInputSpec.TileSelection(
                        eligibleTileIds = game.tableState.players.first { it.id == playerId }.hand.allTiles
                            .mapTo(linkedSetOf()) { it.id },
                        minCount = minCount,
                        maxCount = maxCount,
                    )
                }
            },
            nextOpeningOrder = previewWindows::nextOpeningOrder,
        )
        if (written is RuleDecisionPreviewWrite.Opened) {
            previewWindows.opened(tableId, written.windowId, written.order)
            decisionAvailabilityService.reconcile(tableId)
        }
        "Rule decision ${preview.name.lowercase()} preview ${written.reply}"
    }

    /**
     * 透過正式 coordinator 提交測試 rule decision 選擇。
     *
     * @param source 執行指令的玩家來源。
     * @param submission 要送出的測試選擇。
     * @return Brigadier 指令結果碼。
     */
    private fun submitRuleDecision(source: CommandSourceStack, submission: RuleDecisionSubmission): Int = playerTableScope.runGameplay(source) { tableId, playerId ->
        val windowId = gameRepository.getGame(tableId)?.pendingRuleDecision?.id ?: return@runGameplay "No rule decision window is open"
        gameFlowCoordinator.dispatch(tableId, playerId, GameCommand.SubmitRuleDecision(windowId, submission))
        advanceManager.request(tableId)
        "Rule decision submission sent"
    }

    /**
     * 將執行者標記為逾時，讓正式 fallback driver 在下一次推進時代為提交。
     *
     * @param context Brigadier 指令內容。
     * @return Brigadier 指令結果碼。
     */
    private fun timeoutRuleDecision(context: CommandContext<CommandSourceStack>): Int = playerTableScope.runGameplay(context.source) { tableId, playerId ->
        val matchId = markDecisionTimedOut(tableId = tableId, playerId = playerId, gameRepository = gameRepository) ?: return@runGameplay "No game is running"
        advanceManager.request(tableId, matchId)
        "Rule decision timeout fallback requested"
    }

    /**
     * 關閉這張牌桌記錄中的規則選擇預覽，只在它仍是開著的視窗時關閉，其他選擇維持開著，見 [closeRuleDecisionPreview]。預覽記錄只在記憶體，伺服器
     * 重新載入後無法以這個指令關閉先前開啟的預覽。關閉後以
     * [GameDecisionAvailabilityService.reconcile] 校正並同步目前的決策計時狀態。
     *
     * @param context Brigadier 指令內容。
     * @return Brigadier 指令結果碼。
     */
    private fun cancelRuleDecision(context: CommandContext<CommandSourceStack>): Int = playerTableScope.runGameplay(context.source) { tableId, _ ->
        val previewWindowId = previewWindows.latest(tableId)
        val written = closeRuleDecisionPreview(tableId = tableId, gameRepository = gameRepository, previewWindowId = previewWindowId)
        if (written == RuleDecisionPreviewWrite.Closed) {
            previewWindows.closed(tableId, checkNotNull(previewWindowId) { "Only a remembered preview window can be closed" })
            decisionAvailabilityService.reconcile(tableId)
        }
        "Rule decision preview ${written.reply}"
    }

    /**
     * `/debug decision_hud` 的固定、可補全測試情境，使用內建或開發環境登記的動作用語。
     *
     * @property commandName 子指令名稱。
     * @property phase 預覽所處的決策階段。
     * @property isDiscardAnalysis 是否附帶捨牌分析資料。
     * @property selfDrawTileAssetKey 自己回合「摸到這張牌」情境的觸發牌資產鍵。例如計時器情境不給值。
     * @property ruleGroup 預覽所屬的規則分組，決定指令路徑與動作用語、振聽用語查詢用的規則模組。
     */
    internal enum class DecisionHudPreview(
        val commandName: String,
        val phase: PlayerDecisionPhaseDto = PlayerDecisionPhaseDto.OWN_TURN,
        val isDiscardAnalysis: Boolean = false,
        val selfDrawTileAssetKey: String? = null,
        val ruleGroup: DecisionHudRuleGroup = DecisionHudRuleGroup.RIICHI,
    ) {
        TIMER("timer"),
        CHI("chi", PlayerDecisionPhaseDto.DISCARD_REACTION),
        PON("pon", PlayerDecisionPhaseDto.DISCARD_REACTION),
        KAN("kan", PlayerDecisionPhaseDto.DISCARD_REACTION),
        RON("ron", PlayerDecisionPhaseDto.DISCARD_REACTION),
        TSUMO("tsumo", selfDrawTileAssetKey = "red_dragon"),
        RIICHI("riichi", selfDrawTileAssetKey = "m1"),
        ANKAN("ankan", selfDrawTileAssetKey = "m9"),
        KYUUSHU("kyuushu", selfDrawTileAssetKey = "east"),
        PULL_NORTH("pull_north", selfDrawTileAssetKey = "north", ruleGroup = DecisionHudRuleGroup.RIICHI_THREE_PLAYER),
        TEXT_CARD("text_card"),
        MIXED("mixed", PlayerDecisionPhaseDto.DISCARD_REACTION),
        TRANSPARENT_CALLS("transparent_calls", PlayerDecisionPhaseDto.DISCARD_REACTION),
        DISCARD_ANALYSIS("discard_analysis", isDiscardAnalysis = true),
        DISCARD_FURITEN("discard_furiten", isDiscardAnalysis = true),
        DISCARD_PERMANENT_FURITEN("discard_permanent_furiten", isDiscardAnalysis = true),
        DISCARD_MANY_WAITS("discard_many_waits", isDiscardAnalysis = true),
        DISCARD_NO_YAKU("discard_no_yaku", isDiscardAnalysis = true),
        DISCARD_BELOW_MINIMUM("discard_below_minimum", isDiscardAnalysis = true),
        DISCARD_TSUMO_ONLY("discard_tsumo_only", isDiscardAnalysis = true),
        DISCARD_MIXED_AVAILABILITY("discard_mixed_availability", isDiscardAnalysis = true),
        DISCARD_FURITEN_UNAVAILABLE("discard_furiten_unavailable", isDiscardAnalysis = true),
        TAIWAN_DISCARD_ANALYSIS("discard_analysis", isDiscardAnalysis = true, ruleGroup = DecisionHudRuleGroup.TAIWAN),
        TAIWAN_DISCARD_PASSED_WIN("discard_passed_win", isDiscardAnalysis = true, ruleGroup = DecisionHudRuleGroup.TAIWAN),
        TAIWAN_DISCARD_TSUMO_ONLY("discard_tsumo_only", isDiscardAnalysis = true, ruleGroup = DecisionHudRuleGroup.TAIWAN),
        TAIWAN_DISCARD_BELOW_MINIMUM("discard_below_minimum", isDiscardAnalysis = true, ruleGroup = DecisionHudRuleGroup.TAIWAN),
        TAIWAN_DISCARD_UNAVAILABLE("discard_unavailable", isDiscardAnalysis = true, ruleGroup = DecisionHudRuleGroup.TAIWAN),
        TAIWAN_DISCARD_MIXED("discard_mixed", isDiscardAnalysis = true, ruleGroup = DecisionHudRuleGroup.TAIWAN),
        DECISION_CONFIRM("decision_confirm", PlayerDecisionPhaseDto.RULE_DECISION),
        DECISION_CHOICE("decision_choice", PlayerDecisionPhaseDto.RULE_DECISION),
        DECISION_TILES("decision_tiles", PlayerDecisionPhaseDto.RULE_DECISION),
        ;

        /**
         * 建立此情境的提示 DTO。
         *
         * @param decisionKey 此次預覽的識別鍵。
         * @param analysisTileId 分析情境使用的臨時牌 UUID。不需要分析時為 null。
         * @return 包含動作或 rule decision 選項的提示。
         */
        fun prompt(decisionKey: String, analysisTileId: String?): PlayerDecisionPromptDto = PlayerDecisionPromptDto(
            matchId = null,
            decisionKey = decisionKey,
            ruleModuleId = ruleGroup.ruleModuleId,
            actions = actions(),
            triggerTileAssetKey = when {
                this == TRANSPARENT_CALLS -> "transparent_s5"
                phase == PlayerDecisionPhaseDto.DISCARD_REACTION -> "s5"
                else -> selfDrawTileAssetKey
            },
            triggerPlayerId = if (phase == PlayerDecisionPhaseDto.DISCARD_REACTION) Uuid.random().toString() else null,
            triggerPlayerName = if (phase == PlayerDecisionPhaseDto.DISCARD_REACTION) "AI 1" else null,
            triggerPlayerRelation = if (phase == PlayerDecisionPhaseDto.DISCARD_REACTION) DecisionPlayerRelationDto.LEFT else null,
            triggerActionId = if (phase == PlayerDecisionPhaseDto.DISCARD_REACTION) "mahjongcraft:discard" else null,
            ruleDecision = ruleDecision(),
            discardAnalyses = analysisTileId?.let { listOf(analysis(it)) }.orEmpty(),
            undiscardableTileIds = emptyList(),
        )

        /**
         * 建立此固定情境要顯示的動作候選與選牌需求。
         *
         * @return 此情境的 HUD 動作清單。不展示動作時為空集合。
         */
        private fun actions(): List<PlayerDecisionActionDto> {
            fun action(tokenName: String, actionId: String, tiles: List<String>, claimedIndex: Int? = null) = PlayerDecisionActionDto(
                token = "$commandName:$tokenName",
                actionId = actionId,
                previewTileAssetKeys = tiles,
                claimedTileIndex = claimedIndex,
                referenceTileAssetKey = null,
                tileSelection = null,
            )
            fun riichiAction() = PlayerDecisionActionDto(
                token = RiichiGameAction.Riichi.id,
                actionId = RiichiGameAction.Riichi.id,
                previewTileAssetKeys = listOf("m1", "m4", "m7", "p2", "p5", "p8", "s3", "s6", "s9"),
                tileSelection = PlayerDecisionActionTileSelectionDto(
                    eligibleTileIds = List(9) { Uuid.random().toString() },
                    minCount = 1,
                    maxCount = 1,
                    discardAnalyses = emptyList(),
                ),
                referenceTileAssetKey = null,
                claimedTileIndex = null,
            )
            fun textCardAction() = PlayerDecisionActionDto(
                token = "$commandName:text_card",
                actionId = DebugDecisionActionIds.TEXT_CARD,
                previewTileAssetKeys = emptyList(),
                claimedTileIndex = null,
                referenceTileAssetKey = null,
                tileSelection = null,
            )
            // 只有吃會標出鳴來的那張牌（三張牌花色/數值不同才有辨識意義）；碰／槓牌面彼此完全相同，不標記。
            return when (this) {
                CHI -> listOf(action("chi", BuiltInGameActionIds.CHI, listOf("s4", "s5", "s6"), claimedIndex = 1))
                PON -> listOf(action("pon", BuiltInGameActionIds.PON, listOf("p5", "p5", "p5")))
                KAN -> listOf(action(MinecraftKanActionTokenKeys.OPEN, BuiltInGameActionIds.KAN_OPEN, listOf("m9", "m9", "m9", "m9")))
                ANKAN -> listOf(action(MinecraftKanActionTokenKeys.CLOSED, BuiltInGameActionIds.KAN_CLOSED, listOf("m9", "m9", "m9", "m9")))
                RON -> listOf(action("ron", BuiltInGameActionIds.RON, listOf("s5")))
                TSUMO -> listOf(action("tsumo", BuiltInGameActionIds.TSUMO, listOf("red_dragon")))
                RIICHI -> listOf(riichiAction())
                TEXT_CARD -> listOf(textCardAction())
                KYUUSHU -> listOf(
                    element = PlayerDecisionActionDto(
                        token = "$commandName:kyuushu_kyuuhai",
                        actionId = RiichiExhaustiveDrawReason.KyuushuKyuuhai.id,
                        previewTileAssetKeys = listOf("m1", "m9", "p1", "p9", "s1", "s9", "east", "south", "west", "north", "white_dragon", "green_dragon"),
                        referenceTileAssetKey = null,
                        claimedTileIndex = null,
                        tileSelection = null,
                    ),
                )
                PULL_NORTH -> listOf(
                    element = PlayerDecisionActionDto(
                        token = "$commandName:pull_north",
                        actionId = RiichiGameAction.PullNorth.id,
                        previewTileAssetKeys = listOf("north"),
                        referenceTileAssetKey = null,
                        claimedTileIndex = null,
                        tileSelection = null,
                    ),
                )
                MIXED -> listOf(
                    action("chi", BuiltInGameActionIds.CHI, listOf("s4", "s5", "s6"), claimedIndex = 1),
                    action("pon", BuiltInGameActionIds.PON, listOf("s5", "s5", "s5")),
                    action(MinecraftKanActionTokenKeys.OPEN, BuiltInGameActionIds.KAN_OPEN, listOf("s5", "s5", "s5", "s5")),
                    action("ron", BuiltInGameActionIds.RON, listOf("s5")),
                    riichiAction(),
                    textCardAction(),
                    action("pass", BuiltInGameActionIds.PASS, emptyList()),
                )
                // 同種牌中透明與不透明的張各成一個選項：吃與碰都各有兩種用牌，透明牌只畫圖案並墊半透明白底。
                TRANSPARENT_CALLS -> listOf(
                    action("chi_transparent", BuiltInGameActionIds.CHI, listOf("transparent_s4", "transparent_s5", "transparent_s6"), claimedIndex = 1),
                    action("chi_mixed", BuiltInGameActionIds.CHI, listOf("s4", "transparent_s5", "transparent_s6"), claimedIndex = 1),
                    action("pon_transparent", BuiltInGameActionIds.PON, listOf("transparent_s5", "transparent_s5", "transparent_s5")),
                    action("pon_mixed", BuiltInGameActionIds.PON, listOf("transparent_s5", "transparent_s5", "s5")),
                    action("pass", BuiltInGameActionIds.PASS, emptyList()),
                )
                else -> emptyList()
            }
        }

        /**
         * 取得此情境使用的 rule decision prompt。
         *
         * @return 確認、選項或選牌 prompt。非 rule decision 情境時為 null。
         */
        private fun ruleDecision(): RuleDecisionPromptDto? = when (this) {
            DECISION_CONFIRM -> RuleDecisionPromptDto.Confirmation(DEBUG_STEP_ID)
            DECISION_CHOICE -> RuleDecisionPromptDto.SingleChoice(DEBUG_STEP_ID, listOf("mahjongcraft:alpha", "mahjongcraft:beta", "mahjongcraft:gamma"), emptyMap(), null)
            DECISION_TILES -> RuleDecisionPromptDto.TileSelection(
                stepId = DEBUG_STEP_ID,
                eligibleTileIds = List(14) { Uuid.random().toString() },
                eligibleTileAssetKeys = listOf(
                    "m1", "m2", "m3", "m4", "m5", "m6", "m7", "m8", "m9", "p1", "p2", "p3", "p4", "p5",
                ),
                minCount = 3,
                maxCount = 3,
                groupByTileId = emptyMap(),
            )
            else -> null
        }

        /**
         * 建立指定分析情境的等待牌可用性資料。
         *
         * @param discardTileId 預覽中被捨棄牌的 UUID。
         * @return 此情境的聽牌與可和牌狀態資料。
         */
        private fun analysis(discardTileId: String): DiscardReadinessAnalysisDto {
            val tiles = when (this) {
                DISCARD_MANY_WAITS ->
                    buildList {
                        (1..9).mapTo(this) { TileDto.Numeric(SuitDto.CHARACTER, it) }
                        listOf(1, 9).mapTo(this) { TileDto.Numeric(SuitDto.DOT, it) }
                        listOf(1, 9).mapTo(this) { TileDto.Numeric(SuitDto.BAMBOO, it) }
                    }
                TAIWAN_DISCARD_MIXED -> listOf(2, 4, 6, 8).map { TileDto.Numeric(SuitDto.CHARACTER, it) }
                else -> listOf(2, 5, 8).map { TileDto.Numeric(SuitDto.CHARACTER, it) }
            }
            val availability = when (this) {
                DISCARD_NO_YAKU, DISCARD_FURITEN_UNAVAILABLE -> RiichiDiscardReadinessAnalyzer.StatusIds.WIN_NO_YAKU
                DISCARD_BELOW_MINIMUM -> RiichiDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM
                DISCARD_TSUMO_ONLY -> RiichiDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY
                TAIWAN_DISCARD_TSUMO_ONLY -> TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY
                TAIWAN_DISCARD_BELOW_MINIMUM -> TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM
                TAIWAN_DISCARD_UNAVAILABLE -> TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_NOT_AVAILABLE
                else -> WaitingTileAvailabilityIds.WIN_AVAILABLE
            }
            return DiscardReadinessAnalysisDto(
                discardTileId = discardTileId,
                waitingTiles = tiles.mapIndexed { index, tile ->
                    WaitingTileAvailabilityDto(
                        tile = tile,
                        remainingCount = (3 - index).coerceAtLeast(0),
                        winAvailability = when (this) {
                            DISCARD_MIXED_AVAILABILITY -> RIICHI_MIXED_AVAILABILITY_CYCLE[index % RIICHI_MIXED_AVAILABILITY_CYCLE.size]
                            TAIWAN_DISCARD_MIXED -> TAIWAN_MIXED_AVAILABILITY_CYCLE[index % TAIWAN_MIXED_AVAILABILITY_CYCLE.size]
                            else -> availability
                        },
                    )
                },
                statusIndicatorId = when (this) {
                    DISCARD_FURITEN, DISCARD_FURITEN_UNAVAILABLE -> RiichiDiscardReadinessAnalyzer.StatusIds.DISCARD_FURITEN
                    DISCARD_PERMANENT_FURITEN -> RiichiDiscardReadinessAnalyzer.StatusIds.PERMANENT_FURITEN
                    TAIWAN_DISCARD_PASSED_WIN -> TaiwanDiscardReadinessAnalyzer.StatusIds.PASSED_WIN
                    else -> null
                },
            )
        }

        private companion object {
            /** [DISCARD_MIXED_AVAILABILITY] 逐張輪流展示的和牌可用性命名字串。 */
            val RIICHI_MIXED_AVAILABILITY_CYCLE = listOf(
                WaitingTileAvailabilityIds.WIN_AVAILABLE,
                RiichiDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY,
                RiichiDiscardReadinessAnalyzer.StatusIds.WIN_NO_YAKU,
                RiichiDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM,
            )

            /** [TAIWAN_DISCARD_MIXED] 逐張展示的台灣麻將胡牌資格。 */
            val TAIWAN_MIXED_AVAILABILITY_CYCLE = listOf(
                WaitingTileAvailabilityIds.WIN_AVAILABLE,
                TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY,
                TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM,
                TaiwanDiscardReadinessAnalyzer.StatusIds.WIN_NOT_AVAILABLE,
            )
        }
    }

    /** 程序常駐的指令子樹與節點名稱。 */
    internal companion object {
        /**
         * 建立涵蓋操作、立直、分析及 rule decision 的 HUD 預覽指令：各預覽依規則分組放在 [DecisionHudRuleGroup] 的 literal
         * 底下，`clear` 不分規則。literal 節點同時提供完整 tab 補全。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return `decision_hud` 指令節點。
         */
        fun buildDecisionHudCommand(commands: WorldCommands<DebugDecisionCommand>): LiteralArgumentBuilder<CommandSourceStack> = DecisionHudRuleGroup.entries.fold(
            initial = literal(DECISION_HUD_SUBCOMMAND).then(
                literal(CLEAR_ARGUMENT).executes { context -> commands.execute(context.source) { it.clearDecisionHud(context.source) } },
            ),
        ) { node, group ->
            node.then(
                DecisionHudPreview.entries.filter { it.ruleGroup == group }.fold(literal(group.commandName)) { groupNode, preview ->
                    groupNode.then(
                        literal(preview.commandName).executes { context -> commands.execute(context.source) { it.previewDecisionHud(context.source, preview) } },
                    )
                },
            )
        }

        /**
         * 建立 development-only rule decision 測試指令樹。選項與牌的補全依這次存檔中執行者目前的 rule decision。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return `rule_decision` 指令節點。
         */
        fun buildRuleDecisionCommand(commands: WorldCommands<DebugDecisionCommand>): LiteralArgumentBuilder<CommandSourceStack> = literal(RULE_DECISION_SUBCOMMAND)
            .then(
                literal(START_ARGUMENT)
                    .then(
                        literal(CONFIRM_ARGUMENT)
                            .executes { context -> commands.execute(context.source) { it.startRuleDecision(context.source, RuleDecisionPreview.CONFIRM) } },
                    )
                    .then(
                        literal(CHOICE_ARGUMENT)
                            .executes { context -> commands.execute(context.source) { it.startRuleDecision(context.source, RuleDecisionPreview.CHOICE) } },
                    )
                    .then(
                        literal(TILES_ARGUMENT)
                            .executes { context -> commands.execute(context.source) { it.startRuleDecision(context.source, RuleDecisionPreview.TILES) } }
                            .then(
                                argument(MIN_COUNT_ARGUMENT, IntegerArgumentType.integer(1)).then(
                                    argument(MAX_COUNT_ARGUMENT, IntegerArgumentType.integer(1)).executes { context ->
                                        commands.execute(context.source) {
                                            it.startRuleDecision(
                                                source = context.source,
                                                preview = RuleDecisionPreview.TILES,
                                                minCount = IntegerArgumentType.getInteger(context, MIN_COUNT_ARGUMENT),
                                                maxCount = IntegerArgumentType.getInteger(context, MAX_COUNT_ARGUMENT),
                                            )
                                        }
                                    },
                                ),
                            ),
                    ),
            )
            .then(
                literal(SUBMIT_ARGUMENT)
                    .then(
                        literal(CONFIRM_ARGUMENT)
                            .executes { context -> commands.execute(context.source) { it.submitRuleDecision(context.source, RuleDecisionSubmission.Confirmed) } },
                    )
                    .then(
                        literal(CHOICE_ARGUMENT).then(
                            argument(OPTION_ID_ARGUMENT, IdentifierArgument.id())
                                .suggests { context, builder ->
                                    commands.suggest(context.source, builder) { it.suggestRuleDecisionOptions(context, builder) }
                                }
                                .executes { context ->
                                    commands.execute(context.source) {
                                        it.submitRuleDecision(
                                            source = context.source,
                                            submission = RuleDecisionSubmission.Choice(
                                                optionId = IdentifierArgument.getId(context, OPTION_ID_ARGUMENT).toString(),
                                            ),
                                        )
                                    }
                                },
                        ),
                    )
                    .then(
                        literal(TILES_ARGUMENT).then(
                            argument(TILE_IDS_ARGUMENT, StringArgumentType.greedyString())
                                .suggests { context, builder ->
                                    commands.suggest(context.source, builder) { it.suggestRuleDecisionTileIds(context, builder) }
                                }
                                .executes { context ->
                                    val tileIds = StringArgumentType.getString(context, TILE_IDS_ARGUMENT)
                                        .split(' ')
                                        .filter(String::isNotBlank)
                                        .map { Uuid.parse(it) }
                                        .toSet()
                                    commands.execute(context.source) { it.submitRuleDecision(context.source, RuleDecisionSubmission.Tiles(tileIds)) }
                                },
                        ),
                    ),
            )
            .then(literal(TIMEOUT_ARGUMENT).executes { context -> commands.execute(context.source) { it.timeoutRuleDecision(context) } })
            .then(literal(CANCEL_ARGUMENT).executes { context -> commands.execute(context.source) { it.cancelRuleDecision(context) } })

        /** `rule decision` 子指令 literal。 */
        const val RULE_DECISION_SUBCOMMAND: String = "rule_decision"

        /** 建立測試 rule decision 的 literal。 */
        const val START_ARGUMENT: String = "start"

        /** 送出 rule decision 的 literal。 */
        const val SUBMIT_ARGUMENT: String = "submit"

        /** 單純確認步驟的 literal。 */
        const val CONFIRM_ARGUMENT: String = "confirm"

        /** 單選步驟的 literal。 */
        const val CHOICE_ARGUMENT: String = "choice"

        /** 選牌步驟的 literal。 */
        const val TILES_ARGUMENT: String = "tiles"

        /** 逾時 fallback 的 literal。 */
        const val TIMEOUT_ARGUMENT: String = "timeout"

        /** 取消 rule decision 的 literal。 */
        const val CANCEL_ARGUMENT: String = "cancel"

        /** 單選 option ID 引數名稱。 */
        const val OPTION_ID_ARGUMENT: String = "option_id"

        /** 選牌 UUID 清單引數名稱。 */
        const val TILE_IDS_ARGUMENT: String = "tile_ids"

        /** 清除 HUD 預覽的 literal。 */
        const val CLEAR_ARGUMENT: String = "clear"

        /** HUD 預覽規則選擇使用的步驟 ID。沒有登記名稱，面板不顯示步驟名稱。 */
        const val DEBUG_STEP_ID: String = "mahjongcraft:debug/decision_hud"

        /** `decision_hud` 子指令 literal。 */
        const val DECISION_HUD_SUBCOMMAND: String = "decision_hud"

        /** HUD 預覽臨時牌的存活時間。 */
        const val DEBUG_HUD_DURATION_TICKS: Long = 20L * 30L

        /** 選牌步驟最少張數引數名稱。 */
        const val MIN_COUNT_ARGUMENT: String = "min_count"

        /** 選牌步驟最多張數引數名稱。 */
        const val MAX_COUNT_ARGUMENT: String = "max_count"

        /** 單選步驟使用的固定 option ID。 */
        val DEBUG_OPTION_IDS: List<String> = listOf("mahjongcraft:alpha", "mahjongcraft:beta", "mahjongcraft:gamma")

        /**
         * Development rule decision 測試步驟種類。
         *
         * @property stepId 測試步驟的完整 ID。
         */
        enum class RuleDecisionPreview(val stepId: String) {
            CONFIRM(MahjongCraftMetadata.id("debug/rule_decision_confirm")),
            CHOICE(MahjongCraftMetadata.id("debug/rule_decision_choice")),
            TILES(MahjongCraftMetadata.id("debug/rule_decision_tiles")),
        }

        /** Brigadier 成功回傳值。 */
        const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        const val COMMAND_FAILURE: Int = 0
    }
}

/**
 * 把 [playerId] 標記為強制自動操作，比照決策逾時，讓之後的推進代為提交。沒有對局時不寫入。
 *
 * @param tableId 牌桌識別碼。
 * @param playerId 要標記的玩家。
 * @param gameRepository 讀取並寫入對局。
 * @return 標記的場次，之後的推進只推進這一場。沒有對局時為 null。
 */
internal suspend fun markDecisionTimedOut(tableId: Uuid, playerId: Uuid, gameRepository: GameRepository): Uuid? = gameRepository.updateGame(tableId) { game ->
    game?.copy(forcedAutoPlayPlayerIds = game.forcedAutoPlayPlayerIds + playerId) to game?.matchId
}
