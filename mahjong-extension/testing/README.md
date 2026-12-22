# Mahjong Extension Testing

[![Maven Central](https://img.shields.io/maven-central/v/com.doublemoon1119.mahjongcraft/mahjong-extension-testing)](https://central.sonatype.com/artifact/com.doublemoon1119.mahjongcraft/mahjong-extension-testing)

Add it as `com.doublemoon1119.mahjongcraft:mahjong-extension-testing:<version>`; see
[Depending on MahjongCraft](../../docs/contributing/versioning.md#depending-on-mahjongcraft).

## Purpose

`mahjong-extension-testing` lets an extension's own tests play its rule through MahjongCraft's real
server flow without starting the game.

## Responsibilities

- `ExtensionTestTable` registers only the extensions under test and seats human and AI players in a room.
  It can update the room settings, start a match, read the table state and the legal actions, act for a human
  player and run the AI and automatic steps until a human has to decide. It shows what each observer sees
  of the table and of an open rule decision, and the default rule decision time a rule asks for. It can
  also return to the room, abort the match, read the recorded actions, save and reload in the real save
  format and send rule settings through the real network format.
- Time is virtual and moves only when a test advances it, so decision timeouts are tested without waiting.
  The match seed and the IDs of the room, human players and matches are fixed by a seed.
- `MinimalTestRuleExtension` registers a small rule with no calls or ron: a wall of one to six of
  characters, one tile in hand, and a win on drawing the same tile. Core flow tests use it so that they do
  not depend on a shipped rule.

## Boundaries

Only test source sets may depend on this module. Its public API is the `extension.testing.v0` package and
uses only types that extensions already see through
[mahjong-extension-api](../api/README.md). `ExtensionTestTable.game()`, `historyFacts()` and the registry helpers
outside that package are MahjongCraft's own test support and need its platform opt-in. A project that uses the
registry helpers also declares the libraries whose types they expose, such as `mahjong-flow-server`.

## Compatibility

The public declarations in [`api/mahjong-extension-testing.api`](api/mahjong-extension-testing.api) (JVM) and
[`api/mahjong-extension-testing.klib.api`](api/mahjong-extension-testing.klib.api) (Kotlin/Wasm) are kept
compatible as described in [Versions and Compatibility](../../docs/contributing/versioning.md). Every other
public declaration may change in any release without notice.

## Testing

From the repository root, run
`./gradlew :mahjong-extension:mahjong-extension-testing:check "-PmahjongcraftTarget=core"`. The tests
play the minimal rule through start, turn order, settlement, save and load, timeouts and abort. See
[CONTRIBUTING.md](../../CONTRIBUTING.md) for the full verification workflow.
