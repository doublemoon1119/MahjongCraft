# Build Logic

## Purpose

`build-logic` is an included Gradle build containing MahjongCraft convention and platform-target plugins.

The `detekt-rules` subproject provides MahjongCraft's own detekt rules. It is loaded only through
`detektPlugins`, not through a game module's runtime dependencies. Run `./gradlew -p build-logic build`
to test the rules and convention integration. The project-wide `detektAll` task checks multiline KDoc
opening lines, spacing before block tags and named arguments in calls that span several lines; `build`
does not run detekt and the rules do not auto-format.

The root settings include this build for plugin resolution and dependency substitution,
so `detektPlugins` can use the local rules JAR without publishing it.
This is a separate Gradle build, not a game module in the selected platform target.

The rules subproject applies the standard Kotlin JVM plugin already on the build classpath and uses
the included build's group and version. It does not select a separate JDK or apply the product
conventions that depend on `detekt-rules` itself.

## Responsibilities

- Configure shared Kotlin Multiplatform and JVM compilation policies.
- Apply ktlint and detekt to every Kotlin project, with detekt reading the shared rule file
  [`config/detekt/detekt.yml`](../config/detekt/detekt.yml) and a manual `detektAll` task that runs
  its type-resolved analysis outside `check`.
- Configure Minecraft version mod and loader projects.
- Provide the opt-in `mahjongcraft.public-api-abi` convention for Kotlin's built-in public API signature checks.
  Each module lists the exact packages or types it promises to keep stable; the convention does not make every
  public class in the repository a compatibility guarantee. The convention also adds
  `verifyPublicApiReferences` to `check`, and Kotlin modules under `example/` and `mahjong-rules/` get
  `verifyPublicApiUsage`; see
  [Public API Compatibility](../docs/contributing/extensions-and-registries.md#checking-a-change).
- Parse and validate the platform target catalog.
- Select core-only or platform-specific project graphs.
- Load declared example modules only with the explicit `mahjongcraftExample=true` switch.
- Keep loader metadata configurable without changing the default product identity or archive name.
- Provide target-management and repository-verification plugins with separate responsibilities.

`verifyDuplicateCode` is a repository check outside `check`: it runs PMD's copy-paste detector on the
production Kotlin source sets of every loaded project, the ones Kotlin compiles into each target's `main`
compilation, and compares the result with `config/duplicate-code/allowed.txt`. PMD loads in an isolated
classloader through the Gradle worker API, so its dependencies stay off the build-logic classpath.

Repository checks include README presence, Markdown links, the versions in the tutorial, release-train version policy, versions that
platform runtimes provide, the JSON format boundary, sorted and used Minecraft language keys, and
forbidden temporary-document references in source.
`verifyModuleReadmes` checks that required files exist with the exact name, and `verifyMarkdownLinks` that
relative links reach an existing file and heading. The link check reads every `.md` file in the working
tree, tracked or not, except build output, run directories and `docs/temp`. Neither validates prose or
commands.

The tutorial pages under `docs/tutorial` show real versions, so readers can copy the code. `verifyTutorialVersions`
compares them with the version catalogs, and `updateTutorialVersions` writes the versions of the catalogs into the
pages. MahjongCraft's own versions stay at the last release while the catalog has a `-SNAPSHOT` version.
`TutorialVersions.kt` lists the places of the platform-independent libraries, and each platform adds those of its own
chapter. The check also fails for a plugin or dependency that is not listed.

Checks and publishing steps that only one platform needs live in the `platform.<platform>` package, and its own plugin or
the root build script registers them, for example `mahjongcraft.minecraft-repository-verification` for the Minecraft
language files.

## Boundaries

Build logic configures projects but does not contain runtime MahjongCraft code.
Formal targets are declared in `gradle/platform/<platform>/<version>/targets.toml` files
(see [`gradle/`](../gradle/README.md)),
not inferred by scanning directories.

## Dependencies

The included build uses Gradle APIs, the Kotlin Gradle plugin, ktlint, detekt, Kover, KToml,
Kotlin Serialization, ASM, which reads class files for the public API reference checks, and PMD, which
finds duplicate code. Its serialization compiler follows Gradle's embedded Kotlin version.

## Testing

Gradle TestKit covers catalog validation, target selection and precedence, selecting several targets,
optional example modules, loader metadata isolation, local target management, repository verification,
public API ABI filtering and failure detection for JVM and KMP modules, and the public API reference and
example usage checks. Run the included build's tests with
`./gradlew -p build-logic test`, in addition to the project-wide checks documented in
[CONTRIBUTING.md](../CONTRIBUTING.md). CI runs `./gradlew -p build-logic build` in its `Build logic` job.

Run included-build commands from the repository root.
The `build` command above also builds and tests the custom-rule subproject.
A product-target build consumes these plugins, but does not replace the included build's own TestKit
and rule tests.
