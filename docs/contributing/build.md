# Build

## Gradle Build Configuration

- The repository tracks `gradle.properties` with conservative daemon defaults suitable for the
  multi-module build. They are maximum JVM limits rather than memory reserved at startup.
- The Kotlin compile daemon has its own limit, `kotlin.daemon.jvmargs`, set higher than the Gradle daemon
  because compiling the Minecraft modules needs more heap.
- Developers may override `org.gradle.jvmargs` and `kotlin.daemon.jvmargs` in the Gradle user home
  (`~/.gradle/gradle.properties`). CI jobs should set limits appropriate for their runner instead of
  assuming the repository defaults fit every environment.
- Parallel project execution is enabled by default. Memory-constrained environments can pass
  `--no-parallel` and lower `org.gradle.workers.max` in their Gradle user properties.
- The configuration cache is enabled by default. Custom tasks must not read `Task.project` while executing;
  pass the data they need as task properties at configuration time. A new platform target must build and run
  its `run` tasks with the configuration cache, or document why its builds pass `--no-configuration-cache`.
- The local build cache is enabled by default and lives in the Gradle user home, so worktrees and branches
  reuse each other's compile, test and check results. A task is cached only when every input that affects it
  is declared: a test that reads a file or setting outside its declared inputs must declare it, as tests do for
  the `MAHJONGCRAFT_*` environment variables. Custom tasks are not cacheable unless marked `@CacheableTask`.
  Pass `--no-build-cache` or `--rerun` to run a task again regardless.
- The built-in `core` target loads only logic, flow, AI, extension API, and testing modules. Formal
  platform targets are declared in `gradle/platform/<platform>/<version>/targets.toml`; directory presence
  alone does not
  make a platform releasable.
- The core modules are Kotlin Multiplatform libraries. Each module declares its targets in its own build
  script, and every target compiles in every build, so code in `commonMain` and `commonTest` must work on
  all of them. Code for one target belongs in that target's source set, such as `jvmMain` or `jvmTest`, or
  behind an `expect`/`actual` pair with an actual for every target.
- A platform target lists the environments its artifacts run in under `runtime-environments` in
  `targets.toml`, using Kotlin target names. Its builds run the core modules' tests for those environments
  only; the `core` target runs the tests of every environment. Changes to core modules therefore need a
  `core` build besides the platform builds.
- Target selection precedence is `-PmahjongcraftTarget`,
  `ORG_GRADLE_PROJECT_mahjongcraftTarget`, `MAHJONGCRAFT_TARGET`, `local.dev.properties`, then
  `core`. On PowerShell, quote target properties containing dots, for example:

  ```shell
  .\gradlew.bat build "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
  ```

- A selection may list several targets separated by commas, for example
  `minecraft-v1.20.1-fabric,minecraft-v1.20.1-forge`, to build and sync both loaders of one Minecraft
  version together, or targets of different Minecraft versions. The build loads the union of their modules
  once. Each module takes its Java version and the libraries its runtime provides from the targets that
  contain it; a module shared by targets with different Java versions compiles with the newest of their
  toolchains to the oldest of their releases, so every target can load it. `core` cannot be combined with
  other targets. CI still verifies every target on its own.
- Properties that only apply to Minecraft builds, such as extra mods for development runs and build
  metadata, are described in [Minecraft Build](platform/minecraft/build.md).
- Core modules use `core-java-toolchain` and `core-java-release` from `gradle/libs.versions.toml`.
  Platform modules use the Java policy declared by their selected platform target; see
  [Minecraft Build](platform/minecraft/build.md) for the Minecraft modules.
- Every Kotlin and Java compilation treats warnings as errors, in every module and in `build-logic`. A
  dependency or compiler upgrade that introduces warnings has to resolve them in the same change. Add
  `-Xrender-internal-diagnostic-names` to a module's Kotlin compiler arguments temporarily to print the
  name a `@Suppress` needs.
