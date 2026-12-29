# 2. Add a Rule

This page adds a complete rule to the project from [page 1](1-project.md). It is called Twins:

- The wall has Characters 1 to 7 and a star tile that only this rule has, four copies of each. The star counts as 10.
- Each player holds one tile and draws one per turn. Drawing the same tile as the one in hand wins.
- Each other player pays the number on the winning tile times a base payment, which the room can change.
- When the wall is empty, the round ends without payments.

A rule consists of settings, a wall, a discard pile, judgments and a module that connects them. MahjongCraft does the
rest: turns, timers, AI players, saving, and sending each client only what its player may see.

## Settings

The settings describe one match and never change while it runs. `MahjongRuleConfig` asks for the values that every
rule has; `paymentPerPlayer` and `roundCount` belong to this rule.

File: `src/main/kotlin/com/example/mymahjong/TwinsRuleConfig.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.config.GameLength
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.config.MultiRonPolicy
import com.doublemoon1119.mahjongcraft.logic.config.RonResolution
import com.doublemoon1119.mahjongcraft.logic.config.ScoreConfig
import com.doublemoon1119.mahjongcraft.logic.config.validate

object TwinsIds {
    const val RULE_MODULE: String = "my_mahjong:twins"
    const val RULE_CONFIG: String = "my_mahjong:twins/rule_config"
    const val SCORE_CONFIG: String = "my_mahjong:twins/score_config"
    const val GAME_LENGTH: String = "my_mahjong:twins/game_length"
    const val DISCARD_PILE: String = "my_mahjong:twins/discard_pile"
    const val WALL_EMPTY: String = "my_mahjong:twins/wall_empty"
}

data class TwinsRuleConfig(
    val paymentPerPlayer: Int = 5,
    val roundCount: Int = 4,
) : MahjongRuleConfig {
    override val scoreConfig: ScoreConfig = TwinsScoreConfig(initialScore = 100)
    override val gameLength: GameLength = TwinsGameLength(roundCount)
    override val initialHandSize: Int = 1
    override val reservedTileCount: Int = 0
    override val minimumWinConstraint: Int = 0
    override val minPlayers: Int = 2
    override val maxPlayers: Int = 4
    override val revealsClosedKanTiles: Boolean = false

    // Nobody can win on a discard in this rule, so this is never used.
    override val multiRonPolicy: MultiRonPolicy = MultiRonPolicy(
        doubleRonResolution = RonResolution.NEAREST_WINNER,
        tripleRonResolution = RonResolution.NEAREST_WINNER,
    )

    init {
        require(paymentPerPlayer in 1..100) { "paymentPerPlayer must be between 1 and 100" }
        require(roundCount in 1..16) { "roundCount must be between 1 and 16" }
        validate()
    }
}

data class TwinsScoreConfig(override val initialScore: Int) : ScoreConfig {
    // The match does not end early when a player runs out of points.
    override val bustThreshold: Int? = null
}

data class TwinsGameLength(override val totalRounds: Int) : GameLength

data object TwinsWallEmpty : ExhaustiveDrawReason {
    override val id: String = TwinsIds.WALL_EMPTY
}
```

## Tiles

The wall factory lists which tiles are in the wall and how many. MahjongCraft shuffles and deals them. The tile order
is used to sort hands. A tile that MahjongCraft does not have is a `Tile.Extension` with an ID of your own.

File: `src/main/kotlin/com/example/mymahjong/TwinsTiles.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.base.TileTypeId
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.table.TileComposition
import com.doublemoon1119.mahjongcraft.logic.table.TileCompositionEntry
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory

val STAR_TYPE: TileTypeId = TileTypeId("my_mahjong", "star")
val STAR: Tile = Tile.Extension(STAR_TYPE)

/** The number a tile counts as in this rule. null for tiles that are not in its wall. */
fun Tile.number(): Int? = when (this) {
    STAR -> 10
    is Tile.Numeric -> value
    else -> null
}

internal object TwinsWallFactory : TileWallFactory {
    override fun composition(): TileComposition = TileComposition(
        entries = ((1..7).map { Tile.Numeric(Tile.Suit.Character, it) } + STAR).map { TileCompositionEntry(TileValue(it), 4) },
    )
}

internal object TwinsTileOrder : TileOrder {
    override fun compare(a: Tile, b: Tile): Int = weight(a).compareTo(weight(b))

    // Other tiles are not in the wall, but every order must accept every tile.
    private fun weight(tile: Tile): Int = tile.number() ?: Int.MAX_VALUE
}
```

