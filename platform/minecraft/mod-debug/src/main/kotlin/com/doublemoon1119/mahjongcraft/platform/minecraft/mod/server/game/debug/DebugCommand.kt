@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.metadata.MinecraftModMetadata
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.animation.DebugAnimationCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.character.DebugSeatedParticipantCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.decision.DebugDecisionCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history.DebugHistoryCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation.DebugPresentationCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugProgressionCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.progression.DebugRoundCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.room.DebugRoomCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugGameScenarioRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugScenarioCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.DebugStressCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugTilePreviewSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.text.DebugTextCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldCommandLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.settlement.ExhaustiveDrawReasonDisplayNameRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.showcase.WinCelebrationShowcaseRegistry
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.literal

/**
 * 註冊 development-only、op 限定的 `/mahjongcraft debug ...` 指令根節點與各功能測試子指令。程序常駐，整個遊戲程序只有一份。
 *
 * 各子指令樹由專責的 family command 建立，本類別只把它們回傳的節點掛在既有位置：
 *
 * - `scenario`：[DebugScenarioCommand]
 * - `dice`、`deal`、`draw`、`discard`、`meld`：[DebugAnimationCommand]
 * - `win`、`showcase`、三種 settlement、`continuing_win`、`win_showcase_override`：
 *   [DebugPresentationCommand]
 * - `hovered_text`：[DebugTextCommand]
 * - `decision_hud`、`rule decision`：[DebugDecisionCommand]
 * - `match_progression`：[DebugProgressionCommand]
 * - `round`：[DebugRoundCommand]
 * - `room`：[DebugRoomCommand]
 * - `history`：[DebugHistoryCommand]
 * - `stress`：[DebugStressCommand]
 * - `seated_participant`：[DebugSeatedParticipantCommand]
 *
 * 本類別負責：
 *
 * - 只在開發環境註冊：整組指令樹只在 [MinecraftEnvironment.isDevelopment] 為 `true` 時註冊。正式打包發布的產物根本沒有這棵
 *   指令樹，不只是用權限藏起來。
 * - op 權限：額外要求 `hasPermission(2)` 當作雙重保險，避免不小心用非開發建置跑本地測試伺服器時被一般玩家誤用。
 * - 指令樹只持有存檔查找與凍結的登記；執行與依存檔狀態的補全在當下找出指令來源所屬存檔的 [DebugWorldServices]，
 *   指令分派器不會持有任何存檔的處理物件。
 *
 * @property minecraftEnvironment 查詢目前是否為開發環境，決定整組指令樹要不要註冊。
 * @property holder 保存目前執行環境的發布槽，用來建立存檔查找。
 * @property scenarioRegistry 情境列舉與補全使用的凍結登錄。
 * @property showcaseRegistry 展示理由補全使用的凍結登記。
 * @property exhaustiveDrawReasonDisplayNameRegistry 中止流局原因補全使用的凍結登記。
 * @property tilePreviewSupport 牌面補全使用的共用支援。
 */
class DebugCommand internal constructor(
    private val minecraftEnvironment: MinecraftEnvironment,
    private val holder: WorldRuntimeHolder,
    private val scenarioRegistry: DebugGameScenarioRegistry,
    private val showcaseRegistry: WinCelebrationShowcaseRegistry,
    private val exhaustiveDrawReasonDisplayNameRegistry: ExhaustiveDrawReasonDisplayNameRegistry,
    private val tilePreviewSupport: DebugTilePreviewSupport,
) {
    /**
     * 註冊整組 debug 指令樹。只有開發環境才真的呼叫 `dispatcher.register`，見類別 KDoc。
     *
     * @param events 提供指令登記時機的伺服器事件來源。
     */
    fun register(events: ServerEvents) {
        if (!minecraftEnvironment.isDevelopment) return
        events.onRegisterCommands { dispatcher ->
            dispatcher.register(build())
        }
    }

    /** 建立保留既有 literal、權限與子指令順序的完整 debug 指令樹。 */
    internal fun build(): LiteralArgumentBuilder<CommandSourceStack> {
        val commands = DebugWorldCommands(WorldCommandLookup(holder))
        val presentation = DebugPresentationCommand.Tree(
            commands = commands,
            showcaseRegistry = showcaseRegistry,
            exhaustiveDrawReasonDisplayNameRegistry = exhaustiveDrawReasonDisplayNameRegistry,
            tilePreviewSupport = tilePreviewSupport,
        )
        return literal(MinecraftModMetadata.MOD_ID).then(
            literal(DEBUG_SUBCOMMAND)
                .requires { it.hasPermission(OP_PERMISSION_LEVEL) }
                .then(DebugScenarioCommand.build(commands, scenarioRegistry))
                .then(presentation.buildWinCommand())
                .then(presentation.buildShowcaseCommand())
                .then(DebugAnimationCommand.buildDiceCommand(commands))
                .then(DebugAnimationCommand.buildDealCommand(commands, tilePreviewSupport))
                .then(DebugAnimationCommand.buildDrawCommand(commands, tilePreviewSupport))
                .then(DebugAnimationCommand.buildDiscardCommand(commands, tilePreviewSupport))
                .then(presentation.buildExhaustiveDrawSettlementCommand())
                .then(DebugTextCommand.buildHoveredTextCommand(commands))
                .then(presentation.buildWinSettlementCommand())
                .then(presentation.buildMatchSettlementCommand())
                .then(DebugProgressionCommand.buildMatchProgressionCommand(commands))
                .then(DebugDecisionCommand.buildDecisionHudCommand(commands))
                .then(DebugAnimationCommand.buildMeldCommand(commands, tilePreviewSupport))
                .then(presentation.buildContinuingWinCommand())
                .then(presentation.buildWinShowcaseOverrideCommand())
                .then(DebugDecisionCommand.buildRuleDecisionCommand(commands))
                .then(DebugRoundCommand.buildRoundCommand(commands))
                .then(DebugRoomCommand.build(commands))
                .then(DebugHistoryCommand.build(commands))
                .then(DebugStressCommand.build(commands))
                .then(DebugSeatedParticipantCommand.build(commands)),
        )
    }

    private companion object {
        /** debug 指令樹要求的最低權限等級。 */
        const val OP_PERMISSION_LEVEL: Int = 2

        /** debug 指令樹的根 literal。 */
        const val DEBUG_SUBCOMMAND: String = "debug"
    }
}
