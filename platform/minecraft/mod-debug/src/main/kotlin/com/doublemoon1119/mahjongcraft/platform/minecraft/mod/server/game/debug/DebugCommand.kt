package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug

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
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario.DebugScenarioCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.DebugStressCommand
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress.StressTestController
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.support.DebugPreviewEntityLifecycle
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.text.DebugTextCommand
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands.literal

/**
 * 註冊 development-only、op 限定的 `/mahjongcraft debug ...` 指令根節點與各功能測試子指令。
 *
 * 各子指令樹由專責的 family command 建立，本類別只把它們回傳的節點掛在既有位置，不認識那些 handler：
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
 *
 * 本類別只負責三件事：
 *
 * - 只在開發環境註冊：整組指令樹只在 [MinecraftEnvironment.isDevelopment] 為 `true` 時註冊。正式打包發布的產物根本沒有這棵
 *   指令樹，不只是用權限藏起來。
 * - op 權限：額外要求 `hasPermission(2)` 當作雙重保險，避免不小心用非開發建置跑本地測試伺服器時被一般玩家誤用。
 * - 臨時 entity 的到期清除：各 family 共用，[DebugPreviewEntityLifecycle] 的 tick 登記只在這裡做一次。
 *
 * @property minecraftEnvironment 查詢目前是否為開發環境，決定整組指令樹要不要註冊。
 * @property scenarioCommand 建立權威對局情境子指令樹。
 * @property animationCommand 建立自由 entity 動畫子指令樹。
 * @property presentationCommand 建立對局演出預覽子指令樹。
 * @property textCommand 建立訊息排版預覽子指令樹。
 * @property decisionCommand 建立玩家決策互動預覽子指令樹。
 * @property progressionCommand 建立終局推進預覽子指令樹。
 * @property roundCommand 建立換局推進子指令樹。
 * @property roomCommand 建立指定座位開局子指令樹。
 * @property historyCommand 建立隔離歷史生成子指令樹。
 * @property stressCommand 建立壓力測試子指令樹。
 * @property stressController 壓力測試的 tick 推進與伺服器關閉時的清理。
 * @property entityLifecycle 保管並驅動臨時 entity 的到期清除。
 * @property seatedParticipantCommand 建立已入座外部角色的驗證情境。
 */
class DebugCommand internal constructor(
    private val minecraftEnvironment: MinecraftEnvironment,
    private val scenarioCommand: DebugScenarioCommand,
    private val animationCommand: DebugAnimationCommand,
    private val presentationCommand: DebugPresentationCommand,
    private val textCommand: DebugTextCommand,
    private val decisionCommand: DebugDecisionCommand,
    private val progressionCommand: DebugProgressionCommand,
    private val roundCommand: DebugRoundCommand,
    private val roomCommand: DebugRoomCommand,
    private val historyCommand: DebugHistoryCommand,
    private val stressCommand: DebugStressCommand,
    private val stressController: StressTestController,
    private val entityLifecycle: DebugPreviewEntityLifecycle,
    private val seatedParticipantCommand: DebugSeatedParticipantCommand,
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

    /**
     * 在存檔登記臨時 entity 的到期清除與壓力測試的 tick 工作，只在開發環境登記。tick 結束時先清除到期的 entity，再推進壓力測試。
     *
     * @param events 這個存檔的伺服器事件登記。
     */
    fun registerTicking(events: ServerEvents) {
        if (!minecraftEnvironment.isDevelopment) return
        entityLifecycle.registerTicking(events)
        stressController.registerTicking(events)
    }

    /** 建立保留既有 literal、權限與子指令順序的完整 debug 指令樹。 */
    internal fun build(): LiteralArgumentBuilder<CommandSourceStack> = literal(MinecraftModMetadata.MOD_ID).then(
        literal(DEBUG_SUBCOMMAND)
            .requires { it.hasPermission(OP_PERMISSION_LEVEL) }
            .then(scenarioCommand.build())
            .then(presentationCommand.buildWinCommand())
            .then(presentationCommand.buildShowcaseCommand())
            .then(animationCommand.buildDiceCommand())
            .then(animationCommand.buildDealCommand())
            .then(animationCommand.buildDrawCommand())
            .then(animationCommand.buildDiscardCommand())
            .then(presentationCommand.buildExhaustiveDrawSettlementCommand())
            .then(textCommand.buildHoveredTextCommand())
            .then(presentationCommand.buildWinSettlementCommand())
            .then(presentationCommand.buildMatchSettlementCommand())
            .then(progressionCommand.buildMatchProgressionCommand())
            .then(decisionCommand.buildDecisionHudCommand())
            .then(animationCommand.buildMeldCommand())
            .then(presentationCommand.buildContinuingWinCommand())
            .then(presentationCommand.buildWinShowcaseOverrideCommand())
            .then(decisionCommand.buildRuleDecisionCommand())
            .then(roundCommand.buildRoundCommand())
            .then(roomCommand.build())
            .then(historyCommand.build())
            .then(stressCommand.build())
            .then(seatedParticipantCommand.build()),
    )

    private companion object {
        /** debug 指令樹要求的最低權限等級。 */
        const val OP_PERMISSION_LEVEL: Int = 2

        /** debug 指令樹的根 literal。 */
        const val DEBUG_SUBCOMMAND: String = "debug"
    }
}