The rule also decides how the wall stands on the table and where the players start to draw. A platform with a visible
table needs both; a rule without them can only be played without one. The 32 tiles of Twins make four sides of four
stacks with two tiles each. Before a round one player rolls two dice. In the first round the total chooses the dealer,
and in every round it chooses where the wall opens.

File: `src/main/kotlin/com/example/mymahjong/TwinsWall.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayoutResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPosition
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideArrangement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideReference
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.opening.OpeningDiceRollRequest
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningCompletion
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningContext
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningProcedure
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningStep

private const val SIDES = 4
private const val STACKS_PER_SIDE = 4

internal object TwinsWallLayout : TileWallLayout {
    // The first side is in front of the dealer. The others follow clockwise, seen from above.
    override fun sideArrangement(dealerSeatIndex: Int) = TileWallSideArrangement(TileWallSideReference.DEALER, listOf(0, 3, 2, 1))

    override fun sideStackCounts(): List<Int> = List(SIDES) { STACKS_PER_SIDE }

    override fun resolve(shuffledTiles: List<IdentifiedTile>, opening: WallOpening): TileWallLayoutResult {
        require(shuffledTiles.size == SIDES * STACKS_PER_SIDE * 2) { "Twins needs a wall of ${SIDES * STACKS_PER_SIDE * 2} tiles" }
        val stacks = shuffledTiles.chunked(2)
        val first = opening.wallSideOffsetFromDealer * STACKS_PER_SIDE + opening.stacksFromRight
        return TileWallLayoutResult(
            // The upper tile of a stack is drawn first.
            drawOrder = stacks.indices.flatMap { stacks[(first + it) % stacks.size].asReversed() },
            reservedWallTiles = emptyList(),
            structure = shuffledTiles.withIndex().associate { (index, tile) ->
                val stack = index / 2
                tile.id to TileWallPosition(side = stack / STACKS_PER_SIDE, stack = stack % STACKS_PER_SIDE, layer = index % 2)
            },
        )
    }
}

internal object TwinsOpening : RoundOpeningProcedure {
    override val supportedDiceCounts: Set<Int> = setOf(2)

    override fun next(context: RoundOpeningContext): RoundOpeningStep {
        // Only the first round has no dealer yet.
        val roller = context.fixedDealerPlayerId ?: context.provisionalPlayerId
        val total = context.rolls.firstOrNull()?.dice?.total
            ?: return RoundOpeningStep.Roll(OpeningDiceRollRequest(playerId = roller, diceCount = 2))
        val players = context.playerIdsInTurnOrder
        return RoundOpeningStep.Complete(
            RoundOpeningCompletion(
                dealerPlayerId = context.fixedDealerPlayerId ?: players[(players.indexOf(roller) + total - 1) % players.size],
                wallOpening = WallOpening(
                    // The players are counted counter-clockwise from the dealer, but the sides are numbered clockwise.
                    wallSideOffsetFromDealer = (1 - total).mod(SIDES),
                    stacksFromRight = (total - 1) % STACKS_PER_SIDE + 1,
                ),
            ),
        )
    }
}
```

The discard pile is part of the rule because some rules remember more than the tiles, such as which discard declared
riichi. This one only keeps the tiles in order.

