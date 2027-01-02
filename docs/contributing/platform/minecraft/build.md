# Minecraft Build

Build rules for the Minecraft modules: the cross-version common layer, version mod modules and loader
modules. General Gradle configuration, targets, examples and CI are in [Build](../../build.md).

## Java and Remapping

- Minecraft version mod and loader modules use the Java policy declared by their selected platform target
  in `gradle/platform/minecraft/<version>/targets.toml`, not the core Java policy.
- Minecraft code uses Mojang's official names, which Fabric Loom modules select with
  `loom.officialMojangMappings()`. Code, comments and documentation name Minecraft classes and members
  by those names, for example `PoseStack` and `GuiGraphics`.
- The Minecraft loader convention makes every Fabric Loom remap task (`remapJar`, `remapSourcesJar`) share one
  build-wide slot, so remapping runs one task at a time while other work stays parallel. Two remap tasks running at
  once in the same daemon can fail with `ClosedFileSystemException` while reading a classpath JAR. New loader or
  version modules inherit this through the convention; do not add per-module workarounds.
- The root build script declares the Gradle plugins that Minecraft modules apply, such as Fabric Loom,
  without applying them, so every module loads the same plugin classes. Modules that apply different plugin
  sets would otherwise load Loom in separate class loaders, and Loom fails when it reaches another project, for
  example while an IDE sync creates `genSources` tasks. Declare a new loader's plugins there as well.
- ModDevGradle's tools that prepare Minecraft decompile and recompile it with the Java they run on. The version
  mod and loader conventions run them on the target's toolchain, or on Java 21 when the target is older, since
  the tools need at least Java 21. A newer Java names compiler-generated methods such as lambdas differently from
  vanilla, and development runs with mods that change those methods, such as Embeddium, then fail. The tools'
  cache does not record the Java version, so after changing it delete `~/.gradle/caches/neoformruntime` to
  recompile. CI disables toolchain downloads and installs only the JDKs a target declares, so a target whose
  toolchain is older than Java 21 lists 21 in `additional-java-toolchains` in its `targets.toml`.

## Version Mod Modules

- Each Minecraft version has one mod module, such as `platform/minecraft/v1.20.1/mod`, for the code and resources
  that call that Minecraft version but no loader API. Its build applies ModDevGradle in vanilla mode, the legacy
  plugin for 1.20.1 and the regular plugin from 1.21.1, so it compiles and tests against vanilla Minecraft with
  Mojang names and fails when code uses a loader API.
- Code, resources and tests that are the same for every supported Minecraft version live once in
  `platform/minecraft/mod`, which is a plain folder, not a Gradle project. Each version's mod module compiles it
  with its own sources through `includeSharedVersionSources()`, so the shared code is compiled and tested once
  per version. Where Minecraft versions differ, the shared code calls an adapter or extends a base class that
  each version's mod module provides with the same name, mostly in the `vanilla` package.
- Adapters use the newer Minecraft name when the newer version has a method that does the same thing: the older
  version's adapter is an extension function with that name. The shared code imports these functions, so the
  newer version declares the same names as extensions that only call the vanilla member, with
  `EXTENSION_SHADOWED_BY_MEMBER` suppressed; calls still resolve to the member. Differences without such a
  method get a neutral name that describes what the adapter does. Before using a newer name, check that the
  older version has no method with that name and a different purpose.
- Adapter code that is the same for some versions but not for all is in a folder that names those versions, such as
  `platform/minecraft/mod-v1.20.1-v1.21.1`. `includeSharedVersionSources()` and `includeSourcesOf` find it by its
  name, so a build script does not list it.
- Shared tests follow the same rule: where a test needs a Minecraft call that differs by version, such as
  creating saved data storage or locating a data pack folder, each version's mod module provides a test-only
  adapter with the same name in its own test sources.
- Data pack files whose format or folder name changes between Minecraft versions, such as recipes,
  advancements, loot tables and item tags, stay in each version's mod module.
- A loader that supports more than one Minecraft version with a continuing API keeps the adapter code that is
  the same for all of them in a shared folder named after the loader, such as `platform/minecraft/fabric`, which
  each version's loader module compiles through `includeSharedVersionSources()`, like the shared mod folder. Each
  version's loader module keeps what differs, such as networking, and the files every version has its own copy
  of: mod metadata, access wideners, mixin configurations and data pack files. A loader with one supported
  version keeps everything in its version folder.
- Forge and NeoForge are separate loaders, and each keeps its own adapter code. Code that both need, that Fabric
  cannot use and that calls neither loader's API, such as an integration with a mod made only for these two, is in
  `platform/minecraft/forge-neoforge`. Both loader modules compile it through `includeSharedLoaderSources`.
