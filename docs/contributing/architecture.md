# Architecture

## Project Architecture

This project follows Clean Architecture, organizing code into separate modules with **Package by Feature
(PBF)** inside each module.

### `:mahjong-logic`

Core business logic layer.

- **Purpose**: Pure Mahjong business rules, entities, and value objects (e.g., hand logic, rule config
  data classes).
- **Package**: `com.doublemoon1119.mahjongcraft.logic.*`
- **Characteristics**: A pure Kotlin module with no external framework or platform dependencies (no Minecraft,
  Koin, Coroutines, Serialization).

### `:mahjong-ai`

Reusable computer-player strategy layer.

- **Purpose**: Defines pluggable AI strategies that choose commands and rule decision submissions from
  controlled decision contexts.
- **Package**: `com.doublemoon1119.mahjongcraft.ai.*`
- **Dependencies**: Depends on `:mahjong-logic` and `:mahjong-flow:mahjong-flow-common` for domain data and
  application contracts.
- **Boundary**: Strategies return decisions; they must not mutate games directly or bypass
  server-side validation.

### `:mahjong-flow`

Application service layer.

- **Purpose**: Orchestrates business workflows (Use Cases) and defines data access contracts (Repositories).
- **Package**: `com.doublemoon1119.mahjongcraft.flow.*`
- **Sub-modules**:
  - `:mahjong-flow:mahjong-flow-common`: Shared contracts, models, events, snapshots, timing, presentation
    requests, and repository interfaces.
  - `:mahjong-flow:mahjong-flow-client`: Client-side state and Use Case implementations derived from
    authoritative updates.
  - `:mahjong-flow:mahjong-flow-server-api`: Extension points and registrars of the authoritative server.
    Extensions see the server through this module only.
  - `:mahjong-flow:mahjong-flow-server`: Authoritative Use Cases, orchestration, visibility, AI driving,
    and lifecycle.
- **Characteristics**:
  - Depends on `:mahjong-logic`.
  - Core of asynchronous operations — introduces Coroutines for non-blocking workflows.
  - Repository contracts live in Flow; platform adapters provide their runtime implementations.

The source directories remain `mahjong-flow/common`, `client`, `server-api` and `server`. Their Gradle project names are
deliberately prefixed to avoid duplicate artifact names such as `common`.

### `:mahjong-format`

Format layer: the compatibility contracts for data that leaves the running game.

- **Purpose**: Defines what is exchanged between client and server and what is saved, independent of how it is
  transported or stored.
- **Package**: `com.doublemoon1119.mahjongcraft.format.*`
- **Sub-modules**:
  - `:mahjong-format:mahjong-format-protocol` (`mahjong-format/protocol`): Serializable messages exchanged
    between client and server, registries, and domain mappings. It does not depend on a transport such as
    Minecraft packets.
  - `:mahjong-format:mahjong-format-persistence` (`mahjong-format/persistence`): Serializable persisted state,
    codecs, migrations, and domain mappings.
- **Dependencies**: Depends on `:mahjong-logic` and `:mahjong-flow:mahjong-flow-common`.

### `:mahjong-storage`

Storage backend layer.

- **Purpose**: Stores data that MahjongCraft keeps outside the running game, such as game records.
- **Package**: `com.doublemoon1119.mahjongcraft.storage.*`
- **Sub-modules**:
  - `:mahjong-storage:common:mahjong-storage-common-sqlite` (`mahjong-storage/common/sqlite`): What the
    SQLite storage modules share: connections, transactions, and opening and upgrading a file. It contains
    nothing about a particular kind of data.
  - `:mahjong-storage:history:mahjong-storage-history-sqlite` (`mahjong-storage/history/sqlite`): Game
    record storage in one SQLite database file, and the history writer that fills it.
  - `:mahjong-storage:statistics:mahjong-storage-statistics-sqlite` (`mahjong-storage/statistics/sqlite`):
    Player statistics in a SQLite database file of their own, so that removing game records does not change
    them.
- **Dependencies**: Implements storage contracts defined in `:mahjong-flow:mahjong-flow-server` and stores the
  formats of `:mahjong-format:mahjong-format-persistence`.