File: `src/main/kotlin/com/example/mymahjong/TwinsDiscardPile.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile

data class TwinsDiscardPile(
    override val entries: List<DiscardPile.DiscardEntry> = emptyList(),
) : DiscardPile<DiscardPile.DiscardEntry> {
    override fun discard(entry: DiscardPile.DiscardEntry): TwinsDiscardPile = copy(entries = entries + entry)

    override fun discardTile(tile: IdentifiedTile): TwinsDiscardPile = discard(DiscardPile.DiscardEntry(tile))

    // Called when another player takes the last discard. The entry stays and is marked as taken.
    override fun takeLast(): TwinsDiscardPile {
        val last = entries.lastOrNull() ?: return this
        return copy(entries = entries.dropLast(1) + last.withTaken())
    }

    override fun replaceTile(tile: IdentifiedTile): TwinsDiscardPile {
        require(entries.count { !it.isTaken && it.tile.id == tile.id } == 1) { "The tile is not in this discard pile" }
        return copy(entries = entries.map { if (!it.isTaken && it.tile.id == tile.id) it.withTile(tile) else it })
    }

    override fun replaceEntryComponents(index: Int, components: ComponentSet): TwinsDiscardPile {
        require(index in entries.indices) { "There is no entry $index" }
        return copy(entries = entries.mapIndexed { position, entry -> if (position == index) entry.withComponents(components) else entry })
    }
}
```

## Judgments

These answer questions about a hand:

- `ShantenCalculator`: is the hand complete, one tile away (tenpai), or further away?
- `LegalActionValidator`: which actions may a player take now, besides discarding?
- `HandValueCalculator` and `HandValueContextCalculator`: what is a complete hand worth? Riichi counts yaku here. In
  Twins every win is the same, so the result holds nothing.

File: `src/main/kotlin/com/example/mymahjong/TwinsJudgment.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.base.toValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContext
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContextCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState

internal object TwinsShantenCalculator : ShantenCalculator {
    override fun calculate(hand: Hand): ShantenResult {
        val tiles = hand.standingTiles.map { it.tile }
        return when {
            tiles.size == 2 && tiles[0] == tiles[1] -> ShantenResult.Complete
            tiles.size == 1 -> ShantenResult.Tenpai(tiles)
            else -> ShantenResult.NotTenpai(1)
        }
    }
}

internal object TwinsLegalActionValidator : LegalActionValidator {
    override fun getLegalActions(context: LegalActionContext): List<GameAction> = when {
        // Another player discarded: this rule has no calls.
        context.sourceDirection != RelativeDirection.Self -> listOf(GameAction.Pass)
        context.incomingTile == null -> emptyList()
        TwinsShantenCalculator.calculate(context.handWithIncoming) is ShantenResult.Complete -> listOf(GameAction.Tsumo)
        else -> emptyList()
    }
}

internal data object TwinsHandValueResult : HandValueResult

internal data class TwinsHandValueContext(
    override val hand: Hand,
    override val winningTileValue: TileValue,
    override val isTsumo: Boolean,
    override val isMenzen: Boolean,
    override val roundWind: Wind,
    override val seatWind: Wind,
) : HandValueContext

internal data class TwinsHandValueInput(
    val tableState: TableState,
    val player: MahjongPlayer,
    val incomingTile: IdentifiedTile,
    val isTsumo: Boolean,
)

internal object TwinsHandValueContextCalculator : HandValueContextCalculator<TwinsHandValueContext, TwinsHandValueInput> {
    override fun calculate(input: TwinsHandValueInput): TwinsHandValueContext = TwinsHandValueContext(
        hand = input.player.hand,
        winningTileValue = input.incomingTile.toValue(),
        isTsumo = input.isTsumo,
        isMenzen = input.player.hand.exposedMelds.isEmpty(),
        roundWind = input.tableState.prevalentWind,
        seatWind = input.player.seatWind,
    )
}

internal object TwinsHandValueCalculator : HandValueCalculator<TwinsHandValueContext, TwinsHandValueResult> {
    override fun calculate(context: TwinsHandValueContext): TwinsHandValueResult = TwinsHandValueResult
}
```

## The module

The module connects the parts and settles the round. `declareTsumo` decides whether the player really wins and who
pays how much. It is called on the server, so a client cannot win with a hand that is not complete.

