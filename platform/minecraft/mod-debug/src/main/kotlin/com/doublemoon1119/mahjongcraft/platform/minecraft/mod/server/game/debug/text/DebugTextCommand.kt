package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.text

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.format.protocol.config.toDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.rule.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.action.GameActionVocabularyRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.action.BuiltInGameActionIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftConfigCommandKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config.ServerConfigManager
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.DebugWorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewDefaults
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.buildMatchResultChatText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.buildRoundResultChatText
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.configShowMessage
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.text.serverConfigEntries
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.WinSettlementTextKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import kotlinx.serialization.encodeToString
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.literal
import net.minecraft.network.chat.Component
import kotlin.uuid.toKotlinUuid

/**
 * 建立 `/mahjongcraft debug hovered_text`：正式聊天訊息與 hover tooltip builder 的排版預覽。
 *
 * 這組子指令依「驗證哪一個 Text builder」分組，不是依預覽內容分組——三個結算節點直接呼叫
 * [buildRoundResultChatText] 與 [buildMatchResultChatText] 並餵入固定取樣資料，另外三個分別走開桌位置、
 * 對局設定與伺服器設定的正式訊息組裝路徑。全部只送出文字，不生成任何 entity、不排任何演出，也不改動
 * 任何權威狀態。
 *
 * @property feedbackPublisher 送出開桌位置與對局設定訊息。
 * @property serverConfigManager 提供伺服器設定的顯示路徑與目前內容。
 * @property json 序列化設定 DTO，供設定訊息比對變動項目。
 * @property networkRegistries 將設定轉成網路 DTO 時使用的 registry。
 * @property actionVocabularyRegistry 結算預覽標題使用的動作名稱。
 */