- Loader modules compile the mod module's sources and package its resources together with their own, instead of
  depending on its JAR. That JAR uses Mojang names, while each loader remaps the combined output to its own runtime
  names. The mod module's complete JAR is never distributed; only its public API is, as described in
  [Published Minecraft API](#published-minecraft-api).
- Loader modules call `includeSourcesOf` from build-logic to compile another project's sources and resources with
  their own, and for a module in a Minecraft version folder also the matching shared folder.
  `includeResourcesOf` packages only another project's resources, such as the textures and translations in
  `:minecraft_common` and in the built-in rules' Minecraft modules. Language files and `sounds.json` exist in
  several of these projects at the same path, so `mergeMinecraftJsonResources` merges them into one file per
  path and fails when two projects define the same key; `verifyPackagedMinecraftJsonResources` checks that the
  mod JAR contains every key. `includeTestSourcesOf` adds a test folder that only loader modules compile, such as
  the debug assembly test shared by the loader debug modules.
- Modules that use the version mod module's access transformer, such as Forge modules and debug modules, read it
  through `minecraftModAccessTransformer()`. The example's version modules have a small access transformer of their
  own instead, because an extension must not depend on what MahjongCraft opens for itself; only the
  example's Forge and NeoForge modules read the shared one, to run the mod during development.
- Forge and NeoForge modules call `hideForgeDeprecationsOfVanillaApis()`, as the
  [Forge adapter](../../../../platform/minecraft/v1.20.1/forge/README.md) explains.
- Logic that does not need Minecraft classes belongs in the cross-version common layer instead, so the code each
  new Minecraft version copies stays small.

## Published Minecraft API

- `:minecraft_api` and each version's mod module apply the `mahjongcraft.published-minecraft-api` convention, which
  publishes what a mod extending MahjongCraft compiles against. Their names and how to use them are in
  [Minecraft Versions and Compatibility](versioning.md).
- A mod module publishes only the classes in its `api/` reference signatures, and their sources. Other classes,
  resources and mod metadata stay out. `collectMinecraftApiClasses`, part of `check`, picks them and fails when a mod
  could not compile against them alone:
  - a signature, supertype, exception or annotation that Java code can see uses a MahjongCraft type that is neither
    published nor in a library declared with `minecraftApi`. Kotlin's `internal` members are public to Java, so they
    count too; keep them outside the protected packages when they need such a type;
  - a public function or property is `inline`, because its body would be copied into the other mod and may use
    unpublished classes. Such a declaration belongs in `:minecraft_api`, or should not be inline.
- Declare in `minecraftApi` the libraries whose types the published API uses. Minecraft is not one of them: the other
  mod's loader plugin provides it.
- The convention has no remote repository and no signing. The files are released together with the libraries that are
  ready; see [Releases](../../build.md#releases). The first target that loads a module
  produces its files.
- `verifyPublishedMinecraftApi` publishes the files and the libraries they use into `build/published-minecraft-api` and
  compiles the production code of the example against them in a
  [separate Gradle build](../../../../published-library-test/platform/minecraft/README.md), for the selected targets:

  ```shell
  ./gradlew verifyPublishedMinecraftApi --stacktrace "-PmahjongcraftTarget=minecraft-v1.21.1-fabric"
  ```

## Version Catalogs

- `gradle/platform/minecraft/versions.toml` holds what every Minecraft version shares: the Gradle plugins that build
  several Minecraft versions, such as Fabric Loom and ModDevGradle, and this project's own plugins for Minecraft modules.
  The root settings register it as the catalog `mc`.
- Each Minecraft version's `gradle/platform/minecraft/<version>/versions.toml` is registered as a catalog named `mc`
  plus the version digits, for example `mc1201` for `v1.20.1`.
- The runtime requirements of a loader are named `require-<loader>-<dependency>`, for example
  `require-fabric-language-kotlin`.

## Bundled Libraries

- The libraries a mod JAR carries are listed once, in the `minecraftModLibraries` extension of the loader and
  version mod conventions: the core modules and external libraries such as Koin, ktoml, SQLDelight, SQLite and
  kotlinx-io. Each loader module adds the list to `implementation` and to its own packaging, for example Loom's
  `include` or Forge's jar-in-jar, through `minecraftModLibraries.addTo`. Version mod modules and debug
  modules add the same list to `implementation` instead of repeating it.
- Packaging configurations pass `excludeRuntimeProvided = true`. It leaves out the libraries the selected
  target lists in `provided-versions`, such as the Kotlin standard library a Kotlin loader ships, and the SLF4J
  that Minecraft ships. A provided name without known modules fails the build, so a new provided library
  also needs its modules in build-logic.
- kotlinx-datetime is bundled only because ktoml needs it. ktoml 0.7.1 still refers to the old
  `kotlinx.datetime.Instant` that kotlinx-datetime 0.7.0 removed, so `libs` uses the compatibility release
  that keeps it. Fabric Language Kotlin ships kotlinx-datetime 0.8.0 and Fabric loads only the newer copy, so
  on Fabric the bundled copy is unused and the old type is missing; Kotlin for Forge ships none, so Forge and
  NeoForge use the bundled copy. Config files read with ktoml therefore must not use date or time types: the
  config tests check this with `tomlDateTimeTypes`, and the server test writes and reads back the server
  config on every target. Once ktoml releases a version that includes
  https://github.com/orchestr7/ktoml/pull/404, which moves to `kotlin.time.Instant` and makes
  kotlinx-datetime optional, upgrade ktoml and remove the kotlinx-datetime entries from `libs`, the bundled
  library list and `tomlDateTimeTypes` together.
- External Kotlin multiplatform libraries use their `jvm-` entries in `libs`, for example `jvm-koin-core`,
  because some packaging cannot identify the JVM variant that a common coordinate redirects to. Other modules
  keep the common coordinates.

## Mod Dependency Requirements

- Keep dependency versions and runtime requirements in the Minecraft version's catalog,
  `gradle/platform/minecraft/<version>/versions.toml`, named `require-<loader>-<dependency>`. A version used to
  compile the mod is not automatically its minimum supported version. Keep a separate requirement when
  metadata accepts older versions or a version range; do not derive it by trimming the build version.
- A required mod that we call or that provides libraries at run time, such as Fabric API and Fabric Language
  Kotlin, has two catalog entries: `-compile`, the oldest supported version, which matches its `require-` entry,
  and `-dev`, the newest version, which development runs and tests load to show that it still works. The oldest
  version of a language mod also matches the target's `provided-versions`. Loader modules add the first with
  `modCompileOnly` and the second with `modLocalRuntime`, so neither reaches players or the modules that depend
  on them.
- Each version/loader module selects the requirements its metadata needs through
  `MinecraftModPackagingExtension.dependencyRequirements`. Resource processing expands these values and
  tracks them as task inputs. Keep loader-specific keys and compatibility decisions in those modules,
  not in the shared packaging plugin.
- Reuse the exact target Minecraft version where appropriate. Keep intentional ranges, including `*`,
  unchanged unless support policy is explicitly being changed. Product and example metadata for the
  same target read the same catalog entries.

## Mod Versions

- A loader module's metadata version is its release train version with the Minecraft version and loader as
  SemVer build metadata, for example `0.4.0-SNAPSHOT+1.20.1-fabric`. Both come from the module's directory,
  as its JAR name `mahjongcraft-fabric-1.20.1-<version>.jar` does.
- Loaders compare this version differently: some ignore the build metadata, while others compare the whole
  string, so a mod that requires the same version as MahjongCraft must produce exactly the same version. A
  module in another directory, such as a debug module in `forge-debug`, sets its packaging's `loader` to the
  loader it runs on. Its JAR name keeps the directory name.
- A loader module's mod JAR is distributable unless its packaging sets `distributable` to `false`, as
  development-only modules and examples do. Distributable mods are what `collectCiArtifacts` gathers for CI:
  the JAR converted to run-time names, which is `remapJar` for Fabric Loom modules and `reobfJar` for
  ModDevGradle's legacy Forge modules, otherwise the plain JAR, as for ModDevGradle's NeoForge modules, which
  run with Mojang names. The plain JAR of Fabric Loom and legacy Forge modules keeps development names and is
  not distributable.
- `-PmahjongcraftBuildMetadata=<value>` appends `.<value>` to the metadata version and `+<value>` to the JAR
  version, for example to identify a CI build by its commit. It must be dot-separated letters, digits and
  hyphens, and it leaves project versions and the version policy unchanged.

## Development Runtime Mods

- Minecraft loader modules can declare named groups of mods that development runs load only on request,
  such as a shader mod for compatibility checks. Pass the groups as a comma-separated list:

  ```shell
  ./gradlew :minecraft_v1.20.1_fabric:runClient "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftDevMods=shaders,modmenu"
  ```

- Without the switch, or with an empty value, no group is loaded and development runs stay unchanged. The
  switch applies to the whole build: a module that declares groups fails the build for a selected group it
  does not declare and lists the groups it does declare, while a module that declares no groups, such as a
  debug module, ignores the switch. Like the example switch, it is not saved in `local.dev.properties`.
- Each loader module declares its groups in its build script through the `devMods` extension of the
  Minecraft loader convention. A group's mods are a bundle in the Minecraft version's catalog, so modules
  that offer the same group share it, for example `group("shaders", mc1201.bundles.dev.fabric.iris)`. Group
  names describe the environment, not one mod, while bundle names include the loader and name the mods, because
  each loader needs its own mods.
- Fabric Loom modules add selected groups to `modLocalRuntime`, ModDevGradle's legacy Forge modules to
  `modRuntimeOnly`, and ModDevGradle's NeoForge modules to `localRuntime`, which only the module's own run
  class path extends. The mods are neither bundled nor passed to modules that depend on the loader module.
  Another loader sets `configurationName` to its equivalent.
- When several targets are selected, one switch applies to all of them, so a loader that needs no mods for
  a group declares it empty, as Forge and NeoForge do for `modmenu` because their own mod list has a settings
  button.
- A group that loads a shader mod can also name a shader pack with `shaderPack(group = ..., pack = ...)`.
  When the group is selected, the client run puts the pack in its `shaderpacks` folder and writes the shader
  mod's settings to turn it on before the game starts, so manual runs and automated tests both run with
  shaders. The pack is a catalog entry, such as one from the Modrinth Maven repository, and is never
  bundled.
- Groups hold runtime mods only. Product code must not depend on them; see
  [Integrations with Other Mods](#integrations-with-other-mods).
- Fabric Loom removes the libraries a mod bundles in its own JAR when it prepares the mod for development
  runs, and expects them as Maven dependencies instead. When a mod's published metadata does not declare
  them, list those libraries in the group's bundle as well, at the versions the mod bundles.
- Development runs use the libraries of the target's Minecraft release. Loom would otherwise choose them for
  the Java version running Gradle, for example upgrading LWJGL on Java 19 or newer, while the runs use the
  target's Java toolchain. The loader convention sets Loom's runtime Java version to the target's toolchain
  unless a build sets it explicitly.
- A group name means the same kind of environment on every target, but each target chooses the actual mods.
  The groups a target declares, and how to use them, belong in that loader module's README.

## Integrations with Other Mods

An integration with another mod is optional: MahjongCraft builds, starts and plays without that mod.

- Compile against the lowest version we support, and run against the newest one in a development runtime group. The
  first catches a call to something the old version does not have, the second a call to something that is gone. The
  catalog lists both, and the compiled one ends in `-compile`, such as `iris-compile` next to `iris`.
- The lowest version is chosen for each mod and Minecraft version. Start from its oldest release there, and take the
  download numbers of its versions on Modrinth and CurseForge into account: an old beta that many still use is worth
  supporting, a version hardly anybody uses is not worth extra code. When an API we need was added or changed later,
  raise the lowest version instead of writing code for both. No upper limit is set.
- Declare the other mod as compile-only and optional in the metadata, without a version range: a range would stop the
  game instead of only the integration.
- Classes of the other mod are used only in classes that load when it is installed. Calls go through `OptionalModCalls`,
  which turns the integration off and logs once, with the installed version, when a class or method is missing or the
  other mod throws an exception. When the lowest version is not the oldest one players can install, check the version at
  startup as well, and log once that it is too old.
- A failure must not stop the game or a running match. Code that the other mod calls, such as entity behavior, goes
  through `OptionalModCalls` too. An integration that leaves something behind, such as a seated entity, cleans it up
  after it was turned off, without calling the other mod.
- Turning an integration off also hides our own mistakes, so an in-game test step fails when an integration was turned
  off during it, unless the step broke it on purpose.
- When the other mod releases a new version, update the one in the group and run the integration with it.
- Choose the folder of an integration by which targets can compile it:
  - every target: `platform/minecraft/mod`, such as Jade;
  - Fabric on every Minecraft version: `platform/minecraft/fabric`, such as ModMenu;
  - Forge and NeoForge: `platform/minecraft/forge-neoforge`, such as Touhou Little Maid;
  - one loader of one version: that loader's module, such as `platform/minecraft/v1.20.1/forge`.
- Inside that folder, everything for one mod is under its own `integration.<mod>` package:
  - `integration.<mod>.client`: code that works only on the client, such as Jade, ModMenu and Iris;
  - `integration.<mod>.server`: code that works only on the server;
  - `integration.<mod>`: code that both sides use, such as the seating of Touhou Little Maid. A dedicated server cannot
    load screens or rendering, so the client part of such an integration is still in `integration.<mod>.client`.
- Do not create a shared folder before at least two targets need the same code. For example, a `neoforge` folder is
  needed once two NeoForge versions share code that Forge cannot use. When support for the last Forge version ends,
  rename `forge-neoforge` to `neoforge`; package names contain no loader name and stay.
- When an integration's code differs between versions, keep the common part in the shared folder and only the different
  part in each version's module.
- Avoid mixins into another mod and reflection. Neither is checked by the compiler, so each needs a test that runs with
  the mod installed.

## Automated Test Runs

Common commands, each followed by what it runs. The sections below explain each kind of run.

- Every selected target's client and server tests, with a summary report; the server tests accept the
  Minecraft EULA on your behalf (see [Automated Server Test](#automated-server-test)):

  ```shell
  ./gradlew autotest "-PmahjongcraftTarget=minecraft-v1.20.1-fabric,minecraft-v1.20.1-forge,minecraft-v1.21.1-fabric,minecraft-v1.21.1-neoforge,minecraft-v26.1.2-fabric" "-PmahjongcraftAutotest=true"
  ```

- One loader's client and server tests at the same time, with a summary report: select only that target.

  ```shell
  ./gradlew autotest "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftAutotest=true"
  ```

- The same with the example's client test in place of the loader's own, which also covers screens that need
  extension content:

  ```shell
  ./gradlew autotest "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftExample=true" "-PmahjongcraftAutotest=true"
  ```

- One module's tests without a summary report; failed checks do not fail the build:

  ```shell
  ./gradlew :minecraft_v1.20.1_fabric:autotestTarget "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftAutotest=true"
  ```

- Only the client test, every step:

  ```shell
  ./gradlew :minecraft_v1.20.1_fabric:runClient "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftAutotest=true"
  ```

- Only some client steps, listed by id; the step that enters the test world always runs, and an id that names
  no step fails the test:

  ```shell
  ./gradlew :minecraft_v1.20.1_fabric:runClient "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftAutotest=table,replay"
  ```

- Only the server tests of the selected targets, with a summary report; this is what CI runs and it needs no
  switch:

  ```shell
  ./gradlew autotestServer "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
  ```

- Only the client tests of the selected targets, with a summary report; this is what the client CI runs:

  ```shell
  ./gradlew autotestClient "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftAutotest=true"
  ```

- Options that combine with any of the above:
  - `-PmahjongcraftAutotestParallel=<count>`: how many games run at once.
  - `-PmahjongcraftAutotestShard=<number>/<count>`: only one part of the client test, for running it on several
    machines, such as `1/2` on one and `2/2` on the other. See
    [Splitting the Client Test](#splitting-the-client-test).
  - `-PmahjongcraftAutotestKeep=<count>`: how many reports to keep.
  - `-PmahjongcraftAutotestServerPort=<port>`: the first server port.

Each kind of run in detail:

- Development clients can test themselves without anyone at the keyboard. Pass the steps to run, or `true`
  for all of them:

  ```shell
  ./gradlew :minecraft_v1.20.1_fabric:runClient "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftAutotest=true"
  ```

- The example's loader modules take the same switch and also load the debug module, so the same steps run with
  the example extension installed; build them with `-PmahjongcraftExample=true`:

  ```shell
  ./gradlew :example-minecraft_v1.20.1_fabric:runClient "-PmahjongcraftTarget=minecraft-v1.20.1-fabric" "-PmahjongcraftExample=true" "-PmahjongcraftAutotest=true"
  ```

  Some checks need an extension's content, such as the multi-choice settings screen, which no built-in rule
  uses. A run without that content records the check as skipped.
- The loader modules pass the switch to their runs as the `mahjongcraft.autotest` system property, together
  with the module name for the report. Without the switch, development runs stay unchanged. The debug tools
  read the property, so the packaged mod never runs automated tests.
- Test runs use their own run directory, `run/autotest-client`, so the test's options and worlds never touch
  the normal development client. The client always signs in as `MahjongTest` with a 1920×1080 window.
- Before the client starts, `prepareAutotestClient` writes the options that must hold from startup into the run
  directory's `options.txt`: the accessibility onboarding counts as seen and the narrator is off, so the first
  launch neither shows that screen nor reads it aloud through the system's speech, which the null sound output
  does not cover. Other options keep their previous values.
- Once the title screen has loaded, the client skips the first-launch accessibility screen if it still appears,
  for example when launched without Gradle, sets fixed display options (field of view, GUI scale, view
  bobbing, clouds), deletes the previous test world, creates a flat creative world with a fixed seed, runs the
  selected steps, writes a report and closes the game. The world
  keeps a fixed time and clear weather, and spawns no mobs. The report lives in the run directory under
  `autotest/<start time>/` as `report.md`, `report.json` and screenshots, and `autotest/latest.txt` names the
  latest folder. Closing the game early still writes a report that marks the unfinished step as aborted.
- Each run keeps only the latest 10 report folders and deletes older ones when it starts. Pass
  `-PmahjongcraftAutotestKeep=<count>` to keep a different number. Only folders named with the report time
  format are deleted; anything else under `autotest/` stays.
- While a test runs, the game ignores mouse and keyboard input, leaves the cursor free and keeps running without
  focus. Its client run sets `ALSOFT_DRIVERS=null`, so OpenAL Soft loads and plays sounds into a null output that
  nobody hears; the test records each sound request in the report. Do not minimise the window: Minecraft stops
  drawing while minimised.
- The steps and the input and sound handling live in the
  [shared Minecraft mod debug tools](../../../../platform/minecraft/mod-debug/README.md).

### Splitting the Client Test

- `-PmahjongcraftAutotestShard=<number>/<count>` divides the client steps into that many parts and runs one of
  them. Any count works. Without it every selected step runs in one game.
- Every part works out the same division on its own, so the machines do not need to talk to each other. Start all of
  them from the same commit with the same options: normal and accelerated runs divide the steps differently. The steps
  that take longest are placed first, each in the part that ends up shortest, and a part keeps the normal order of
  its steps.
- A step names the steps it cannot do without in `requires`, such as `table`. They run in the same part before it,
  so a preparation can run in several parts. Every other step runs in exactly one.
- The report lists every step, with the ones left to other parts as skipped, and names the part and the
  preparations that several parts may run.
- For a new step:
  - List in `requires` every step whose result it uses. Prefer a step that prepares its own situation: a step that
    is not listed may not have run in the same game.
  - When it takes more than about ten seconds, add its time to `AutotestStepDurations`. A step without a time still
    runs, but the parts may take unequal time.

### Automated Server Test

- The dedicated server has its own automated test. It needs no switch:

  ```shell
  ./gradlew autotestServer "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
  ```

- The root `autotestServer` task runs the server test of every selected target and no client. When the runs
  have ended it writes `build/reports/autotest-server/<start time>/summary.md` and fails if a report did not
  pass or a server wrote no report. With no server test among the selected targets it starts no server and
  passes. CI runs this task for every Minecraft target (see [Continuous Integration](#continuous-integration)).
- A loader module's own task, such as `:minecraft_v1.20.1_fabric:autotestServer`, runs only that module's two
  servers and does not judge the result: it succeeds even when checks failed, so read its report.
- **The test accepts the Minecraft EULA on your behalf.** Before the first server starts,
  `prepareAutotestServer` writes `eula=true` to the test's own `run/autotest-server/eula.txt` and prints a
  warning, and every report repeats the reminder. Do not run the server test unless you agree to the
  [Minecraft EULA](https://aka.ms/MinecraftEULA). The normal `run/server` is never touched.
- The same task deletes the previous test world and MahjongCraft's config folder, so the mod writes a fresh
  config from its template on every run, and writes fixed server settings: a flat world with a fixed
  seed, offline mode and peaceful creative play. The port is 25599 plus the target's position in the whole
  target catalog sorted by ID, so `minecraft-v1.20.1-fabric` uses 25599 and `minecraft-v1.20.1-forge` 25600.
  Pass `-PmahjongcraftAutotestServerPort=<port>` to start from another port.
- The test has its own run tasks and run directory, so the development server is never part of it:
  `runServer` and an example's `runServer` start as usual and run no test, with or without
  `-PmahjongcraftAutotest`.
- The test starts the server twice. The first run, `runAutotestServerStart`, plays at tables, takes the seated
  bots offline and back while an unseated bot watches, checks that leftover table objects whose match or
  room is gone remove themselves, and stops in the middle of a match. The second run,
  `runAutotestServerResume`, loads the same world, checks what was restored and that the matches stay paused
  until the seated bots rejoin, then finishes the matches. It then aborts a match whose seated bot stays offline
  past a short pause limit, and plays a match of three idle seated bots that ends after one inactive round.
- Before the second run starts, the test deletes the world's table location index, after checking that the
  world and the index belong to this run's first run. It then checks that the tables load before the server
  has started and that the index lists them again within two ticks. Running `runAutotestServerResume` on its
  own fails this check once the latest report already has second-run results, or when the world's index does
  not list the first run's tables.
- At the end of the second run the test reloads the data packs and checks commands through the new command
  dispatcher, then keeps a dedicated bot online while the server stops and checks that the world receives its
  disconnect before it closes.
  Both runs write into the same report under `run/autotest-server/autotest/<start time>/`, which keeps the
  latest reports like the client test.
- Every match of the test uses a fixed seed and the beginner AI strategy, whose decisions depend only on the
  match, so every run and every target plays the same matches and takes the same time. A change to a rule, the
  AI or how tiles are dealt makes the same seed play a different match; when the test becomes long after such
  a change, pick another seed number in `server-matches.json`.
- `-PmahjongcraftAutotest=<step>[,<step>...]` limits the server test to the listed steps, as it does for the
  client test. Without it every step runs.
- The root `autotestServer`, `autotestClient` and `autotest` tasks copy every report, and the files each game
  wrote to its `logs` folder during the run, into the summary's folder, one subfolder per report such as
  `minecraft_v1.20.1_fabric-server/`. The summary links the reports by relative path, so the folder can be
  moved or uploaded as a whole.

### Startup Fault Test

- A separate test checks that a dedicated server whose startup fails after the world has opened still closes
  the world. Neither `autotestServer` nor `autotest` runs it, and CI does not run it; run it on its own:

  ```shell
  ./gradlew autotestServerStartupFault "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
  ```

- `prepareAutotestStartupFault` prepares the test's own run directory, `run/autotest-startup-fault`. It
  deletes the previous test world, crash reports and evidence folder, writes the same fixed server settings
  and EULA acceptance as the server test, and writes a new run identifier. The port is the server test's port
  plus 100, so both tests can run at the same time.
- The debug module throws an exception carrying the run identifier while the server is about to start, right
  after the world has opened. The server then writes a crash report and stops. The test writes its evidence to
  `run/autotest-startup-fault/autotest-startup-fault/report.json`.
- After the server process has ended, `autotestServerStartupFault` fails unless all of these hold:
  - The report belongs to this run, and the world was open when the exception was thrown.
  - The server never started, and MahjongCraft logged no errors.
  - A crash report's exception header, or one of its `Caused by:` lines, is the injected exception with this
    run's identifier.
  - At least one of the stopping and stopped events fired, and the world was closed after each one that
    fired. When the startup fails before any dimension has loaded, vanilla's shutdown throws partway, so
    Fabric never fires the stopped event, and Forge and NeoForge never fire the stopping event.
- The check does not use the server's exit code. Gradle stops a server that is still running after five
  minutes.

### World Upgrade Test

- The world upgrade test opens a world made by an older target on a newer one and checks that MahjongCraft's
  data survived Minecraft's upgrade; [Minecraft Persistence](persistence.md#minecraft-version-upgrades) lists the rules
  it guards. A target lists the targets it upgrades from under `upgrade-from` in its `targets.toml`; today
  1.20.1 Fabric upgrades to 1.21.1 Fabric and 26.1.2 Fabric, 1.21.1 Fabric to 26.1.2 Fabric, and 1.20.1 Forge
  to 1.21.1 NeoForge.
- Each half runs in its own build with one target selected. Neither `autotestServer` nor `autotest` runs it:

  ```shell
  ./gradlew autotestUpgradeCreate "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
  ./gradlew autotestUpgradeCheck "-PmahjongcraftTarget=minecraft-v1.21.1-fabric" "-PmahjongcraftUpgradeSource=minecraft-v1.20.1-fabric"
  ```

- Both halves use the loader module's own run directory, `run/autotest-upgrade`, prepared like the server
  test's with a new run identifier. The port is the server test's port plus 200.
- `autotestUpgradeCreate` starts the older target's server. A bot places a riichi table, opens a room, fills
  it with AI and starts a match as the dealer, which then waits for the bot's discard. Tiles with faces other
  than the default and every scoring stick denomination go into a chest and the bot's inventory. One finished match
  is saved to the match history and one result to the bot's match data. The server records the match progress,
  the items, the saved match and the match data in `autotest-upgrade/report.json` and stops, which saves the world
  and the bot. When every check passed, the task copies the world and the report to
  `build/autotest-upgrade/<target>/`.
- `autotestUpgradeCheck` takes that world from the target named by `-PmahjongcraftUpgradeSource`, which must
  be listed under the target's `upgrade-from`. It fails when the older target has not created one. The newer
  target's server reads the match before its first tick, then checks:
  - The table block keeps its table, and the match is restored with the same room members and progress.
  - MahjongCraft's data is loaded, whatever name the loader gives the mod's data pack.
  - Every chest slot and, after the bot joins again, every inventory slot keeps its tile face or stick
    denomination.
  - The saved match can be read with the same content, and the bot's match data shows the same numbers.
  - MahjongCraft logged no errors.
- The task copies the report to `build/autotest-upgrade/<source>-to-<target>/` and fails with each failed
  check. Gradle stops a server that is still running after 15 minutes.

### Running Every Target

- The root `autotest` task runs every selected target's client and server tests in one build. With
  `-PmahjongcraftExample=true` it runs each example's client test instead of its loader module's own client
  test: the example client loads the main mod, runs the same steps and also covers the extension's content.
  A loader module's `runClient` can still run its own client test directly:

  ```shell
  ./gradlew autotest "-PmahjongcraftTarget=minecraft-v1.20.1-fabric,minecraft-v1.20.1-forge,minecraft-v1.21.1-fabric,minecraft-v1.21.1-neoforge,minecraft-v26.1.2-fabric" "-PmahjongcraftAutotest=true"
  ```

- The root `autotestClient` task runs only the client tests, choosing each target's client the same way, and
  writes `build/reports/autotest-client/<start time>/summary.md`. Like `autotest` it needs
  `-PmahjongcraftAutotest`, which sets up the client's run directory and launch options. A loader or example
  module's own `autotestClient` task runs only that client and does not judge the result.
- At most two games run at the same time; pass `-PmahjongcraftAutotestParallel=<count>` to change it. Each game
  needs a few gigabytes of memory, and every client opens its own window.
- `-PmahjongcraftAutotestServerPort` sets the first server port; each loader module adds its target's position
  in the catalog, which does not depend on the selection, so servers that run together never share a port.
- Targets of different Minecraft versions can run together. With `-PmahjongcraftExample=true`, targets that
  declare no example modules run without example tests.
- A failing or crashing target does not stop the others. When every run has ended, the task writes
  `build/reports/autotest/<start time>/summary.md`, which links each report and lists the failed checks, and
  fails if any report did not pass or a run wrote no report. Only reports started during this build count,
  and the latest summaries are kept like the reports.

### Before Committing

- When a change touches code that runs in Minecraft, including `mahjong-flow`, rule modules and the
  Minecraft modules, run the client and server tests of every affected target before committing. CI runs
  the same two kinds of test, in separate workflows (see [Continuous Integration](#continuous-integration)).
  List every affected target in one build, so their games run side by side (see
  [Running Every Target](#running-every-target)), and pass `-PmahjongcraftExample=true` so targets that
  declare example modules test them too:

  ```shell
  ./gradlew autotest "-PmahjongcraftTarget=<target>,<target>" "-PmahjongcraftExample=true" "-PmahjongcraftAutotest=true"
  ```

- As an exception, a change that only adds or changes test steps needs a run on one target, but that run
  must include the changed steps. Steps that play at the shared test table need the `table` step in the
  same run, so either run the whole client test or list `table` together with them in
  `-PmahjongcraftAutotest`.

## Showcase Screenshots

- The Minecraft 1.21.1 Fabric development client can take the promotional screenshots by itself. Load the
  shader group so the pictures use shaders:

  ```shell
  ./gradlew :minecraft_v1.21.1_fabric:runClient "-PmahjongcraftTarget=minecraft-v1.21.1-fabric" "-PmahjongcraftShowcase=true" "-PmahjongcraftDevMods=shaders"
  ```

- `-PmahjongcraftShowcase=true` passes the `mahjongcraft.showcase` system property and the path of
  `docs/assets/branding/title.png` to the run. It cannot be combined with `-PmahjongcraftAutotest`; the build
  fails if both are set.
- The run uses its own run directory, `run/showcase-client`, signs in as `Steve` with the default Steve skin and a
  2560×1440 window, and writes the same startup options as the automated client test before it starts.
- Once the title screen has loaded, the client hides every MahjongCraft panel, highlight and tile label,
  creates a creative world with normal terrain, a fixed seed and a fixed evening time, and flies to the
  nearest cherry grove. It checks the fixed table spot next to the grove, without digging into the
  terrain, and that the sun reaches the tabletop; when a tree blocks the spot or shades the table, it
  generates the world again. It then places a table, stools and a few props, and starts a match with a
  simulated second player, who looks like Alex, and two AI players from a fixed seat order so the player always
  sits on the same side. A Steve stand-in sits in the player's seat, and the faces of the robots are fixed
  instead of random.
- It loads a mid-game debug scenario and takes a screenshot from each camera, turning the distant scenery
  camera around the table when terrain blocks its view. It then loads a scenario where the player has just
  drawn the winning tile, declares tsumo and captures the lightning of the win effect. Each screenshot waits
  until the terrain around the camera is loaded and built, then a fixed number of ticks so the shader's
  temporal effects settle.
- It also takes interface screenshots with the default panels: the full room before the match starts, the win
  settlement from behind the player and, from the player's own view without the stand-in, the replay viewer, a
  running match and the choice to call pon.
- It then takes the mouse mode screenshots: the player pointing at the drawn tile and, after the second player
  has started a match of their own at the same table, the view of a spectator with the other hands laid flat.
  Last come the match data screenshots, filled with demo matches and a few advancements, with the default look
  and with the built-in wooden theme.
- The results go to `showcase/<start time>/` in the run directory: the original screenshots and, for each
  scene screenshot, a 2:1 and a 16:9 crop, a 1280×640 JPEG for the GitHub social preview with the title over a
  darkened top, at most 1 MB, and `showcase.json`, which lists every camera, the table position and the
  checks. `waits.json` shows what the run is waiting for, so look there when it stops making progress. The latest
  folders are kept like the automated test reports. The game closes when it has finished.
- The scene and its cameras live in the
  [shared Minecraft mod debug tools](../../../../platform/minecraft/mod-debug/README.md).

## Test Coverage

General use is described in [Build](../../build.md#test-coverage).

- To measure the client test as well, run it together with the report, for example on one target:

  ```shell
  ./gradlew autotestClient :koverHtmlReport --stacktrace "-PmahjongcraftCoverage=true" "-PmahjongcraftTarget=<target>" "-PmahjongcraftAutotest=true" "-PmahjongcraftAutotestAccelerate=true"
  ```

- Mixin classes always show as not covered: their code runs inside the Minecraft classes they change.
- When targets of two Minecraft versions are built together, a class compiled from the shared source by both
  version modules appears once, covered if either version's tests ran it. Build one target to see a single
  version.

## Releases

The steps of a release are described in [Build](../../build.md#releases).

- `verifyMinecraftApiBundle` tests the published Minecraft API with every loader before the files are signed.
- The metadata in each mod JAR must name the version with the Minecraft version and the loader (see
  [Mod Versions](#mod-versions)).
- `player-files.main.kts` in `.github/scripts/platform/minecraft/` checks that version and adds the
  [tested mods](#tested-mods) to the release notes. `store-release.main.kts` publishes the files to Modrinth and CurseForge.
  Another store needs a command there, its name in `player-files.main.kts` and a job in `release.yml`.
- `MODRINTH_TOKEN` needs the scope `VERSION_CREATE`. CurseForge shows a new file only after its own review.
- `loaders` in `platform/minecraft/stores.json` gives each loader's name and the mods it requires or can use, which the
  stores show with a file. A new loader needs an entry.
- The tags `mc<Minecraft version>-<version>` belong to the mod before its rewrite, up to 0.3.13. They stay as they
  are.

### When a Store Job Fails

Repeat only the failed job, as described in [When a job fails](../../build.md#when-a-job-fails).

- `Modrinth` skips versions that exist, and fails when what is published is not the approved file.
- CurseForge cannot be asked which files exist, so the job remembers the files it uploaded. When it says that the result of
  an upload is unknown, it refuses to go on: delete the files of this version from the project there, and the artifacts
  `curseforge-*` from the run, then repeat it.

### Tested Mods

The release notes end with the versions of other mods the files were tested with, in the English and in the Chinese
text: a table of all files on GitHub, and in the stores the list of the one file. The release adds them, so do not write
them in the changelog.

- `tested` in `platform/minecraft/stores.json` names the mods of each loader: the name their developers use, the key
  of the version in the version catalog of each Minecraft version, and `minimum` when older versions are known not to
  work.
- The key is the one the [development runs](#development-runtime-mods) load. Its value must be a version players know,
  not an internal ID of Modrinth.
- List a mod only when the automated client tests run with it before a release. CI runs them without these mods, so
  before preparing the release commit run them on every target with the groups `shaders`, `modmenu`, `object-info` and
  `maids` (see [Running Every Target](#running-every-target)).

## Continuous Integration

`.github/workflows/ci-minecraft.yml` verifies every Minecraft target in its own job, with the steps shared by
all platforms (see [Build](../../build.md#continuous-integration)). On top of them it does the following.

- It passes `-PmahjongcraftExample=true` for a target that declares example modules, so the example mod is
  built and tested with the mod.
- It passes the short commit hash as [build metadata](#mod-versions), so a mod built by CI reads like
  `0.4.0-SNAPSHOT+1.20.1-fabric.a0f6307` and its JAR like
  `mahjongcraft-fabric-1.20.1-0.4.0-SNAPSHOT+a0f6307.jar`. Local builds leave it out.
- The Gradle cache the verification saves on the default branch includes the Minecraft files Fabric Loom and
  ModDevGradle prepared.
- The jobs that run the game leave out the Koin dependency check, which the verification makes. On the default
  branch the verification compiles the loader module and its debug module once more without the check and saves
  the result. Those jobs reuse it while neither these modules nor what they compile against has changed.
- The target's [automated server test](#automated-server-test) runs with the game time sped up in a job of its own,
  `Server test`, on every branch:

  ```shell
  ./gradlew autotestServer --stacktrace "-PmahjongcraftAutotestAccelerate=true" "-PmahjongcraftTarget=<target>"
  ```

  The job uploads `build/reports/autotest-server/`, which holds the summary, each server's report and its
  logs, whether the test passed or not. The build writes that folder last, so when the step timed out or the
  build stopped before the summary, the workflow uploads the reports and logs from each server's own
  `run/autotest-server/` instead, as a separate `server-autotest-accelerated-raw-<target>` upload.
- A `Duplicate code` job, beside the per-target jobs, runs `verifyDuplicateCode` once with every Minecraft
  target and their examples selected, so duplicates across versions and loaders show up. It installs every
  target's JDKs but compiles nothing, and uploads `build/reports/duplicate-code/` as `duplicate-code-report`
  whether the check passed or not.
- A `World upgrade` job runs the [world upgrade test](#world-upgrade-test) for each upgrade the target
  catalog lists, both halves on the same runner, and uploads `build/autotest-upgrade/` with the servers' logs
  as `world-upgrade-<source>-to-<target>` whether the test passed or not.
- **A CI run accepts the Minecraft EULA on the runner**, on behalf of the owner of the repository the
  workflow runs in, including a fork, because the server and world upgrade tests write `eula=true` into their
  run directories.
- `.github/workflows/ci-minecraft-client.yml`, named `CI (Minecraft client)`, runs each target's client test
  apart from the verification, so a slow or unstable client test does not change its result. `CLIENT_SHARDS` at the
  top of `minecraft-client-test.yml` sets how many jobs [share the steps](#splitting-the-client-test) of a target.
  It runs on every push and pull request and can be started by hand. The runner has no display and no GPU,
  so the job installs Xvfb and Mesa, sets `LIBGL_ALWAYS_SOFTWARE=1` so OpenGL is drawn in software, and runs
  the test inside a 1920×1080 virtual display:

  ```shell
  xvfb-run --auto-servernum --server-args="-screen 0 1920x1080x24" ./gradlew autotestClient --stacktrace "-PmahjongcraftAutotest=true" "-PmahjongcraftAutotestAccelerate=true" "-PmahjongcraftAutotestShard=<number>/<count>" "-PmahjongcraftExample=<true|false>" "-PmahjongcraftTarget=<target>"
  ```

  It uploads `build/reports/autotest-client/`, with the summary, the client's report, screenshots and logs, as
  `client-autotest-<target>-<number>`, or the files from the client's own `run/autotest-client/` as
  `client-autotest-raw-<target>-<number>` when the build stopped before the summary.

  The `Every client step ran` job then merges the reports of each target. It fails when a step ran in no job, or
  ran in several without being a preparation for other steps.

### Tests at Normal Speed

Every push and pull request runs the server and client tests with the game time sped up, on every branch, because that
finishes sooner. A problem that only shows at normal speed, such as one in an animation or a countdown, does not appear
there. `.github/workflows/ci-minecraft-normal-speed.yml`, named `CI (Minecraft normal speed)`, looks for those.

- It only runs when started by hand: on the repository's Actions page choose the workflow, press `Run workflow`, and
  choose the branch, one target or all of them, and the server tests, the client tests or both. The button appears once
  the workflow is on the default branch, and the chosen branch must contain the workflow as well.
- Run it after a larger change to animations, countdowns, the mouse mode or rendering, and a few days before a release.
- It must pass with every target and test on the commit to release, on `main`, in its first attempt. The workflow
  `Release` checks that (see [Making a release](../../build.md#making-a-release)). A run with fewer targets or tests ends
  with a job named `partial result`; it does not count, and does not hide an earlier complete run of the same commit.
- With the server tests it runs them at both speeds, and the job `Compare normal and accelerated runs` checks that both
  ended the same matches the same way with the same replays.
- A complete run starts about as many jobs as GitHub runs at once, so start it when no other CI run is waiting.
- Both speeds use the same jobs: `minecraft-server-test.yml` and `minecraft-client-test.yml` hold the steps, and the
  workflows call them with or without `accelerate`.
- GitHub cannot read the list of targets from the catalog. After adding or removing a target, change the choices of
  `target` in the workflow; the job `List targets` of `CI (Minecraft)` fails until they match.

To run a test at normal speed on your own computer, leave out `-PmahjongcraftAutotestAccelerate=true`.