File: `src/main/kotlin/com/example/mymahjong/TwinsRuleModule.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueContextCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionValidator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenCalculator
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.PointPotCollection
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.module.WinSettlementResult
import com.doublemoon1119.mahjongcraft.logic.table.DiscardPile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayout
import com.doublemoon1119.mahjongcraft.logic.table.opening.RoundOpeningProcedure
import kotlin.uuid.Uuid

internal class TwinsRuleModule(
    override val id: String,
    override val config: TwinsRuleConfig,
) : MahjongRuleModule<TwinsRuleConfig> {
    override val tileOrder: TileOrder = TwinsTileOrder

    override fun createWallFactory(playerCount: Int): TileWallFactory = TwinsWallFactory

    override fun createWallLayout(playerCount: Int): TileWallLayout = TwinsWallLayout

    override fun createRoundOpeningProcedure(playerCount: Int): RoundOpeningProcedure = TwinsOpening

    override fun createDiscardPile(): DiscardPile<*> = TwinsDiscardPile()

    override fun createShantenCalculator(): ShantenCalculator = TwinsShantenCalculator

    override fun createLegalActionValidator(): LegalActionValidator = TwinsLegalActionValidator

    override fun createHandValueCalculator(): HandValueCalculator<*, *> = TwinsHandValueCalculator

    override fun createHandValueContextCalculator(): HandValueContextCalculator<*, *> = TwinsHandValueContextCalculator

    override fun declareTsumo(tableState: TableState, player: MahjongPlayer): WinResolutionResult? {
        val drawn = player.hand.lastDrawn ?: return null
        if (TwinsShantenCalculator.calculate(player.hand) !is ShantenResult.Complete) return null
        val payment = config.paymentPerPlayer * checkNotNull(drawn.tile.number())
        val payments = tableState.players.filter { it.id != player.id }.associate { it.id to payment }
        return WinResolutionResult(
            settlement = WinSettlementResult(payments.values.sum(), payments),
            handValueResult = TwinsHandValueResult,
        )
    }

    // This rule has no win on a discard.
    override fun declareRon(
        tableState: TableState,
        player: MahjongPlayer,
        winningTile: IdentifiedTile,
        discarderId: Uuid,
        isRobbingKan: Boolean,
    ): WinResolutionResult? = null

    override fun declareExhaustiveDraw(tableState: TableState): ExhaustiveDrawSettlementResult? {
        if (tableState.tileWall.remainingCount > 0) return null
        return ExhaustiveDrawSettlementResult(
            reason = TwinsWallEmpty,
            tenpaiPlayerIds = tableState.players.filter { TwinsShantenCalculator.calculate(it.hand) is ShantenResult.Tenpai }.map { it.id }.toSet(),
            stickPotCollectorPlayerIds = emptySet(),
            scoreDeltas = emptyMap(),
        )
    }

    // Only for rules with riichi sticks or with draws after several players win on one discard.
    override fun collectStickPot(tableState: TableState): PointPotCollection? = null

    override fun resolveMultiRonAbortiveDraw(declaredPlayerCount: Int): ExhaustiveDrawReason? = null
}
```

`MahjongRuleModule` has more functions, all with defaults: turn order, dealer changes, robbing a kan and
others. Override the ones your rule needs.

## Network and save formats

The settings, the discard pile and the draw reason are your own classes, so MahjongCraft cannot send or save them by
itself. For each one, you register a serializable class and how to convert it. The two formats are separate: you can
change what is sent without breaking saved games.