- MahjongCraft release trains are independent: each platform product and each library line reads its own
  version from `gradle/libs.versions.toml`. Modules under `platform/` and `example/platform/` get the version
  of the release train their target declares from the base convention; the others set their version in
  their build script. The root and testing projects remain `0.0.0-dev` because they are not published.

## Version Catalogs and Targets

- `gradle/libs.versions.toml` (`libs`) holds the versions shared by every platform version: Kotlin, the
  core libraries and build tooling.
- Each platform version has its own folder, `gradle/platform/<platform>/<version>/`:
  - `targets.toml` declares that version's platform targets. The build reads every such file and fails
    when two files declare the same target ID. A target whose build tools need a JDK other than its
    `java-toolchain` lists it in `additional-java-toolchains`; CI installs only the JDKs a target declares.
    A target whose worlds must open those of older targets lists them under `upgrade-from`; each pair gets a
    world upgrade test, and `writeCiTargetMatrix` writes them as a second matrix,
    `build/ci/upgrade-matrix.json`.
  - Every target declares `release-train`, the product its artifacts ship in, such as `minecraft-mod`. The
    train's version is the `<train>-version` entry in `libs`, and targets of one train release together.
    Modules under `platform/` and `example/platform/` take the train of the targets that list them; other
    modules a target lists, such as a built-in rule's platform module, keep their own version line. A
    module listed by targets of two trains fails the build, even in a core-only build: move code that both
    products need into a module of its own. `verifyProjectVersionPolicy` also fails for a module under those
    folders that has a build file but is listed by no target.
  - `versions.toml`, when present, holds that version's dependencies and runtime requirements as a separate
    catalog.
- A platform's `gradle/platform/<platform>/versions.toml`, when present, holds what all its versions share, such as the
  Gradle plugins that build them. Each platform's build guide names its catalogs.
- Catalog names use lowercase words joined by `-`, never camelCase, so Gradle accessors stay predictable,
  and no segment may be a Kotlin keyword such as `for`. A name must not also be the prefix of another
  name, for example `foo` next to `foo-bar`; choose a distinct name instead.
- Group entries into sections with a `#` comment heading, in the same order in `[versions]` and
  `[libraries]`. Keep runtime requirements written into package metadata apart from the compile versions, with names
  that start with `require-`.

## Runtime-Provided Versions

- Some platforms load libraries the build output does not bundle, for example a loader that ships the Kotlin
  standard library. A target records those versions in `targets.toml` under `[targets.provided-versions]`,
  keyed by `libs` version names. `kotlin` stands for the Kotlin standard library.
- Only one copy of a provided library is loaded, so the project may not use a newer version than any target
  provides:
  - `kotlin-api-version` in `libs` caps the standard library API that Kotlin code may use, and is applied to
    every Kotlin compilation. It must not exceed the oldest provided `kotlin`. The compiler, `kotlin`, may be
    newer.
  - Every other provided name must be a `libs` version no newer than the provided one.
- `verifyProvidedVersions`, part of the root `check`, reads every target, whichever target is selected, and
  fails when a version exceeds what a target provides, when a provided name is not a `libs` version, or when
  two versions cannot be compared because one is not purely numeric.
- To upgrade Kotlin or a provided library:
  1. Wait until every target's runtime provides the new version, and update `provided-versions` and the
     runtime requirement in that target's metadata.
  2. Raise the version in `libs`, and `kotlin-api-version` for a new Kotlin minor version.
  3. Run the full verification for every target.

## Example Builds

- A target may declare `example-modules` in its `targets.toml` entry. They are loaded only when
  `-PmahjongcraftExample=true` is passed. Missing or `false` keeps them out of the project graph;
  other values are rejected. The switch is not saved in `local.dev.properties`.
- Example modules use the existing conventions and read their versions from the version catalog.
  The `:example` parent and its platform-independent children follow the extension API version.
  Minecraft example modules follow the Minecraft mod version.
