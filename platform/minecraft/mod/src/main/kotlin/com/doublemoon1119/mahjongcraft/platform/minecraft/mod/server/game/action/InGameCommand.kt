package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.action

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.metadata.v0.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.decision.RuleDecisionDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.GameActionCandidateResolver
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.HandTileCandidate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision.OpenRuleDecision
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.suggestAsync
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.displayText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.toDisplayText
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionQuestion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.MinecraftTileAssetRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.asset.TileEmojiRegistry
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import kotlinx.coroutines.launch
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.argument
import net.minecraft.commands.Commands.literal
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.CompletableFuture
import kotlin.uuid.toKotlinUuid

/**
 * `/mahjongcraft game` 底下的對局階段玩家指令：`hand`、`discard`、`action`、`decide`。
 *
 * - `room` 專屬房間等待階段，`game` 專屬進行中的對局，見 `RoomCommand` KDoc。
 * - 摸牌不開放指令，由伺服器自動觸發，見 [MahjongTableGameActionService] KDoc。
 * - 碰／吃／槓／胡／自摸／過統一透過 `action` 一個指令處理。候選項目由 [GameActionCandidateResolver]
 *   依目前搶槓、回應捨牌或自己回合的情境算出，玩家不需要自己組動作內容。
 * - 規則要求玩家做的選擇（例如定缺、換三張）以 `decide` 回答，內容隨規則而異，見 [OpenRuleDecision]。
 * - `discard`／`action` 的候選 token 是可讀的牌面或動作簡寫（見 [GameActionCandidateResolver] KDoc），不看 tooltip 也懂。
 * - 第三方牌種的候選 token 可能帶命名空間冒號，因此引數用 [StringArgumentType.string]（而非 [StringArgumentType.word]），
 *   補全時用 [StringArgumentType.escapeIfRequired]，與 `RoomCommand` 策略引數相同。佔用指令剩下全部文字的引數不解讀引號，
 *   補全時直接用原本的 token。
 *
 * @property candidateResolver 依玩家目前桌況列出手牌／合法動作候選項目。
 * @property gameActionService 實際執行對局動作的服務。
 * @property feedbackPublisher 候選 token 無法解析時的回饋。
 * @property actionVocabularyRegistry 依對局規則解析候選動作的用語。
 * @property exhaustiveDrawReasonDisplayNameRegistry 解析規則專屬流局動作名稱。
 * @property tileDisplayNameRegistry 解析候選 tooltip 用的牌面顯示名稱。
 * @property tileAssetRegistry 解析候選 tooltip 牌面 emoji 用的 asset key。
 * @property tileEmojiRegistry 解析候選 tooltip 牌面 emoji 字元。
 * @property ruleDecisionDisplayNames 解析規則選擇的步驟與選項名稱。
 * @property scope 橋接 suggestion provider 內部 suspend 查詢與 Brigadier 同步 API 的協程 scope。
 */
