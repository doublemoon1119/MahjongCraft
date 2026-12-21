package com.doublemoon1119.mahjongcraft.example.action

import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingComponents
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRevealHandAction
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameActionCommandFactoryDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandler
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ExtensionGameCommandHandlerDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isOwnTurnWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameActionCommandFactoryRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameCommandExecutorRegistrar
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlin.uuid.Uuid

/**
 * 登記簡易配對麻將攤牌動作的命令工廠。
 *
 * @param registry 要接收攤牌動作工廠的 registry。
 */
fun registerExamplePairingRevealHandFactory(registry: ExtensionGameActionCommandFactoryRegistrar) {
    registry.register(
        definition = ExtensionGameActionCommandFactoryDefinition(ExamplePairingRevealHandAction::class) { _, selectedTileIds ->
            ExamplePairingRevealHandCommand.takeIf { selectedTileIds.isEmpty() }
        },
    )
}

/**
 * 登記簡易配對麻將攤牌命令的權威 handler。
 *
 * @param registry 要接收攤牌命令 handler 的 registry。
 */
fun registerExamplePairingRevealHandHandler(registry: ExtensionGameCommandExecutorRegistrar) {
    registry.register(
        definition = ExtensionGameCommandHandlerDefinition(ExamplePairingRevealHandCommand::class) { context ->
            ExamplePairingRevealHandHandler(context)
        },
    )
}

/**
 * 驗證並套用簡易配對麻將的攤牌命令。
 *
 * 牌譜與呈現由 [ExtensionGameCommandContext.applyAction] 處理，這裡只決定能否攤牌與攤牌後的牌桌狀態。
 *
 * @property context 執行環境提供的對局操作。
 */
private class ExamplePairingRevealHandHandler(
    private val context: ExtensionGameCommandContext,
) : ExtensionGameCommandHandler<ExamplePairingRevealHandCommand> {
    override suspend fun execute(
        gameId: Uuid,
        playerId: Uuid,
        command: ExamplePairingRevealHandCommand,
    ): Outcome<Unit, GameError> {
        val action = GameAction.Extension(ExamplePairingRevealHandAction)
        return context.applyAction(gameId = gameId, playerId = playerId, action = action) { current ->
            val state = current.tableState
            val player = state.players.first { it.id == playerId }
            val allowed = state.config is ExamplePairingRuleConfig &&
                state.isOwnTurnWindowOpenFor(playerId) &&
                state.currentPlayer.hand.lastDrawn != null &&
                player.components[ExamplePairingComponents.HAND_REVEALED] == null
            if (!allowed) return@applyAction Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
            val revealed = player.copy(
                actionHistory = player.actionHistory + action,
                components = player.components.with(ExamplePairingComponents.HAND_REVEALED, Unit),
            )
            Outcome.Success(state.copy(players = state.players.map { if (it.id == playerId) revealed else it }))
        }
    }
}