File: `src/main/kotlin/com/example/mymahjong/TwinsFormats.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.PersistenceDtoDefinition
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.extension.v0.DtoDefinition
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ExhaustiveDrawReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.GameLengthDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.MahjongRuleConfigDto
import com.doublemoon1119.mahjongcraft.format.protocol.rule.ScoreConfigDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName(TwinsIds.RULE_CONFIG)
internal data class TwinsRuleConfigDto(val paymentPerPlayer: Int, val roundCount: Int) : MahjongRuleConfigDto

@Serializable
@SerialName(TwinsIds.SCORE_CONFIG)
internal data class TwinsScoreConfigDto(val initialScore: Int) : ScoreConfigDto

@Serializable
@SerialName(TwinsIds.GAME_LENGTH)
internal data class TwinsGameLengthDto(val totalRounds: Int) : GameLengthDto

@Serializable
@SerialName(TwinsIds.WALL_EMPTY)
internal data object TwinsWallEmptyDto : ExhaustiveDrawReasonDto

internal fun registerTwinsNetworkDtos(registries: NetworkDtoRegistrars) {
    registries.ruleConfig.register(
        DtoDefinition(
            domainClass = TwinsRuleConfig::class,
            dtoClass = TwinsRuleConfigDto::class,
            serializer = TwinsRuleConfigDto.serializer(),
            toDto = { TwinsRuleConfigDto(it.paymentPerPlayer, it.roundCount) },
            toDomain = { TwinsRuleConfig(it.paymentPerPlayer, it.roundCount) },
        ),
    )
    registries.scoreConfig.register(
        DtoDefinition(
            domainClass = TwinsScoreConfig::class,
            dtoClass = TwinsScoreConfigDto::class,
            serializer = TwinsScoreConfigDto.serializer(),
            toDto = { TwinsScoreConfigDto(it.initialScore) },
            toDomain = { TwinsScoreConfig(it.initialScore) },
        ),
    )
    registries.gameLength.register(
        DtoDefinition(
            domainClass = TwinsGameLength::class,
            dtoClass = TwinsGameLengthDto::class,
            serializer = TwinsGameLengthDto.serializer(),
            toDto = { TwinsGameLengthDto(it.totalRounds) },
            toDomain = { TwinsGameLength(it.totalRounds) },
        ),
    )
    registries.exhaustiveDrawReason.register(
        DtoDefinition(
            domainClass = TwinsWallEmpty::class,
            dtoClass = TwinsWallEmptyDto::class,
            serializer = TwinsWallEmptyDto.serializer(),
            toDto = { TwinsWallEmptyDto },
            toDomain = { TwinsWallEmpty },
        ),
    )
}

@Serializable
internal data class SavedTwinsRuleConfig(val paymentPerPlayer: Int, val roundCount: Int)

@Serializable
internal data class SavedTwinsDiscardPile(val entries: List<DiscardEntryPersistenceDto>)

@Serializable
internal data object SavedTwinsWallEmpty

internal fun registerTwinsPersistenceDtos(registries: PersistenceRegistrars) {
    registries.ruleConfigs.register(
        PersistenceDtoDefinition(
            typeKey = TwinsIds.RULE_CONFIG,
            domainClass = TwinsRuleConfig::class,
            serializer = SavedTwinsRuleConfig.serializer(),
            toDto = { SavedTwinsRuleConfig(it.paymentPerPlayer, it.roundCount) },
            toDomain = { TwinsRuleConfig(it.paymentPerPlayer, it.roundCount) },
        ),
    )
    registries.discardPiles.register(
        PersistenceDtoDefinition(
            typeKey = TwinsIds.DISCARD_PILE,
            domainClass = TwinsDiscardPile::class,
            serializer = SavedTwinsDiscardPile.serializer(),
            toDto = { pile, converter -> SavedTwinsDiscardPile(pile.entries.map { it.toPersistenceDto(converter.components) }) },
            toDomain = { saved, converter -> TwinsDiscardPile(saved.entries.map { it.toDomain(converter.components) }) },
        ),
    )
    registries.exhaustiveDrawReasons.register(
        PersistenceDtoDefinition(
            typeKey = TwinsIds.WALL_EMPTY,
            domainClass = TwinsWallEmpty::class,
            serializer = SavedTwinsWallEmpty.serializer(),
            toDto = { SavedTwinsWallEmpty },
            toDomain = { TwinsWallEmpty },
        ),
    )
}
```

## Register the rule

Replace the extension from page 1 with this version. It also makes the strategy from page 1 the default for Twins.

File: `src/main/kotlin/com/example/mymahjong/MyMahjongExtension.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.TileTypeRegistrar
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.tile.TileTypeDefinition

open class MyMahjongExtension : MahjongExtension {
    override val id: String = "my_mahjong:extension"

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(
            MahjongModuleDefinition(
                configClass = TwinsRuleConfig::class,
                id = TwinsIds.RULE_MODULE,
                factory = { config, id -> TwinsRuleModule(id, config) },
            ),
        )
    }

    override fun registerTileTypes(registry: TileTypeRegistrar) {
        registry.register(TileTypeDefinition(STAR_TYPE))
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = registerTwinsNetworkDtos(registries)

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) = registerTwinsPersistenceDtos(registries)

    override fun registerAiStrategies(registry: MahjongAiStrategyRegistrar) {
        registry.register(MahjongAiStrategyDefinition(key = DRAWN_TILE_STRATEGY) { DrawnTileStrategy() })
        registry.registerRuleDefault(ruleModuleId = TwinsIds.RULE_MODULE, strategyKey = DRAWN_TILE_STRATEGY)
    }

    companion object {
        const val DRAWN_TILE_STRATEGY: String = "my_mahjong:drawn_tile"
    }
}
```