- **Boundary**: Storage modules for different data share code only through `common` and do not depend on each
  other. Does not depend on a platform. The platform gives it file locations, settings and other
  platform details.

### `:mahjong-extension:mahjong-extension-api`

Public extension registration layer.

- **Purpose**: Exposes the extension entrypoint and bootstrap for rule modules, commands, DTO codecs, AI
  strategies, and server handlers. Callbacks receive register-only registrars that each feature module
  provides.
- **Package**: `com.doublemoon1119.mahjongcraft.extension.*`
- **Dependencies**: Provides a facade over selected APIs from `:mahjong-logic`, `:mahjong-ai`, and the Flow
  common and server modules, and the format modules.
- **Boundary**: Registration does not grant direct access to authoritative mutation or platform render
  callbacks. Platform-specific extension surfaces belong to their platform module.

### `:mahjong-extension:mahjong-extension-testing`

Test support for extensions.

- **Purpose**: Lets an extension's tests play its rule through the real server flow with virtual time and
  fixed seeds, and provides a minimal rule for core flow tests.
- **Package**: `com.doublemoon1119.mahjongcraft.extension.testing.*`
- **Dependencies**: Builds on `:mahjong-extension:mahjong-extension-api` and uses
  `:mahjong-flow:mahjong-flow-server` as an implementation dependency.
- **Boundary**: Only test source sets may depend on it. Its public API uses only types that the extension
  API already exposes.

### `:mahjong-rules`

The rules that ship with MahjongCraft.

- **Purpose**: Each rule, for example Riichi, has a `rule` module with its logic, Flow additions, network
  and save formats, AI handlers, and the `MahjongExtension` that registers them. Its presentation on a
  platform lives under `platform/{platform}` in the same rule folder: a `common` module, for example
  `mahjong-rules/riichi/platform/minecraft/common`, plus one module per platform version for resources in
  that version's format.
- **Package**: `com.doublemoon1119.mahjongcraft.rules.<rule>.*`
- **Dependencies**: The `rule` module depends only on `:mahjong-extension:mahjong-extension-api`. A presentation module depends
  only on its rule and the platform's public API. A built-in rule uses the same public API as a third-party
  extension; platform API and core internals are not available to it.
- **Boundary**: The `rule` module contains no platform code. Every registration of a rule lives in that
  rule's extension, and its platform presentation is registered by the presentation module's extension under
  the same extension ID.

### Test fixture modules

Test-only modules that share fixtures across modules' tests.

- **Purpose**: Provides cross-module test objects (Fakes, `TestCoroutineDispatchers`).
- **Structure**: Each fixture module is a `testing` folder in the module group it supports, next to the code it
  builds on: `mahjong-logic/testing`, `mahjong-flow/testing`, `mahjong-storage/common/testing`,
  `mahjong-extension/testing`, `mahjong-rules/testing` and `mahjong-rules/<rule>/testing`. The
  build recognises fixture modules by that folder.
- **Characteristics**:
  - **Gradle project names**: The folder name is prefixed with its group, for example
    `:mahjong-logic:mahjong-logic-testing` and `:mahjong-flow:mahjong-flow-testing`.
  - **Dependency rule**: Each test sub-module depends on the production APIs needed to construct its fixtures.
    Production modules may consume these artifacts only from test source sets; production source sets must
    never depend on them.
  - **Cross-platform support**: JVM-specific `testFixtures` are forbidden. Use pure Kotlin modules to support
    future Kotlin Multiplatform expansion.
  - **Zero pollution**: Contains test-only code only. Must not affect production dependency direction.

### `:platform`

Platform adaptation and presentation layer.

- **Purpose**: Contains platform-specific implementations (e.g., Minecraft, Hytale). Implements repository and
  data-source interfaces defined in `:mahjong-flow` with platform-native storage, networking, rendering, and
  I/O. Serves as the final composition root for each platform.