- All example code lives under `example/`. Platform-independent libraries are immediate children;
  platform adapters live under `example/platform/<platform>/`. Their Gradle paths are
  `:example:example-<library>` and `:example-<platform>_<module-path>`, respectively.
  For example, `example/platform/minecraft/v1.20.1/fabric` maps to
  `:example-minecraft_v1.20.1_fabric`. Loader projects stay at the same Gradle level as product
  loaders; for Loom-based targets, this lets them share plugin classes. The prefix keeps example
  artifact names distinct from product artifacts. Product project paths remain unchanged.
- Product modules never depend on examples. Example resources and classes belong only to the example
  mod. Its development runs use separate worlds and do not modify the product's run classpath.
- Keep metadata defaults unchanged for product modules. Examples set their own identity through the
  owning packaging convention instead of changing root metadata or copying compiler settings. For
  example, Minecraft adapters use `MinecraftModPackagingExtension`.
- Verify both example-enabled and default builds. Test the actual remapped JAR contents, not just
  compilation, and keep configuration cache enabled. See the
  [Minecraft example guide](../../example/platform/minecraft/README.md) for run commands.
- Keep example documentation actionable: describe what the example does and how to use it, and link to
  the public registration entry point and the focused tests.
- Documentation describes behavior and usage for its readers. It does not record verification
  progress, such as which checks passed, are pending or were run on which adapter.
- In shared guides, present version/loader-specific commands and paths as examples. An adapter's own
  guide can describe its implementation directly.

## Published Libraries

- A module that other projects can depend on applies the `mahjongcraft.published-library` convention, which
  publishes it for every Kotlin target under the group `com.doublemoon1119.mahjongcraft`. A module without the convention is
  not published.
- A new module is not published by default, because the public declarations of a published one have users. Publish a
  library when at least one of these holds:
  - Extension authors use it directly.
  - A published library depends on it.
  - A specific person or project outside this repository needs it now. "Somebody might use it later" does not count.
- A library can be published at any later time, but a version on Maven Central can never be removed. Splitting code into
  modules is about responsibilities and is not a reason to publish.
- To stop publishing a library, name its last published version in the changelog of its version line and in its README.
- A published library may depend only on other published libraries.
- Declare a dependency with `api` when its types appear in the module's public declarations, and with
  `implementation` otherwise. A user of the library cannot compile against a type that arrives through
  `implementation`. The exception is `mahjong-flow-server` in `mahjong-extension-api` and
  `mahjong-extension-testing`: only their platform API, such as `CoreExtensionRegistries`, exposes its types.
  Extension authors do not see the server's internals, and a platform declares `mahjong-flow-server` itself.
- `verifyPublishedLibraries` publishes the libraries into `build/published-libraries` and runs the tests of
  [`published-library-test`](../../published-library-test/README.md) against them, on every target. That
  project is a separate Gradle build that takes MahjongCraft only from that folder, so a missing dependency or
  target fails there:

  ```shell
  ./gradlew verifyPublishedLibraries --stacktrace "-PmahjongcraftTarget=core"
  ```