## Test the rule

The first test plays a match against two AI players, then saves it and loads it again. On the way it sends the
settings and the host's view of the table through the network formats. The second test puts a winning hand on the table
and checks the payment.

File: `src/test/kotlin/com/example/mymahjong/TwinsRuleTest.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class TwinsRuleTest {
    @Test
    fun `a whole match can be played and saved`() = runTest {
        val table = ExtensionTestTable.create(
            extensions = listOf(MyMahjongExtension()),
            config = GameConfig(TwinsRuleConfig(roundCount = 2)),
            seats = listOf(ExtensionTestSeat.Human, ExtensionTestSeat.Ai(), ExtensionTestSeat.Ai()),
        )
        assertIs<Outcome.Success<Unit>>(table.start())
        // The settings can be sent to clients.
        assertEquals(TwinsRuleConfig(roundCount = 2), table.networkRoundTrip(TwinsRuleConfig(roundCount = 2)))

        table.runAutomatic()
        // So can what each player sees of the table.
        assertEquals(table.viewFor(table.hostId), table.networkViewFor(table.hostId))
        val before = table.tableState()
        table.saveAndReload()
        assertEquals(before, table.tableState())

        table.playToTheEnd()
        val actions = table.recordedActions()
        table.saveAndReload()
        assertEquals(actions, table.recordedActions())
    }

    @Test
    fun `each other player pays the number on the winning tile`() = runTest {
        val table = ExtensionTestTable.create(
            extensions = listOf(MyMahjongExtension()),
            config = GameConfig(TwinsRuleConfig(paymentPerPlayer = 5)),
            seats = listOf(ExtensionTestSeat.Human, ExtensionTestSeat.Human, ExtensionTestSeat.Human),
        )
        assertIs<Outcome.Success<Unit>>(table.start())
        table.runAutomatic()
        val winner = assertNotNull(table.tableState()).currentPlayer.id
        table.prepareTable { state ->
            state.copy(
                players = state.players.map { player ->
                    if (player.id != winner) return@map player
                    val hand = player.hand
                    player.copy(hand = hand.copy(tiles = hand.tiles.map { it.copy(tile = STAR) }, lastDrawn = hand.lastDrawn?.copy(tile = STAR)))
                },
            )
        }

        assertIs<Outcome.Success<Unit>>(table.perform(winner, GameAction.Tsumo))

        val scores = assertNotNull(table.tableState()).players.associate { it.id to it.score }
        assertEquals(200, scores[winner])
        assertEquals(listOf(50, 50), scores.filterKeys { it != winner }.values.toList())
    }
}
```

`ExtensionTestTable` can also show what one player sees (`viewFor`), let time pass to test timeouts (`advanceTime`),
and change the room's settings (`updateConfig`). The same `seed` always gives the same wall.

## Go further

- Next: show the rule on a platform, with the [chapter for that platform](README.md).
- An action of your own, such as a declaration that players can make once per round: the
  [action itself](../../example/rule/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/pairing/ExamplePairingRevealHandAction.kt),
  the [command and its handler](../../example/rule/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/action/ExamplePairingRevealHandRegistration.kt)
  and [when it is legal](../../example/rule/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/pairing/ExamplePairingLegalActionValidator.kt).
- State of your own on the table, on players or on tiles:
  [`ExamplePairingComponentRegistration`](../../example/rule/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/pairing/ExamplePairingComponentRegistration.kt).
- A choice that all players make before the round, such as exchanging tiles:
  [`ExamplePairingRuleDecisionResolver`](../../example/rule/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/decision/ExamplePairingRuleDecisionResolver.kt).
- [Extensions and Registries](../contributing/extensions-and-registries.md) describes how these parts behave.
- The [built-in rules](../../mahjong-rules/README.md) use only the public API, too. They show calls, ron, riichi and
  flowers.