- **Structure**:
  - `platform/{platform}/api`: The public API that extensions use to present a rule on the platform. It does
    not call the platform; `common` depends on it.
  - `platform/{platform}/common`: Code shared by every version of the platform that does not call the
    platform itself, such as contracts, configuration and presentation models.
  - `platform/{platform}/mod`: Code that calls the platform and is the same for every supported version.
    It is a source folder, not a Gradle project; each version's mod module compiles it.
  - `platform/{platform}/mod-{version}-{version}`: Adapter code that is the same only for the named versions,
    such as `platform/minecraft/mod-v1.20.1-v1.21.1`, compiled by the mod modules of those versions.
  - `platform/{platform}/{version}/mod`: Code that calls one platform version but no loader, compiled
    together with the shared folder above.
  - `platform/{platform}/{loader}`: Loader code that is the same for every version, such as
    `platform/minecraft/fabric`, compiled by each version's loader module.
  - `platform/{platform}/{loader}-{loader}`: Code that only the named loaders use, such as
    `platform/minecraft/forge-neoforge`, compiled by the loader modules of both.
  - `platform/{platform}/{version}/{loader}`: The loader module of one version: its entry points, metadata
    and packaging.
  - Each of these layers has a development-only `-debug` counterpart, such as `common-debug` and
    `{version}/{loader}-debug`.
- **Platform target registration**:
  - Formal platform targets are declared in `gradle/platform/<platform>/<version>/targets.toml`; directory
    presence alone does not
    register a build target.
  - The settings plugin derives each Gradle project path by removing the `platform/` prefix and replacing
    directory separators with underscores. Dots in version directory names remain dots.
  - For example, `platform/minecraft/v1.20.1/fabric` becomes `:minecraft_v1.20.1_fabric`.
  - Use `./gradlew listPlatformTargets` to inspect the currently supported targets instead of maintaining a
    duplicate list here.
- **Domain access**:
  - May depend on immutable domain models, value objects, rule-neutral interfaces, and built-in identifiers
    from `:mahjong-logic` when adapting them for rendering, persistence, networking, or platform presentation.
  - Does not hold the built-in rules' presentation. Their registrations and resources, such as translations,
    textures, sound files and advancements, live in each rule's presentation modules.
  - Must not perform authoritative rule decisions or mutate authoritative game state outside `:mahjong-flow`
    use cases and coordinators.
  - Must accept every valid `NamespacedId` wherever players enter or select an ID, such as commands or text
    input, quoting or escaping it when the platform's input syntax requires.

## Dependency Rules

All modules must strictly follow the rules below to form a one-way dependency chain.

- **Core direction**: `platform` -> `:mahjong-format` -> `:mahjong-flow` -> `:mahjong-logic` remains the
  authoritative application and domain dependency direction.
- **Supporting modules**:
  - `:mahjong-ai` depends on logic and Flow common contracts; Flow server and platform composition may use
    its strategies.
  - `:mahjong-extension:mahjong-extension-api` intentionally exposes selected logic, AI, and Flow registration contracts as a
    typed public facade.
  - The `:mahjong-rules` rule modules depend only on `:mahjong-extension:mahjong-extension-api`, and their presentation
    modules only on the rule and the platform's public API. Core and platform modules may use them in tests,
    never in production code; only the platform's final assembly lists them.
  - Platform composition lists the built-in rules and registers them ahead of third-party extensions.
    `:mahjong-extension:mahjong-extension-api` registers the rule-neutral built-ins, such as the built-in AI strategies,
    before both.
  - The protocol and persistence format modules depend inward on logic and Flow common, and are used only at
    their explicit serialization boundaries.
  - JSON belongs to the protocol and persistence format modules and to platform adapter code. Logic, AI, Flow common,
    server and client must not depend on `kotlinx.serialization.json`, and the extension API and the built-in
    rules must not use it; `verifyJsonFormatBoundary` checks their production sources.
  - `:mahjong-storage` modules depend inward on Flow and the persistence format; only platform composition
    chooses and uses them.
  - Test fixture modules are test-only fixture providers and may only appear in test source-set dependencies.
  - Core modules' production code does not depend on the built-in rules; their tests may run with them. The
    fixture modules outside `mahjong-rules` do not depend on the built-in rules at all.
  - Only modules of the same platform depend on a platform's modules, tests included. `verifyModuleDependencies` checks
    these dependency rules on every module's declared Gradle dependencies.
- **No reverse dependencies**: `:mahjong-logic` must not depend on any outer layer. `:mahjong-flow` must not
  depend on `platform`.