class DebugTextCommand(
    private val feedbackPublisher: MinecraftPlayerFeedbackPublisher,
    private val serverConfigManager: ServerConfigManager,
    private val json: NetworkJson,
    private val networkRegistries: NetworkDtoRegistries,
    private val actionVocabularyRegistry: GameActionVocabularyRegistry,
) {
    /** 中立規則的榮和名稱。 */
    private fun ronLabelKey(): String = requireNotNull(actionVocabularyRegistry.find(null, BuiltInGameActionIds.RON)) { "Ron has a built-in label" }.labelKey

    /**
     * `hovered_text exhaustive_draw_settlement`：以正式 builder 發送一筆可懸停檢查的 round-result 訊息。
     *
     * @param source 指令呼叫來源。
     * @return Brigadier 命令結果碼。
     */
    private fun previewExhaustiveDrawSettlementHoveredText(source: CommandSourceStack): Int {
        val details = Component.empty()
        HOVERED_TEXT_SAMPLE_ROWS.forEachIndexed { index, row ->
            if (index > 0) details.append(Component.literal("\n"))
            details.append(
                Component.translatable(
                    MinecraftMessageKeys.ROUND_RESULT_PLAYER_LINE,
                    row.playerName,
                    row.previousRank.toString(),
                    row.currentRank.toString(),
                    row.rankSymbol,
                    row.previousScore.toString(),
                    row.currentScore.toString(),
                ),
            )
        }
        source.sendSuccess(
            {
                buildRoundResultChatText(
                    actionText = Component.translatable(MinecraftMessageKeys.GAME_ACTION_EXHAUSTIVE_DRAW),
                    details = details,
                    roundContinues = false,
                )
            },
            false,
        )
        return COMMAND_SUCCESS
    }

    /**
     * `hovered_text win_settlement`：以正式 round-result builder 預覽胡牌結算摘要。
     *
     * @param source 指令呼叫來源。
     * @return Brigadier 命令結果碼。
     */
    private fun previewWinSettlementHoveredText(source: CommandSourceStack): Int {
        val details = Component.empty()
            .append(Component.translatable(WinSettlementTextKeys.RON_RELATIONSHIP, "Player", "AI 1"))
            .append(Component.literal("\n"))
            .append(Component.translatable(RiichiTranslationKeys.SETTLEMENT_HAN_FU, "3", "30"))
            .append(Component.literal("\n"))
            .append(Component.translatable(WinSettlementTextKeys.TOTAL_SCORE, "7700"))
        source.sendSuccess(
            { buildRoundResultChatText(Component.translatable(ronLabelKey()), details, roundContinues = false) },
            false,
        )
        return COMMAND_SUCCESS
    }

    /**
     * `hovered_text match_settlement`：以正式 match-result builder 預覽最終排行 hover。
     *
     * @param source 指令呼叫來源。
     * @return Brigadier 命令結果碼。
     */
    private fun previewMatchSettlementHoveredText(source: CommandSourceStack): Int {
        val details = Component.empty()
        listOf("PlayerLongName123" to "120000", "AI 1" to "45000", "PlayerC" to "25000", "PlayerD" to "-12000")
            .forEachIndexed { index, (name, score) ->
                if (index > 0) details.append(Component.literal("\n"))
                details.append(Component.translatable(MinecraftMessageKeys.RANKING_LINE, (index + 1).toString(), name, score))
            }
        source.sendSuccess({ buildMatchResultChatText(details) }, false)
        return COMMAND_SUCCESS
    }

    /**
     * 使用正式 feedback publisher 發送建立牌桌位置的 hover 預覽。
     *
     * @param source 指令呼叫來源。
     * @return Brigadier 命令結果碼。
     */
    private fun previewGameCreatedLocationHoveredText(source: CommandSourceStack): Int {
        val player = source.player ?: return COMMAND_FAILURE
        feedbackPublisher.publish(
            playerId = player.uuid.toKotlinUuid(),
            feedback = MinecraftPlayerFeedback.GameCreated(
                location = TableLocation(
                    dimensionId = player.level().dimension().location().toString(),
                    x = player.blockX,
                    y = player.blockY,
                    z = player.blockZ,
                ),
            ),
        )
        return COMMAND_SUCCESS
    }

    /**
     * 使用正式 feedback publisher 發送遊戲設定 show／changed／unchanged hover 預覽。
     *
     * @param source 指令呼叫來源。
     * @param variant 設定顯示狀態，使用 `show`、`changed` 或 `unchanged`。
     * @return Brigadier 命令結果碼。
     */
    private fun previewGameConfigHoveredText(source: CommandSourceStack, variant: String): Int {
        val player = source.player ?: return COMMAND_FAILURE
        val current = json.encodeToString(GameConfig(DebugPreviewDefaults.RULE_CONFIG).toDto(networkRegistries))
        val changed = json.encodeToString(
            value = GameConfig(DebugPreviewDefaults.RULE_CONFIG, GameFlowConfig(timeControl = ActionTimeControl.Short)).toDto(networkRegistries),
        )
        val feedback = when (variant) {
            CHANGED_ARGUMENT -> MinecraftPlayerFeedback.GameConfigChanged(current, changed)
            UNCHANGED_ARGUMENT -> MinecraftPlayerFeedback.GameConfigUnchanged(current)
            else -> MinecraftPlayerFeedback.ShowGameConfig(current)
        }
        feedbackPublisher.publish(player.uuid.toKotlinUuid(), feedback)
        return COMMAND_SUCCESS
    }

    /**
     * 使用正式 config builder 發送目前 server config 的 hover 預覽。
     *
     * @param source 指令呼叫來源。
     * @return Brigadier 命令結果碼。
     */
    private fun previewServerConfigHoveredText(source: CommandSourceStack): Int {
        source.sendSuccess(
            {
                configShowMessage(
                    configName = Component.translatable(MinecraftConfigCommandKeys.SERVER_CONFIG),
                    displayPath = serverConfigManager.displayPath,
                    entries = serverConfigEntries(serverConfigManager.current),
                )
            },
            false,
        )
        return COMMAND_SUCCESS
    }

    /**
     * 正式 round-result hover builder 的單列測試資料。
     *
     * @property playerName 顯示名稱。
     * @property previousRank 前一排名次。
     * @property currentRank 本次排名次。
     * @property rankSymbol 名次變化符號。
     * @property previousScore 前一分數。
     * @property currentScore 本次分數。
     */
    private data class HoveredTextSampleRow(
        val playerName: String,
        val previousRank: Int,
        val currentRank: Int,
        val rankSymbol: String,
        val previousScore: Int,
        val currentScore: Int,
    )

    /** 程序常駐的指令子樹與節點名稱。 */
    internal companion object {
        /**
         * 建立 `hovered_text` 的六種訊息排版預覽。
         *
         * @param commands 執行時取得所屬存檔 debug 處理物件的查找。
         * @return 可掛入 debug 指令樹的節點。
         */
        fun buildHoveredTextCommand(commands: DebugWorldCommands): LiteralArgumentBuilder<CommandSourceStack> = literal(HOVERED_TEXT_SUBCOMMAND)
            .then(
                literal(EXHAUSTIVE_DRAW_SETTLEMENT_ARGUMENT)
                    .executes { context -> commands.execute(context.source) { it.text.previewExhaustiveDrawSettlementHoveredText(context.source) } },
            )
            .then(
                literal(WIN_SETTLEMENT_ARGUMENT)
                    .executes { context -> commands.execute(context.source) { it.text.previewWinSettlementHoveredText(context.source) } },
            )
            .then(
                literal(MATCH_SETTLEMENT_ARGUMENT)
                    .executes { context -> commands.execute(context.source) { it.text.previewMatchSettlementHoveredText(context.source) } },
            )
            .then(
                literal(GAME_CREATED_LOCATION_ARGUMENT)
                    .executes { context -> commands.execute(context.source) { it.text.previewGameCreatedLocationHoveredText(context.source) } },
            )
            .then(
                literal(GAME_CONFIG_ARGUMENT)
                    .then(literal(SHOW_ARGUMENT).executes { context -> commands.execute(context.source) { it.text.previewGameConfigHoveredText(context.source, SHOW_ARGUMENT) } })
                    .then(
                        literal(CHANGED_ARGUMENT)
                            .executes { context -> commands.execute(context.source) { it.text.previewGameConfigHoveredText(context.source, CHANGED_ARGUMENT) } },
                    )
                    .then(
                        literal(UNCHANGED_ARGUMENT)
                            .executes { context -> commands.execute(context.source) { it.text.previewGameConfigHoveredText(context.source, UNCHANGED_ARGUMENT) } },
                    ),
            )
            .then(literal(SERVER_CONFIG_ARGUMENT).executes { context -> commands.execute(context.source) { it.text.previewServerConfigHoveredText(context.source) } })

        /** `hovered_text` 子指令 literal。 */
        const val HOVERED_TEXT_SUBCOMMAND: String = "hovered_text"

        /** 流局結算 hover 文字 literal。 */
        const val EXHAUSTIVE_DRAW_SETTLEMENT_ARGUMENT: String = "exhaustive_draw_settlement"

        /** 胡牌結算 hover 文字 literal。 */
        const val WIN_SETTLEMENT_ARGUMENT: String = "win_settlement"

        /** 終局結算 hover 文字 literal。 */
        const val MATCH_SETTLEMENT_ARGUMENT: String = "match_settlement"

        /** 開桌位置 hover 文字 literal。 */
        const val GAME_CREATED_LOCATION_ARGUMENT: String = "game_created_location"

        /** 對局設定訊息 literal。 */
        const val GAME_CONFIG_ARGUMENT: String = "game_config"

        /** 伺服器設定訊息 literal。 */
        const val SERVER_CONFIG_ARGUMENT: String = "server_config"

        /** 顯示完整設定的 literal。 */
        const val SHOW_ARGUMENT: String = "show"

        /** 只顯示有變動項目的 literal。 */
        const val CHANGED_ARGUMENT: String = "changed"

        /** 顯示未變動狀態的 literal。 */
        const val UNCHANGED_ARGUMENT: String = "unchanged"

        /** 正式 round-result hover builder 的固定取樣資料。 */
        private val HOVERED_TEXT_SAMPLE_ROWS: List<HoveredTextSampleRow> = listOf(
            HoveredTextSampleRow("Player", 4, 1, "↑", 16_000, 34_000),
            HoveredTextSampleRow("AI 1", 1, 2, "↓", 31_000, 25_000),
            HoveredTextSampleRow("AI 2", 2, 3, "↓", 28_000, 22_000),
            HoveredTextSampleRow("AI 3", 3, 4, "↓", 25_000, 19_000),
        )

        /** Brigadier 成功回傳值。 */
        const val COMMAND_SUCCESS: Int = 1

        /** Brigadier 失敗回傳值。 */
        const val COMMAND_FAILURE: Int = 0
    }
}