- The README and the published description of every library say what is kept compatible (see
  [What is protected](extensions-and-registries.md#what-is-protected)). A library that only hosting platforms use
  promises nothing and says so in the module's `description`; the others use the convention's default text.
- Every publication has a documentation JAR, which Maven Central requires. It holds a generated README that links to the
  module's folder and the versioning guide, and the licence. IDEs show the KDoc from the sources JAR.
- The convention sets up no remote repository and no signing; see [Releases](#releases).
- What a platform's mod offers to extensions is published separately, with the platform's version; for Minecraft, see
  [Published Minecraft API](platform/minecraft/build.md#published-minecraft-api).

## Releases

The workflow `Release` (`.github/workflows/release.yml`) releases every version line that is out of development and has
no Git tag yet: the libraries and a platform's API to Maven Central, and the files players install to GitHub Releases
and the stores their product uses. A version on Maven Central can never be changed or removed, so only the owner publishes
there, by hand in the Central Portal.

### Making a release

1. Review the public API that is new since the last release of each version line to release. Compare its reference
   signatures with that release's tag, for example `git diff flow/v0.4.1 -- "mahjong-flow/*.api"`. For every added
   declaration, check that extensions need it and that no other public declaration already covers it. Remove or change
   what does not hold up now: after the release that is a breaking change.
2. Prepare the release commit: remove `-SNAPSHOT` from the versions to release, and rename `## Unreleased` in their
   changelogs to the version and date, with a new empty `## Unreleased` above it (see
   [Changelogs](versioning.md#changelogs)). Run `updateTutorialVersions` to show the released versions in the
   [extension tutorial](../tutorial/README.md); it is also the way to update the tutorial after changing a dependency.
3. Every CI workflow must pass on that commit on `main`, in its first attempt with no job skipped. When jobs were
   repeated, or skipped because only Markdown changed, start the workflows by hand first. `CI (Minecraft normal speed)`
   never starts on its own: start it on `main` with every target and test. Also run it a few days before the release, so
   there is time to fix what it finds. The workflow `Release` checks all of this and stops otherwise.
4. Start `Release` by hand on `main`. The summary of the job `Compare and join` lists the files for players, what each
   contains and the release notes. Approve `Sign`, and then `Upload for validation`.
5. Compare the validated deployment in the Central Portal with the run's summary, which names the deployment, the hash of
   the ZIP and every library. Publish or drop it there.
6. After publishing, approve `Tag`. It waits until Maven Central has published the files and then creates the signed tags.
7. When the release has files for players, `GitHub Release` then waits together with one job for each store that the
   product names in its `stores.json`. One approval starts them all.

The run stays open while it waits for an approval, for up to 30 days, and no other release starts meanwhile. When a
deployment is dropped, cancel the run.

#### Fixing an older series

After `main` has moved to the next minor version, serious problems of the released series can still be fixed:

1. Create `release/<series>.x`, for example `release/0.4.x`, from the last commit on `main` before the breaking changes.
   That commit must contain this section, because the workflow files of the branch itself are used. Add the
   branch to the deployment branches of the environment `release` and protect it like `main`.
2. Fix the problem on `main` first and bring the fix to the branch. When `main` no longer has the code, fix only the
   branch.
3. Release from the branch with the steps above, using the branch wherever they say `main`. A push to the branch skips
   jobs it does not affect, so start every CI workflow by hand on the release commit.
4. Add the released version's sections to the changelogs on `main`.

The branch ends when the next minor version is released.

### How the files are checked

- `writeReleasePlan` lists what the versions on the commit release, and the workflow leaves out every version line whose
  tag exists. The run releases all the rest. It fails when nothing is left, and when a line without its tag is already on
  Maven Central: then the earlier release has to be finished first.
- For each target that produces something in the plan, two runners build the files without the build cache, and both
  results must be identical. `prepareLibraryBundle` publishes the files the plan assigns to that target into the build
  directory, leaves out the repository's index files and the checksums Maven Central does not need, and writes
  `files.sha256`, the hash of every file. It refuses files that are not exactly the planned ones, a `-SNAPSHOT` version, a
  dependency on one, and files that name the build folder. `collectCiArtifacts` builds the file for players.
- The files of all targets are joined and must be exactly the planned ones. Separate projects then test them:
  `verifyLibraryBundle` the libraries, and a task of each platform its API. They take the libraries this run does not
  release from Maven Central, as users will.
- Every file for players must name its version in its own metadata. Files of a platform that `player-release.main.kts`
  cannot check are refused. The release notes are the changelog section of the version, without empty subsections, and
  with links to the released commit; a platform can add to them. The summary shows every text before the approval.
- What a platform adds to these checks is described in its build guide; for Minecraft see
  [Releases](platform/minecraft/build.md#releases).
- The files for Maven Central are signed outside Gradle, so no build plugin or dependency runs next to the signing key. The
  signatures are checked with the public key from the keyserver, and the ZIP must hold exactly the approved files and one
  signature for each.
- Each later job takes the files by the hash of their list, and refuses any others.

### When a job fails

Repeat only the failed job; it checks what is already there and does the rest. The release scripts repeat their queries
themselves for about a minute when a service is busy, but never an upload or another request that changes something.

- `Upload for validation` keeps the deployment of an earlier attempt. When it says that the result of an upload is unknown,
  look for the named deployment in the Central Portal and drop it before repeating the job.
- When Maven Central refuses the files, drop the deployment and start a new run after fixing the cause.
- `Tag` accepts a tag that already exists on the released commit and fails when it is on another one.
- `GitHub Release` completes a draft that an earlier attempt left behind, and fails when what is published is not the
  approved file.
- The jobs of the stores are described in the guide of their platform; for Minecraft see
  [When a Store Job Fails](platform/minecraft/build.md#when-a-store-job-fails).
- GitHub repeats jobs for up to 30 days. After that, or when an approval expired, a new run leaves the version out because
  it has its tag. Publish the missing files by hand from the run's artifact `players`, which is kept for 90 days: it holds
  the JARs and the approved release notes: `notes.md` for GitHub, and `<file name>.md` for each file in the stores.

### Tags and GitHub Releases

- A version line's tag is `<line>/v<version>`, such as `logic/v0.4.0` or `minecraft-mod/v0.4.0`, where the line is its entry
  in `gradle/libs.versions.toml` without `-version`. Every released line gets one, on the commit it was released from.
  Later releases are compared with it (see [Release Checks](versioning.md#release-checks)), so a tag is never moved.
- GitHub Releases hold only files that players install themselves. A line that has none, such as a library, gets a tag but
  no GitHub Release.

### Settings

- `writeReleasePlan` writes what the current versions release to `build/release/plan.json`: for each version line its
  version, tag and folder, the Maven publications with the one target that produces each, and the targets
  that ship files for players. Versions ending in `-SNAPSHOT` and lines that publish nothing are listed under
  `skipped`. It does not look at what was released before. When a line is no longer a `-SNAPSHOT`, select every target
  that loads its modules, including the platform modules of built-in rules; the task fails otherwise, because the
  plan could miss something. When the task itself fails it leaves no plan behind; a build that fails before the task
  starts does not touch an earlier plan.
- Files for players are what players install themselves, on any platform, and always go to a GitHub Release. The stores
  are a choice of each product: `stores.json` in its folder, such as `platform/minecraft/stores.json`, gives the product's
  name and its project on each store it uses, which may be none, and what the stores need to know on that platform.
  A platform's part of `player-release.main.kts`, which names the stores it knows, and the script that publishes to them
  are in `.github/scripts/platform/<platform>/`. Each store has a job of its own in the workflow.
- The jobs that sign, upload, tag and publish use the GitHub environment `release`, need the owner's approval each time and
  run no Gradle build. The environment holds the secrets `SIGNING_KEY`, `SIGNING_KEY_PASSWORD`, `MAVEN_CENTRAL_USERNAME`,
  `MAVEN_CENTRAL_PASSWORD`, `MODRINTH_TOKEN` and `CURSEFORGE_TOKEN`.
- `SIGNING_KEY` signs the files on Maven Central and the tags. It is a key for releases only, not the owner's personal key.
  Its user names the tagger; GitHub shows the tags as verified when that address and the public key belong to the same
  GitHub account.
- The actions of this workflow, and of the composite actions it uses, are pinned to a commit with the version in a comment.
  To update one, change both.
- The steps after the builds are the scripts `library-bundle.main.kts`, `release-tags.main.kts` and
  `player-release.main.kts` in `.github/scripts/`, and the store scripts of the platforms. Each has a self-test beside it,
  `<name>-test.main.kts`, which uses a throwaway key and a local server.
- To try the preparation with a version in development, for example in CI, pass
  `"-PmahjongcraftAllowSnapshotBundle=true"`.

## Test Coverage

- `-PmahjongcraftCoverage=true` measures test coverage with [Kover](https://github.com/Kotlin/kotlinx-kover). Without
  it Kover is not applied at all: it attaches an agent to every test task, which makes tests about a quarter slower.
- `-PmahjongcraftCoverage=target` measures only the modules of the selected target and leaves the core modules out of
  the report. CI uses it, so the coverage of the core modules is in the report of the `core` target.
- With `true`, every Kotlin module applies Kover except the test support modules under `testing/`, and the root
  merges them. The root report covers the selected targets:

  ```shell
  ./gradlew :koverHtmlReport :koverXmlReport "-PmahjongcraftCoverage=true" "-PmahjongcraftTarget=<target>"
  ```

  The reports are written to `build/reports/kover/html/index.html` and `build/reports/kover/report.xml`. Use the
  root task paths: a bare `koverHtmlReport` also writes a report for every module.
- Coverage is measured on the JVM; tests run on other platforms, such as wasmJs, are not measured.
- The root report leaves out debug code: every class in a package with a `debug` segment, which is where the
  debug modules keep their code. Their tests still run with coverage, so released code they reach still counts.
  Example code stays in the report under `com.doublemoon1119.mahjongcraft.example`.
- It also leaves out the database code SQLDelight generates from the `.sq` files: generated code nobody calls is not a
  missing test.
- In-game runs are measured too when they run in the same Gradle invocation as the root report. With the switch,
  every in-game run task carries the same agent, writes its record to `build/kover/runs/<task>.ic` when the game
  exits, and the root report merges it with the unit tests. A report built without the run leaves out the record
  an earlier run left behind. This shows released code that not even the in-game tests reach. Without the switch, and in
  CI, in-game runs carry no agent.
- How to include a platform's in-game runs and read the results of its modules is described in its build guide; for
  Minecraft see
  [Test Coverage](platform/minecraft/build.md#test-coverage).
- There is no coverage threshold.

## Opt-In Measurements

Some JVM tests measure rather than check, and run only when a `MAHJONGCRAFT_*` environment variable asks for
them. Without the variable the test returns at once, so the normal build plays no extra matches. The variables
are inputs of every test task: a new value runs the test again, and `--rerun` repeats a run with the same value.
Both measurements are in `:mahjong-flow:mahjong-flow-server` and run with the `core` target:

- `MAHJONGCRAFT_SIMULATION_MATCHES` plays that many AI matches in `MatchSimulationStatisticsTest` and reports win,
  deal-in and placement statistics per strategy. The test's KDoc lists its other variables.
- `MAHJONGCRAFT_REPLAY_MEASUREMENT_BATCHES` plays that many batches of East-only and East-South matches in
  `CompactReplayCapacityTest`, from 1 to 25, and logs the size distribution of their replays for each length.
  Run it with `--info` to see the log.

```shell
MAHJONGCRAFT_REPLAY_MEASUREMENT_BATCHES=5 ./gradlew -PmahjongcraftTarget=core \
  :mahjong-flow:mahjong-flow-server:jvmTest --tests "*CompactReplayCapacityTest*" --info
```

## Continuous Integration

- CI is split by platform: `.github/workflows/ci-core.yml` verifies the built-in `core` target, and each
  platform has its own `ci-<platform>.yml`, such as `ci-minecraft.yml`. A platform's workflow may name its
  platform, pass that platform's build properties and add steps only that platform needs. A platform can add
  further workflows for checks kept apart from the verification, such as `ci-minecraft-client.yml`. A
  platform's workflow verifies the targets of one release train. A new target of an existing train is
  verified without editing these workflows; a new train, on a new or an existing platform, needs its own
  workflow, or no CI run verifies it.
- `ci-minecraft-normal-speed.yml` only runs when started manually, and lists the targets it offers (see
  [Tests at Normal Speed](platform/minecraft/build.md#tests-at-normal-speed)). Every other CI workflow runs on every push and
  pull request, whatever the branch, and can be started manually. Branches that predate a workflow do not contain it, so
  pushing them does not run it. A newer push to the same branch or pull request cancels that workflow's run in progress.
- Every workflow that runs on pushes starts with a `Detect changes` job and ends with a `<workflow name> result` job,
  such as `CI (core) result`:
  - `Detect changes` compares a push with the latest commit of the branch the same workflow passed on, and a pull
    request with where it branched off its base. The changes of a run that failed or was cancelled therefore count until a
    later run passes. When every changed file is Markdown that no build or test reads, and was modified or
    added, the workflow skips every other job except the repository checks of `CI (core)`. A deleted or renamed file,
    Markdown under `src/`, a tutorial page, whose code is compiled and tested, `platform/minecraft/data-packs.md`, whose
    IDs a test compares, any other file, a manual run, or a push it cannot compare, such as the first push of a new
    branch, needs verification. The rules and their test are in `.github/actions/detect-changes/`.
  - A workflow also passes the job its scope: `core`, or the name of its platform's folder under `platform/`. A branch or
    pull request skips the verification of the scopes it cannot affect, compared with where it branched off the default
    branch, or the pull request's base, so every commit of the branch counts. The default branch, tags and manual runs
    leave out no scope.
    - A file under `platform/<name>/`, `mahjong-rules/<rule>/platform/<name>/` or `example/platform/<name>/` affects
      that platform only. Every other file is shared and affects every scope, except the Markdown above.
    - `CI (core)` skips `Verify` and `Wasm tests` when only platforms changed; its other jobs still run. A platform's
      workflow skips all its jobs when only other platforms changed.
    - A new platform needs no new rule, only its name as the scope in its workflows. `verifyModuleDependencies` fails when
      a module depends on another platform's module, which would make skipping unsafe.
  - A build script that packages Markdown from outside `src/` must also exclude those files in
    `detect-changes.sh`, or a change to them alone would skip CI.
  - The result job always runs. It passes when every job passed or was skipped, and fails when any failed or
    was cancelled, or when a verification the change needs did not run. A required status check should name the result jobs: a workflow skipped by path filters
    leaves its checks pending, and the per-target job names change with the targets.
- The steps the workflows share are composite actions under `.github/actions/`:
  - `list-targets` runs `./gradlew writeCiTargetMatrix "-PciReleaseTrain=<train>"`, which writes
    `build/ci/target-matrix.json`: the train's targets from the `targets.toml` files, or the built-in
    `core` target for `core`, each with the JDKs it declares and whether it has example modules. Without a
    train it lists every target.
  - `write-release-plan` loads every target and runs `writeReleasePlan`, for a release and for the check in
    `CI (core)` that a plan can be made.
  - `setup-target` installs the JDKs the target declares, its `java-toolchain` and any
    `additional-java-toolchains`, then JDK 25 to run Gradle, and sets up Gradle. Gradle finds the target's
    JDKs through `org.gradle.java.installations.fromEnv`; toolchain downloads are disabled, so a missing JDK
    fails the job.
  - `setup-gradle` sets up Gradle for every job that runs it, including `list-targets`, `setup-target` and the
    core jobs.
    Only the verification jobs save the Gradle cache, through the `save-cache` input, and only on the default
    branch, whose caches every other branch and pull request can restore. Such a run starts without a cache:
    a job whose own cache is gone restores that of another job, and saving it again would make the caches grow
    with every run. Every other job and branch restores the cache and saves nothing. GitHub keeps 10 GB of
    caches for a repository by default and drops the ones unused for longest, so when every job saves its
    own, the next run finds none of the large ones left. Check the total under the repository's Actions
    caches before letting another job save.

    The cache is named after the target given to `setup-target`. A job that builds or runs one target passes it,
    so it restores the cache its own target's verification saved. Without a target, or while that target has no
    cache yet, a job restores the newest cache of any verification, which may lack most of what the target compiled.

    `CI cache cleanup` deletes the caches that newer ones have replaced once the workflows of a push to the
    default branch have finished, and does nothing while another workflow runs. It reads the caches in use from
    the logs of the jobs whose names start with `Verify (`, so give that name to a job that saves the cache and
    list its workflow in `ci-cache-cleanup.yml`. Start it by hand to see the list without deleting anything.

    Maven Central rate-limits busy CI runners (HTTP 429), and GitHub-hosted runners share their
    addresses with other jobs, so CI downloads from Google's mirror of Maven Central first:
    - The init script `maven-central-mirror.init.gradle.kts` is copied into the Gradle user home's `init.d`. In
      every repository list that holds Maven Central or the Gradle Plugin Portal, which forwards what it does not
      host to Maven Central, the mirror takes the place of the first of them, and the Plugin Portal and then Maven
      Central move to the end. Repositories added earlier, such as Loom's Mojang repository, keep their priority,
      and Maven Central itself stays as the last fallback for modules the mirror does not have yet, such as a
      release from the last day.
      Local builds do not use the mirror.
    - `verifyReleasedLibraries` sends its own requests, which the init script does not reach. It asks Maven Central
      first and takes a file from the same mirror when Maven Central is busy, also in local builds. Only Maven
      Central decides that a file does not exist, so the check waits about three minutes for its answer. It asks for
      the POM of a library first, and for nothing else when the library is not released yet.
    - Gradle's retries for dependency downloads go up to six attempts starting at two seconds, about a minute
      in all. The settings go into the Gradle user home's `gradle.properties`, because the daemon downloads
      dependencies and `GRADLE_OPTS` only reaches the client.
  - `verify-target` verifies the modules of one target with [test coverage](#test-coverage) measured, with any
    further arguments the platform's workflow passes:

    ```shell
    ./gradlew verifyTargetModules collectCiArtifacts :koverXmlReport :koverHtmlReport --continue --stacktrace "-PmahjongcraftTarget=<target>" "-PmahjongcraftCoverage=target"
    ```

    `verifyTargetModules` runs `build` and `detektAll` for the target's own modules and its examples, and the
    root's `build`. The core modules are only compiled as far as those need them: their tests and checks are the
    same for every target, so `CI (core)` runs them once. With the `core` target it covers every module. A commit
    is verified only when `CI (core)` and the platform's workflow both pass.

    The tests run once, with coverage measured. A failed run uploads its test and detekt reports. A passing run
    uploads the coverage report as `coverage-<target>` and the files `collectCiArtifacts` gathered into
    `build/ci/artifacts/`; a target without distributable files, such as `core`, uploads only the coverage
    report. Each platform's build convention decides what is distributable. All uploads are kept for seven days
    and are not releases.
- `CI (core)` also has jobs that do not depend on a target, among them:
  - `Repository checks` runs `verifyMarkdownLinks`, `verifyTutorialVersions`, `verifyModuleReadmes` and the checks of
    the language files, among others, with the `core` target on every change, a change to Markdown alone included, since that is the change most
    likely to break a link. The checks read files only, so the job installs no target JDK.
  - `Build logic` runs `./gradlew -p build-logic build`, which builds and tests the included build and its
    detekt rules. The root build only compiles them. A change to Markdown alone skips it.
  - `CI scripts` runs the self-tests of the scripts in `.github/scripts/`, several at a time; add a new self-test to
    the list in that job. Scripts and composite actions that only serve one platform are in
    `.github/scripts/platform/<platform>/` and `.github/actions/platform/<platform>/`. The self-tests
    read nothing outside `.github/`, so a branch or pull request that does not differ from the default branch there skips
    them. On the default branch they always run, which also shows when a new runner image breaks a script.
- Each target is verified in its own job. CI sets the `CI` environment variable, so modules that start Koin
  recheck their whole dependency graph on every build, as `-PmahjongcraftKoinStrictSafety=true` does locally.
  The check compiles these modules again each time and keeps the result out of the build cache. A job that only
  runs what the verification already checks turns it off with `-PmahjongcraftKoinStrictSafety=false`.
- The `core` target runs the core modules' tests in every environment they support, so its verification grows with
  each environment. In `CI (core)` the `Wasm tests` job runs the wasmJs tests beside the verification, which leaves
  out only them with `-x`. A new environment runs in the verification until it gets a job of its own; that job and
  the `-x` arguments always change together, or its tests run twice or not at all.
- What a platform's workflow adds is described in that platform's build guide; for Minecraft see
  [Continuous Integration](platform/minecraft/build.md#continuous-integration).