class InGameCommand(
    private val candidateResolver: GameActionCandidateResolver,
    private val gameActionService: MahjongTableGameActionService,
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val actionVocabularyRegistry: GameActionVocabularyRegistry,
    private val exhaustiveDrawReasonDisplayNameRegistry: ExhaustiveDrawReasonDisplayNameRegistry,
    private val tileDisplayNameRegistry: TileDisplayNameRegistry,
    private val tileAssetRegistry: MinecraftTileAssetRegistry,
    private val tileEmojiRegistry: TileEmojiRegistry,
    private val ruleDecisionDisplayNames: RuleDecisionDisplayNameRegistry,
    private val scope: AppCoroutineScope,
) {
    /**
     * 顯示執行指令玩家目前的手牌與可執行動作。
     *
     * @param source 指令呼叫來源。
     * @return Brigadier 命令結果碼。
     */
    internal fun hand(source: CommandSourceStack): Int = withPlayer(source) { player ->
        gameActionService.showHand(player)
    }

    /**
     * 打出指令帶入的候選手牌。
     *
     * @param context 含有指令來源與手牌候選 token 的 Brigadier 情境。
     * @return Brigadier 命令結果碼。
     */
    internal fun discard(context: CommandContext<CommandSourceStack>): Int = withPlayer(context.source) { player ->
        val token = StringArgumentType.getString(context, TILE_ARGUMENT)
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            val tileId = candidateResolver.listHandTileCandidates(playerId).firstOrNull { it.token == token }?.tileId
            if (tileId == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.IllegalGameAction)
                return@launch
            }
            gameActionService.discard(player, tileId)
        }
    }

    /**
     * 執行指令帶入的候選動作與額外選牌。
     *
     * @param context 含有指令來源與動作候選 token 的 Brigadier 情境。
     * @param tileTokens 額外選取的手牌候選 token。
     * @return Brigadier 命令結果碼。
     */
    internal fun act(context: CommandContext<CommandSourceStack>, tileTokens: List<String>): Int = withPlayer(context.source) { player ->
        val token = StringArgumentType.getString(context, ACTION_ARGUMENT)
        val playerId = player.uuid.toKotlinUuid()
        scope.launch {
            val resolved = candidateResolver.resolveActionSelection(playerId, token, tileTokens)
            if (resolved == null) {
                feedbackPublisher.publish(playerId, MinecraftPlayerFeedback.IllegalGameAction)
                return@launch
            }
            gameActionService.act(player, resolved.candidate, resolved.selectedTileIds, resolved.decision)
        }
    }

    /**
     * 回答規則目前要玩家做的選擇。
     *
     * @param context 含有指令來源與回答內容的 Brigadier 情境。
     * @return Brigadier 命令結果碼。
     */
    internal fun decide(context: CommandContext<CommandSourceStack>): Int = withPlayer(context.source) { player ->
        gameActionService.decide(player, parseTokens(context, DECISION_ARGUMENT))
    }

    /**
     * 解析執行指令的玩家，非玩家（例如主控台）執行時直接以指令失敗回應。
     *
     * @param source 指令呼叫來源。
     * @param action 以來源玩家執行的動作。
     * @return Brigadier 命令結果碼。
     */
    private fun withPlayer(source: CommandSourceStack, action: (ServerPlayer) -> Unit): Int {
        val player = source.player ?: return COMMAND_FAILURE
        action(player)
        return COMMAND_SUCCESS
    }

    /**
     * 列出執行指令玩家目前手牌，作為 `discard` 的候選建議，tooltip 顯示牌面文字。
     *
     * @param context Brigadier 補全情境。
     * @param builder 收集候選與 tooltip 並建立建議結果。
     * @return 非同步建立的候選建議。
     */
    internal fun suggestHandTiles(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val player = context.source.player ?: return builder.buildFuture()
        return scope.suggestAsync(builder) {
            candidateResolver.listHandTileCandidates(player.uuid.toKotlinUuid()).forEach { candidate ->
                builder.suggest(
                    StringArgumentType.escapeIfRequired(candidate.token),
                    candidate.tile.toDisplayText(tileDisplayNameRegistry, tileAssetRegistry, tileEmojiRegistry),
                )
            }
            builder.build()
        }
    }

    /**
     * 列出執行指令玩家目前合法的特殊動作，作為 `action` 的候選建議，tooltip 顯示動作文字。
     *
     * @param context Brigadier 補全情境。
     * @param builder 收集候選與 tooltip 並建立建議結果。
     * @return 非同步建立的候選建議。
     */
    internal fun suggestActions(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val player = context.source.player ?: return builder.buildFuture()
        return scope.suggestAsync(builder) {
            val resolved = candidateResolver.resolveActionCandidates(player.uuid.toKotlinUuid())
            resolved?.actions.orEmpty().forEach { candidate ->
                builder.suggest(
                    StringArgumentType.escapeIfRequired(candidate.token),
                    candidate.action.toDisplayText(
                        referenceTile = candidate.referenceTile,
                        ruleModuleId = resolved?.ruleModuleId,
                        actionVocabularyRegistry = actionVocabularyRegistry,
                        displayNameRegistry = tileDisplayNameRegistry,
                        tileAssetRegistry = tileAssetRegistry,
                        tileEmojiRegistry = tileEmojiRegistry,
                        exhaustiveDrawReasonDisplayNameRegistry = exhaustiveDrawReasonDisplayNameRegistry,
                    ),
                )
            }
            builder.build()
        }
    }

    /**
     * 列出目前 action 引數指定動作可接受的額外手牌候選。
     *
     * @param context 含有玩家來源及 action token 的 Brigadier 情境。
     * @param builder 收集目前選牌 token 的候選。
     * @return 非同步建立的候選建議。
     */
    internal fun suggestActionTiles(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val player = context.source.player ?: return builder.buildFuture()
        return scope.suggestAsync(builder) {
            val completedTokens = completedTokens(builder)
            val currentTokenBuilder = currentTokenBuilder(builder)
            val playerId = player.uuid.toKotlinUuid()
            val actionToken = StringArgumentType.getString(context, ACTION_ARGUMENT)
            val candidate = candidateResolver.listActionCandidates(playerId).firstOrNull { it.token == actionToken }
            candidate?.let { candidateResolver.listTileSelectionCandidates(playerId, it) }
                .orEmpty()
                .filterNot { it.token in completedTokens }
                .forEach { tile -> currentTokenBuilder.suggestTile(tile) }
            currentTokenBuilder.build()
        }
    }

    /**
     * 列出規則目前的選擇可以輸入的內容，tooltip 顯示選項名稱或牌面。沒有等這位玩家回答的選擇時不列出。
     *
     * @param context 含有玩家來源的 Brigadier 情境。
     * @param builder 收集目前輸入的文字的候選。
     * @return 非同步建立的候選建議。
     */
    internal fun suggestDecision(
        context: CommandContext<CommandSourceStack>,
        builder: SuggestionsBuilder,
    ): CompletableFuture<Suggestions> {
        val player = context.source.player ?: return builder.buildFuture()
        return scope.suggestAsync(builder) {
            val completedTokens = completedTokens(builder)
            val currentTokenBuilder = currentTokenBuilder(builder)
            val open = candidateResolver.resolveRuleDecision(player.uuid.toKotlinUuid())
            if (open != null) {
                fun suggest(token: String, tooltip: Component) {
                    if (token.startsWith(currentTokenBuilder.remaining, ignoreCase = true)) currentTokenBuilder.suggest(token, tooltip)
                }
                if (completedTokens.isEmpty()) {
                    if (open.acceptsConfirm) suggest(RuleDecisionQuestion.Confirmation.TOKEN, ruleDecisionDisplayNames.displayText(open.stepId))
                    open.options.forEach { suggest(it.token, ruleDecisionDisplayNames.displayText(it.optionId)) }
                }
                open.nextTiles(completedTokens)
                    .filter { it.token.startsWith(currentTokenBuilder.remaining, ignoreCase = true) }
                    .forEach { currentTokenBuilder.suggestTile(it) }
            }
            currentTokenBuilder.build()
        }
    }

    /**
     * 取得佔用指令剩下全部文字的引數中，已經輸入完、後面接著空白的文字。
     *
     * @param builder 補全建構器。
     * @return 已經輸入完的文字。
     */
    private fun completedTokens(builder: SuggestionsBuilder): List<String> = builder.remaining
        .trimStart()
        .split(Regex("\\s+"))
        .dropLast(1)
        .filter(String::isNotBlank)

    /**
     * 建立只取代目前正在輸入的那一段文字的補全建構器。
     *
     * @param builder 整個引數的補全建構器。
     * @return 從最後一個空白之後開始的補全建構器。
     */
    private fun currentTokenBuilder(builder: SuggestionsBuilder): SuggestionsBuilder = builder.createOffset(builder.start + builder.remaining.lastIndexOf(' ') + 1)

    /**
     * 將手牌候選加入目前的 Brigadier 建議清單，用在佔用指令剩下全部文字的引數。
     *
     * @param candidate 要加入建議清單的手牌候選。
     */
    private fun SuggestionsBuilder.suggestTile(candidate: HandTileCandidate) {
        suggest(
            candidate.token,
            candidate.tile.toDisplayText(tileDisplayNameRegistry, tileAssetRegistry, tileEmojiRegistry),
        )
    }

    /** 程序層的指令樹登記與指令常數。 */
    companion object {
        /**
         * 手牌引數名稱（`discard` 使用）。值是 [GameActionCandidateResolver] 依玩家當下
         * 手牌動態算出的 candidate token，對應一張實體牌。
         */
        private const val TILE_ARGUMENT: String = "tile"

        /** 候選動作引數名稱（`action` 使用）。 */
        private const val ACTION_ARGUMENT: String = "action"

        /** 動作額外選牌的 greedy string 引數名稱。 */
        private const val ACTION_TILES_ARGUMENT: String = "tiles"

        /** 規則選擇的回答引數名稱（`decide` 使用）。 */
        private const val DECISION_ARGUMENT: String = "answer"

        /** Brigadier 成功回傳值。 */
        private const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        private const val COMMAND_FAILURE: Int = 0

        /**
         * 將 greedy string 引數拆成不含空白的 token。
         *
         * @param context 含有 greedy string 值的 Brigadier 情境。
         * @param argumentName 要讀取的引數名稱。
         * @return 依輸入順序排列的非空白 token。
         */
        private fun parseTokens(context: CommandContext<CommandSourceStack>, argumentName: String): List<String> = StringArgumentType.getString(context, argumentName).split(Regex("\\s+")).filter(String::isNotBlank)

        /**
         * 將 `/mahjongcraft game hand|discard|action|decide` 加入每次建立的指令分派器。
         *
         * @param events 提供指令登記時機的伺服器事件來源。
         * @param commands 以指令來源找出所屬存檔的查找。
         */
        fun register(events: ServerEvents, commands: WorldCommands<InGameCommand>) {
            events.onRegisterCommands { dispatcher ->
                dispatcher.register(
                    literal(MinecraftModMetadata.MOD_ID)
                        .then(
                            literal("game")
                                .then(literal("hand").executes { context -> commands.execute(context.source) { it.hand(context.source) } })
                                .then(
                                    literal("discard")
                                        .then(
                                            argument(TILE_ARGUMENT, StringArgumentType.string())
                                                .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestHandTiles(context, builder) } }
                                                .executes { context -> commands.execute(context.source) { it.discard(context) } },
                                        ),
                                )
                                .then(
                                    literal("action")
                                        .then(
                                            argument(ACTION_ARGUMENT, StringArgumentType.string())
                                                .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestActions(context, builder) } }
                                                .executes { context -> commands.execute(context.source) { it.act(context, emptyList()) } }
                                                .then(
                                                    argument(ACTION_TILES_ARGUMENT, StringArgumentType.greedyString())
                                                        .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestActionTiles(context, builder) } }
                                                        .executes { context ->
                                                            commands.execute(context.source) {
                                                                it.act(context, parseTokens(context, ACTION_TILES_ARGUMENT))
                                                            }
                                                        },
                                                ),
                                        ),
                                )
                                .then(
                                    literal("decide")
                                        .then(
                                            argument(DECISION_ARGUMENT, StringArgumentType.greedyString())
                                                .suggests { context, builder -> commands.suggest(context.source, builder) { it.suggestDecision(context, builder) } }
                                                .executes { context -> commands.execute(context.source) { it.decide(context) } },
                                        ),
                                ),
                        ),
                )
            }
        }
    }
}
