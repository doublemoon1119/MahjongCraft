package com.doublemoon1119.mahjongcraft.example.minecraft.presentation

import com.doublemoon1119.mahjongcraft.example.minecraft.text.ExampleMinecraftMessageKeys
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingIds
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.registration.v0.RoundInfoLineDisplayRegistrar
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.BuiltInRoundInfoLineKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoArgument
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLine
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplay
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineDisplayDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProvider
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoLineProviderDefinition
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.RoundInfoMessageDefinition

/**
 * 登記簡易配對麻將的局況文字與資料 provider。
 *
 * @param registry 要寫入局況顯示定義的 registry。
 */
fun registerExamplePairingRoundInfo(registry: RoundInfoLineDisplayRegistrar) {
    registry.register(
        definition = RoundInfoLineDisplayDefinition(
            key = ExampleMinecraftPresentationIds.WALL_REMAINING_INFO,
            display = RoundInfoLineDisplay(ExampleMinecraftMessageKeys.ROUND_INFO_WALL_REMAINING),
        ),
    )
    registry.register(
        definition = RoundInfoLineDisplayDefinition(
            key = ExampleMinecraftPresentationIds.ROUND_COUNT_INFO,
            display = RoundInfoLineDisplay(ExampleMinecraftMessageKeys.ROUND_INFO_ROUND_COUNT),
        ),
    )
    registry.register(
        definition = RoundInfoLineDisplayDefinition(
            key = ExampleMinecraftPresentationIds.LATEST_DISCARD_INFO,
            display = RoundInfoLineDisplay(ExampleMinecraftMessageKeys.ROUND_INFO_LATEST_DISCARD),
        ),
    )
    registry.register(
        definition = RoundInfoLineDisplayDefinition(
            key = ExampleMinecraftPresentationIds.EXCHANGE_STATUS_INFO,
            display = RoundInfoLineDisplay(ExampleMinecraftMessageKeys.ROUND_INFO_EXCHANGE),
        ),
    )
    registry.register(
        definition = RoundInfoMessageDefinition(
            id = ExampleMinecraftPresentationIds.EXCHANGE_ENABLED_MESSAGE,
            translationKey = ExampleMinecraftMessageKeys.ROUND_INFO_EXCHANGE_ENABLED,
        ),
    )
    registry.register(
        definition = RoundInfoMessageDefinition(
            id = ExampleMinecraftPresentationIds.EXCHANGE_DISABLED_MESSAGE,
            translationKey = ExampleMinecraftMessageKeys.ROUND_INFO_EXCHANGE_DISABLED,
        ),
    )
    registry.register(
        definition = RoundInfoLineProviderDefinition(
            ruleModuleId = ExamplePairingIds.RULE_MODULE,
            provider = ExamplePairingRoundInfoLines,
        ),
    )
}

/** 簡易配對麻將的局況文字行。桌子上方與桌面中央的面板顯示不同的內容。 */
private object ExamplePairingRoundInfoLines : RoundInfoLineProvider {
    /** 桌子上方的完整局況。 */
    override fun buildLines(tableState: TableState): List<RoundInfoLine> {
        val ruleConfig = tableState.config as ExamplePairingRuleConfig
        val latestDiscard = tableState.players.takeIf { it.isNotEmpty() }?.let { players ->
            players[(tableState.currentPlayerIndex - 1).mod(players.size)]
        }?.discardPile?.entries?.lastOrNull()?.tile?.tile
        return buildList {
            add(
                element = RoundInfoLine(
                    key = ExampleMinecraftPresentationIds.WALL_REMAINING_INFO,
                    args = listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount)),
                ),
            )
            add(
                element = RoundInfoLine(
                    key = ExampleMinecraftPresentationIds.ROUND_COUNT_INFO,
                    args = listOf(
                        RoundInfoArgument.Number(tableState.roundNumber),
                        RoundInfoArgument.Number(ruleConfig.roundCount),
                    ),
                ),
            )
            latestDiscard?.let { tile ->
                add(
                    element = RoundInfoLine(
                        key = ExampleMinecraftPresentationIds.LATEST_DISCARD_INFO,
                        args = listOf(RoundInfoArgument.TileValue(tile)),
                    ),
                )
            }
            add(
                element = RoundInfoLine(
                    key = ExampleMinecraftPresentationIds.EXCHANGE_STATUS_INFO,
                    args = listOf(
                        element = RoundInfoArgument.Message(
                            id = if (ruleConfig.exchangeEnabled) {
                                ExampleMinecraftPresentationIds.EXCHANGE_ENABLED_MESSAGE
                            } else {
                                ExampleMinecraftPresentationIds.EXCHANGE_DISABLED_MESSAGE
                            },
                        ),
                    ),
                ),
            )
        }
    }

    /** 桌面中央空間小，只顯示局數與剩餘張數。剩餘張數使用共用的 key，固定顯示在下方。 */
    override fun buildTableLines(tableState: TableState): List<RoundInfoLine> = listOf(
        RoundInfoLine(
            key = ExampleMinecraftPresentationIds.ROUND_COUNT_INFO,
            args = listOf(
                RoundInfoArgument.Number(tableState.roundNumber),
                RoundInfoArgument.Number((tableState.config as ExamplePairingRuleConfig).roundCount),
            ),
        ),
        RoundInfoLine(
            key = BuiltInRoundInfoLineKeys.WALL_REMAINING,
            args = listOf(RoundInfoArgument.Number(tableState.tileWall.remainingCount)),
        ),
    )
}
