# 1. Create a Project

This page creates a Kotlin project with one extension. The extension adds an AI strategy, and a test plays a whole
match with it.

## Gradle settings

File: `settings.gradle.kts`

```kotlin
rootProject.name = "my-mahjong"
```

File: `build.gradle.kts`

```kotlin
plugins {
    kotlin("jvm") version "2.4.20"
    kotlin("plugin.serialization") version "2.4.20"
}

repositories {
    mavenCentral()
}

dependencies {
    compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:0.4.0")
    compileOnly("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    testImplementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing:0.4.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(17)
}

tasks.test {
    useJUnitPlatform()
}
```

- Players install the extension next to a program that already contains MahjongCraft. That is why the libraries are
  `compileOnly`: an extension never brings its own copy. The tests run without that program, so they get the libraries
  from `mahjong-extension-testing`.
- The serialization plugin and library are used from the second page on.
- [Depending on MahjongCraft](../contributing/versioning.md#depending-on-mahjongcraft) explains the supported versions
  of Java and Kotlin, and which MahjongCraft versions an extension works with.

If Maven Central is slow where you are, for example in mainland China, put a mirror before it:

```kotlin
repositories {
    maven("https://maven.aliyun.com/repository/central")
    mavenCentral()
}
```

## An AI strategy

A strategy receives what its player can see and returns the command to carry out. This one wins when it can and
otherwise discards the tile it just drew.

File: `src/main/kotlin/com/example/mymahjong/DrawnTileStrategy.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.logic.base.GameAction

class DrawnTileStrategy : MahjongAiStrategy {
    override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand = when (context.phase) {
        AiDecisionPhase.OwnTurn -> ownTurn(context)
        AiDecisionPhase.RespondingToDiscard -> GameCommand.RespondToDiscard(reaction(context), checkNotNull(context.reactionId))
        AiDecisionPhase.RespondingToRobbing -> GameCommand.RespondToRobbing(reaction(context), checkNotNull(context.reactionId))
    }

    private fun ownTurn(context: AiDecisionContext): GameCommand {
        if (GameAction.Tsumo in context.legalActions) return GameCommand.Tsumo
        val hand = context.snapshot.players.first { it.id == context.selfId }.hand
        // null means that the rule allows every tile.
        val allowed = context.discardableTileIds
        val tile = (listOfNotNull(hand.lastDrawn) + hand.standingTiles).first { allowed == null || it.id in allowed }
        return GameCommand.Discard(tile.id)
    }

    private fun reaction(context: AiDecisionContext): GameAction =
        context.legalActions.firstOrNull { it is GameAction.Ron } ?: GameAction.Pass
}
```

`GameAction.Tsumo` is a win on a tile you drew, and `GameAction.Ron` a win on another player's tile. A strategy may be
called from a background thread and by several matches at once, so it keeps no state between calls.

## The extension

An extension is a class that implements `MahjongExtension`. MahjongCraft calls its functions at startup, and each one
registers one kind of thing. Three of them have no default; they stay empty until the next page.

File: `src/main/kotlin/com/example/mymahjong/MyMahjongExtension.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar

open class MyMahjongExtension : MahjongExtension {
    override val id: String = "my_mahjong:extension"

    override fun registerAiStrategies(registry: MahjongAiStrategyRegistrar) {
        registry.register(MahjongAiStrategyDefinition(key = DRAWN_TILE_STRATEGY) { DrawnTileStrategy() })
    }

    override fun registerRuleModules(registry: MahjongModuleRegistrar) = Unit

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = Unit

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) = Unit

    companion object {
        const val DRAWN_TILE_STRATEGY: String = "my_mahjong:drawn_tile"
    }
}
```

IDs have the form `namespace:path`. Saved games store them, so do not change an ID after players have used it.

## Play a match in a test

`ExtensionTestTable` runs MahjongCraft's real server flow with only the extensions you give it. The strategy needs a
rule to play. `MinimalTestRuleExtension` comes with the test library and registers a very small one: each player holds
one tile and wins by drawing the same tile.

When a strategy fails, the match goes on with a simple move. The test therefore records what the strategy decides,
instead of only checking that the match ends.

File: `src/test/kotlin/com/example/mymahjong/DrawnTileStrategyTest.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestSeat
import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleConfig
import com.doublemoon1119.mahjongcraft.extension.testing.v0.rule.MinimalTestRuleExtension
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DrawnTileStrategyTest {
    @Test
    fun `the strategy plays a whole match`() = runTest {
        val decisions = mutableListOf<GameCommand>()
        val table = ExtensionTestTable.create(
            extensions = listOf(RecordingExtension(decisions), MinimalTestRuleExtension),
            config = GameConfig(MinimalTestRuleConfig()),
            seats = listOf(ExtensionTestSeat.Human, ExtensionTestSeat.Ai(MyMahjongExtension.DRAWN_TILE_STRATEGY)),
        )
        assertIs<Outcome.Success<Unit>>(table.start())

        table.playToTheEnd()

        assertTrue(decisions.any { it is GameCommand.Discard })
    }
}

/** The extension with a strategy that also writes down what it decides. */
private class RecordingExtension(private val decisions: MutableList<GameCommand>) : MyMahjongExtension() {
    override fun registerAiStrategies(registry: MahjongAiStrategyRegistrar) {
        registry.register(MahjongAiStrategyDefinition(key = DRAWN_TILE_STRATEGY) { RecordingStrategy() })
    }

    private inner class RecordingStrategy : MahjongAiStrategy {
        private val strategy = DrawnTileStrategy()

        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand =
            strategy.decideGameCommand(context).also { decisions += it }
    }
}
```

The first seat is the host and always human. A small helper plays that seat; the next page uses it too.

File: `src/test/kotlin/com/example/mymahjong/PlayToTheEnd.kt`

```kotlin
package com.example.mymahjong

import com.doublemoon1119.mahjongcraft.extension.testing.v0.ExtensionTestTable
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlin.test.assertIs

/** Plays the host's seat until the match is over: wins when possible and otherwise discards the drawn tile. */
suspend fun ExtensionTestTable.playToTheEnd() {
    while (true) {
        // Draws tiles and lets the AI players act, until the host has to decide.
        runAutomatic()
        // Without a table state, the match is over and the players are back in the room.
        val state = tableState() ?: return
        val legal = assertIs<Outcome.Success<List<GameAction>>>(legalActions(hostId)).value
        val action = when {
            GameAction.Tsumo in legal -> GameAction.Tsumo
            GameAction.Pass in legal -> GameAction.Pass
            else -> GameAction.Discard(checkNotNull(state.players.single { it.id == hostId }.hand.lastDrawn).id)
        }
        assertIs<Outcome.Success<Unit>>(perform(hostId, action))
    }
}
```

Run the tests with your IDE or with `gradle test`. `gradle wrapper` adds the script `gradlew` to the project, which the
other pages use, so that everyone builds it with the same Gradle version. The tests need no platform and start no game.

## Go further

- Next: [Add a rule](2-rule.md). An extension without a rule of its own can go on to the
  [chapter for its platform](README.md).
- [`ExampleCautiousAiStrategy`](../../example/rule/src/commonMain/kotlin/com/doublemoon1119/mahjongcraft/example/ai/ExampleCautiousAiStrategy.kt)
  adjusts the built-in strategy instead of starting from nothing.
