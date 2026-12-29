# Versions and Compatibility

This guide covers how version numbers change, what each kind of change promises to extensions and players,
and how changes are recorded. What counts as protected API is decided in
[Public API Compatibility](extensions-and-registries.md#public-api-compatibility); stored and network formats
follow [Persistence](persistence.md#format-contracts).

## Version Lines

Each version line has its own version in `gradle/libs.versions.toml`, its own `CHANGELOG.md` and its own
releases. A release may publish only some of the lines.

| Line | Version entry | Modules |
| --- | --- | --- |
| Logic | `logic-version` | `mahjong-logic/` |
| AI | `ai-version` | `mahjong-ai/` |
| Flow | `flow-version` | `mahjong-flow/` |
| Formats | `format-version` | `mahjong-format/` |
| Extension API | `extension-api-version` | `mahjong-extension/` |
| Built-in rules | `rules-version` | `mahjong-rules/` |
| Storage | `storage-version` | `mahjong-storage/` |
| Minecraft mod | `minecraft-mod-version` | Modules under `platform/` and `example/platform/` that its targets list |

Libraries are platform independent. Each platform product, such as the Minecraft mod, has its own version
line and ships a distribution that bundles the libraries for its players. Its platform targets declare the
line as their `release-train`, so a second product under the same platform folder can have its own; see
[Build](build.md#version-catalogs-and-targets). `verifyProjectVersionPolicy` checks that every module takes
the version of its line.

## Version Numbers

- Releases use semantic versions: `MAJOR.MINOR.PATCH`. Build information, such as a platform target or a
  commit, is added after `+` and never decides ordering or compatibility.
- While the major version is `0`, the minor version acts as the major one:
  - bug fixes and compatible additions raise the patch version, for example `0.4.0` to `0.4.1`;
  - any breaking change, such as removing, renaming or changing a parameter, or changing a documented
    behaviour, raises the minor version, for example `0.4.x` to `0.5.0`;
  - the promise: an extension built against `0.4.0` runs on every `0.4.x` release.
- From `1.0.0` on, standard semantic versioning applies.
- Pre-releases for players use `-beta.N`, for example `0.5.0-beta.1`, numbered upwards. Automatically built
  development versions use `-alpha.<date>.<number>`, for example `0.4.1-alpha.20261214.1+a1b2c3d`. Both sort
  before the release in semantic version and Maven ordering.
- Between releases a line stays at its released version until it first changes; the change moves it to the
  next `-SNAPSHOT`. Anything that changes the built artifact counts, including shared build settings and
  dependency versions.

## What Counts as Compatible

Compatibility is judged by what each platform distribution actually bundles, because that is all an extension
sees at run time. A distribution raises its minor version whenever it adopts an incompatible library version or
breaks one of its own run-time contracts, and a line that depends on a library with an incompatible change
considers raising its own minor version too.

An addition is compatible only when existing extensions keep compiling and running:

- Do not add abstract members to interfaces that extensions implement; old implementations would fail with
  `AbstractMethodError`. Add an optional capability or a new versioned interface. A default method that bridges
  the gap must be tested with an existing implementation compiled with the real compiler settings.
- Keep released sealed hierarchies and enums that extensions may match exhaustively closed; a new subtype or
  value makes an old exhaustive `when` throw `NoWhenBranchMatchedException`. Add a new type or API version
  instead, and design types that need to grow as open types from the start.

Changes that the reference signatures do not show still break source or behaviour, and are breaking changes:

- changing or removing a default argument value;
- renaming a parameter, which breaks calls with named arguments;
- removing a `@PublishedApi` declaration that a public `inline` function inlines into callers;
- reordering properties of the same type in a data class, which changes destructuring;
- changing a documented event or registration contract, for example whether an event fires before or after the
  state is committed. Test such contracts through the real host flow.

## Release Checks

CI checks these rules on every change:

- `verifyReleasePolicy` compares the version of each line with its changelog. A released version needs a dated section
  and no entries under `## Unreleased`; a version in development must be newer than every released one.
- The same task compares the reference signatures with those of the last release the version promises to be
  compatible with, read from that release's Git tag. A change that extensions cannot notice, such as a new abstract
  member of an interface only MahjongCraft implements or a new parent without abstract members, goes into
  `config/api-compatibility/accepted.txt` with a reason. The signature files cannot tell everything apart, such as an
  interface of the Minecraft API that became sealed; the lists above still need review.
- `verifyReleasedSaves` fails when a sample save of a released version changed and the old one was not kept, see
  [Saves from Released Versions](persistence.md#saves-from-released-versions).
- `verifyPendingRemovals` fails when a version line reaches the version in which its compatibility code should be
  removed, see [Temporary Compatibility Code](#temporary-compatibility-code).
- `verifyReleasedLibraries` builds the libraries that are still at a released version and compares them with the
  files on Maven Central. If they differ, the line moves to the next `-SNAPSHOT`. A line also moves when a library it
  depends on does, because its published files name that version.
- `verifyPublishedLibraries` compiles the example extension of the last compatible release against that release and
  runs it, without compiling it again, with the current libraries.

`verifyReleasePolicy`, `verifyReleasedSaves` and `verifyPublishedLibraries` need the release tags; run
`git fetch --tags` when one is missing. A line that is only bundled with the platform distributions, such as the built-in rules, has no tags and no
reference signatures, so `verifyReleasePolicy` checks only its version and changelog.

## Versioned API Packages

Subsystems live in versioned packages such as `api.tile.v0` (see
[Public API Compatibility](extensions-and-registries.md#public-api-compatibility)).

- A released `vN` only receives compatible additions, compatible bug fixes and `@Deprecated` annotations. It is
  not changed or removed, except by the removal rule below.
- A redesign adds `vN+1` beside `vN`, which is a compatible addition, and marks `vN` `@Deprecated` at warning
  level. `ERROR` or `HIDDEN` would break source compatibility.
- Removing a released declaration or a whole `vN` is a breaking change. It is deprecated first:
  - While at `0.x`, at least one release, not a beta, has to ship it as deprecated. The next minor version may remove
    it, however short the time between them.
  - From `1.0`, only a major version may remove it, at least three months after the deprecation start date. That date
    is the release date of the first platform distribution release that ships both the deprecated and the replacement
    API; a library beta does not start it.
- Record each deprecation in the changelog: the deprecated symbols, the replacement or what to do when there is none,
  the release the deprecation started in, and the earliest version that may remove it. From `1.0`, also give both dates.
  Extensions that treat warnings as errors still have to migrate or suppress the warning.

## Temporary Compatibility Code

Code that only keeps older extensions or data working until a later version is marked with `@RemoveIn`, which holds
that version and, in English, what to do then:

```kotlin
@RemoveIn("0.5.0", "Reject such profiles at registration.")
```

- Keep the compatibility code in its own declarations and mark each one that will be removed or rewritten. Its
  callers need no mark. Write both arguments in this order as plain strings; the check reads the source files.
- Record the deprecation in the changelog, and log a warning when extension authors need to act.
- `verifyPendingRemovals` lists the marks and passes until the version line reaches the version, `-SNAPSHOT`
  included. Then it fails until the code is removed. The removal is a breaking change in the changelog.
- To keep the code longer, change the version of the mark, the warning and the changelog together.
- `@RemoveIn` is a reminder for MahjongCraft itself. A deprecated public API is marked `@Deprecated` for extension
  authors, and may carry both. The check does not know the
  [removal rule](#versioned-api-packages); check by hand that the deprecation was released, and from `1.0` that the
  three months have passed.
- The annotation is in `mahjong-logic`, so that every version line can use it. It is not part of the public API.

## Stored Data and Network

- Saves: the supported upgrade paths are written down and tested with old data, including upgrades of the
  platform itself. Data written by a newer version is refused, as described in [Persistence](persistence.md).
- Network: when a platform connects a client to a server, both must run the same version of the platform
  distribution, compared without the build information after `+`, and a different version is refused when the
  player connects. Each platform documents how it checks this.

## Changelogs

- Each version line keeps `CHANGELOG.md` in its folder. The release reads the section of the released version
  from it for Modrinth, CurseForge and GitHub Releases. Do not write the versions of other mods it was tested with there;
  the release adds them, see [Tested Mods](minecraft-build.md#tested-mods).
- Libraries are written in English, for developers. Platform distributions are written in English and
  Traditional Chinese, for players: every version section has the complete English text first, then the complete
  Traditional Chinese text with the same subsections, order and number of entries. The Chinese headings are
  `### 不相容改動`, `### 已棄用`, `### 新增`, `### 變更` and `### 修正`.
- New entries go under `## Unreleased`. A release renames that heading to the version and date, for example
  `## 0.4.1 - 2027-01-15`, and starts a new empty `## Unreleased`.
- Every version section has these subsections, in this order, and keeps the first two even when empty:
  - `### Breaking changes`: every breaking change, with the affected API or target and how to migrate. This
    includes source, behaviour, save and network breaks, not only what the reference signatures show. A
    platform distribution also lists player-visible breaks it inherits from the libraries it bundles.
  - `### Deprecated`: every deprecation, recorded as described above.
  - `### Added`, `### Changed`, `### Fixed`: as needed.
- Entries compare with the last released version, and tell only what somebody who used that version notices.
  Something added and changed again since then is one entry with the final result; a fix for something that was never
  released is not an entry.
- Record a change in the same commit as the change itself.
- The first release of a version line, or of a full rewrite, does not list changes. Its section describes what the
  version offers, and the breaks from an earlier generation if there was one. It is written while preparing that
  release, so changes before it add no entries.

## Depending on MahjongCraft

The libraries are on Maven Central, in the group `com.doublemoon1119.mahjongcraft`. In a Kotlin
Multiplatform or Kotlin JVM project built with Gradle:

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    // Kotlin Multiplatform: inside commonMain.dependencies { } and commonTest.dependencies { }
    implementation("com.doublemoon1119.mahjongcraft:mahjong-extension-api:<version>")
    testImplementation("com.doublemoon1119.mahjongcraft:mahjong-extension-testing:<version>")
}
```

Tools that do not read Gradle's metadata, such as Maven, use the JVM libraries, whose names end in `-jvm`, for
example `mahjong-extension-api-jvm`. Each version line has its own version number; a library brings the versions of
the other MahjongCraft libraries it was released with.

### Requirements

The libraries support the platforms below. A library that supports fewer says so in its README.

- JVM: Java 17 or later.
- Kotlin/Wasm (`wasmJs`): Node.js. `mahjong-storage-history-sqlite` needs the versions listed in
  [its guide](../../mahjong-storage/history/sqlite/README.md#connections).
- Kotlin: the version MahjongCraft is built with, `kotlin` in `gradle/libs.versions.toml`, or a later one. This is the
  only version the libraries are tested with. The Kotlin compiler does not promise that an older one can read them.

### Standalone Projects

A project that runs without a MahjongCraft platform, such as a server or a tool, bundles the libraries like any
other dependency and chooses their versions itself.

### Extensions

Third-party extensions run inside a platform distribution, such as the Minecraft mod. They compile against the
libraries, but depend at run time on the distribution the player installed and never bundle MahjongCraft
libraries themselves, so only one copy of each library is loaded. In Gradle, use `compileOnly` instead of
`implementation`, and add the library to the tests separately.

- The lower bound is the first distribution version that contains every API the extension uses. Building
  against `extension-api:0.4.1` and running on a distribution that still bundles `0.4.0` fails with
  `NoSuchMethodError`. Each distribution release lists the library versions it bundles for each target.
- The upper bound excludes the next minor series (from `1.0.0` on, the next major series), including its
  pre-releases. Each platform below shows how to write it.

## Platforms

Rules that only apply to one platform.

### Minecraft

- `mod.api` signatures contain Minecraft types such as `Entity` and `ServerLevel`, so compatibility is judged per
  Minecraft target. Each target keeps its own promise; a new target does not affect existing ones. When
  Minecraft itself breaks an existing target's API, the mod's breaking-change rule applies.
- Mods that extend MahjongCraft compile against `mahjong-extension-api` and one of the Minecraft API files, which have
  the mod's version. All of them are `compileOnly`; the installed mod provides the classes, and other libraries the mod
  bundles, such as kotlinx.serialization, are `compileOnly` as well:
  - `mahjong-minecraft-api`: the same for every Minecraft version, without Minecraft classes. Tools that do not read
    Gradle's metadata use `mahjong-minecraft-api-jvm`.
  - `mahjong-minecraft-v<version>-api`, for example `mahjong-minecraft-v1.21.1-api`: what uses Minecraft classes, for
    every loader of that Minecraft version. It brings `mahjong-minecraft-api`.

  ```kotlin
  dependencies {
      compileOnly("com.doublemoon1119.mahjongcraft:mahjong-minecraft-v1.21.1-api:<mod version>")
      compileOnly("com.doublemoon1119.mahjongcraft:mahjong-extension-api:<version>")
  }
  ```

  The version-specific file has only a compile variant, so with `implementation` Gradle fails when it resolves the runtime
  classpath. It uses Mojang's names: with
  Fabric Loom, set `mappings(loom.officialMojangMappings())` and use `compileOnly`, not `modCompileOnly`. Minecraft and
  the loader come from the project's own loader plugin. The [Minecraft example](../../example/platform/minecraft/README.md)
  is compiled against exactly these files.
- Connection check: on Fabric the mod compares the versions during login; on Forge and NeoForge the channel
  protocol version is the mod version and the loader refuses the connection. A client or server without the mod
  is not refused by this check.
- Dependency ranges in the extension mod's metadata:
  - Fabric (`fabric.mod.json`): `"~0.4.0"`, which means `>=0.4.0 <0.5.0-`. Do not write `">=0.4.0 <0.5.0"`; it
    accepts `0.5.0-beta.1`.
  - Forge and NeoForge (`mods.toml`, `neoforge.mods.toml`): `"[0.4.0,0.5.0-alpha)"`. `alpha` is the lowest
    pre-release label in Maven ordering, so the range excludes every pre-release of `0.5.0`; `[0.4.0,0.5.0)`
    would accept `0.5.0-beta.1`.
  - Both ranges still accept pre-releases of later patch versions, such as `0.4.1-beta.1`.
  - `-SNAPSHOT` builds are for local development and are never given to players. On Forge and NeoForge a
    range that starts at `0.4.0` also accepts a local `0.4.0-SNAPSHOT` build, because Maven ordering reads
    `SNAPSHOT+` as an unknown label and sorts it after the release.
- Declare the Minecraft versions the extension supports separately.
- When the installed version is outside the range, the loader refuses to start the game and names the
  version that is needed.
- The example extension declares its range with `MahjongCraftDependencyRange` from the build logic, and its
  packaging tests check the range with each loader's own version comparison.