- **Platform access to domain types**: `platform` modules may directly depend on `:mahjong-logic` for
  immutable domain models, value objects, rule-neutral contracts, and identifiers needed by adapters. This is
  still a one-way outer-to-inner dependency; it does not authorize the platform to own business rules.
- **Platform API**: besides the extension API and the Flow server's application services, `platform` modules
  use the core's `platform` subpackages, whose declarations carry the `@MahjongCraftPlatformApi` opt-in marker.
  They do not use the core's `internal` subpackages, which only core modules share; neither do the built-in
  rules or the examples. `verifyInternalPackageUsage` checks the compiled production classes of every module
  outside the core and the test fixtures, which also catches inferred types that never appear in an import. See
  [Public API Compatibility](extensions-and-registries.md#public-api-compatibility) for the three layers.
- **No package cycles**: Within a module, packages depend on each other in one direction only. When two
  packages need each other, move the shared types to a lower package or let the lower package define an
  interface that the higher one implements. A feature package and its `internal` and `platform` access tiers count
  as one package. `verifyPackageCycles` checks the compiled production classes of every module and fails on
  any cycle.
- **Authoritative state changes**: Production platform code must route every authoritative game-state change
  through a `:mahjong-flow` use case or coordinator. It must not copy or mutate `TableState`, hands, tile
  walls, pending reactions, round progression, or equivalent state and write the result directly to
  a repository.
- **Rule decisions**: Production platform code must not invoke calculators, validators, analyzers, or rule
  policies to decide legal actions, wins, scoring, or game progression. Those decisions belong behind
  `:mahjong-flow` queries or use cases. Platform code may map their returned results into platform DTOs,
  assets, text, sounds, and rendering state.
- **Presentation adapters**: Platform code may use concrete built-in rule IDs, action IDs, and configuration
  types to register presentation mappings. For example, mapping a Riichi action ID to a Minecraft sound is
  allowed; independently deciding whether that action is legal is not.
- **Serialization boundaries**: Network and persistence adapters must use their explicit DTOs, registries, and
  versioned mappers. Do not serialize arbitrary domain objects directly merely because the platform can import
  their types.
- **Stable serial names**: Every `@Serializable` class, object and interface in the format modules declares its
  own `@SerialName`, so moving or renaming a class does not change the type names written into the data;
  `verifySerialNames` checks their production sources. Property names are still written as declared, so
  renaming a property still changes the data unless it has its own `@SerialName`. Enums are exempt because
  their entry names are what gets written. Sealed subtypes use the class name in snake case (`discard`).
  Types registered through an open registry, such as rule configurations and game lengths, use a namespaced
  name such as `mahjongcraft:riichi/game_length/east`, because several rules register types with the same
  class name.
- **No duplicate boundary models**: Do not create a second set of Flow DTOs solely to prevent renderers or
  presenters from reading immutable domain data. Introduce a dedicated DTO only when the network, persistence,
  privacy, compatibility, or lifecycle boundary requires one.
- **Development-only state setup**: Tests and development-gated debug scenarios may construct or replace
  authoritative state to provide deterministic fixtures. Keep this code inside an explicit test/debug
  boundary, prevent production player flows from calling it, and do not treat it as a precedent for normal
  platform mutations.
- **Same-layer dependencies**:
  - Inside `platform`, loader modules (e.g., `fabric`) build on their Minecraft version's mod module and the
    cross-version common module.
  - Current example: `:minecraft_v1.20.1_fabric` compiles the sources of `:minecraft_v1.20.1_mod` and depends on
    `:minecraft_common`. The mod module calls vanilla Minecraft but no loader API; see
    [Minecraft Build](platform/minecraft/build.md#version-mod-modules).
  - Development-only tools depend on the module they serve, never the reverse: for example,
    `:minecraft_v1.20.1_fabric-debug` -> `:minecraft_v1.20.1_fabric`. The adapter loads them only into
    development runs through the extension declarations in their mod metadata.
  - The debug tools follow the same layers: each loader's debug module, such as
    `:minecraft_v1.20.1_fabric-debug`, compiles the sources of `:minecraft_v1.20.1_mod-debug` and
    `:minecraft_common-debug`.
  - These are Gradle project paths, not source directory paths; see the platform table above for the mapping.
