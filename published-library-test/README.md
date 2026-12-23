# Published Library Tests

A separate Gradle build that uses the published libraries the way another project would. It takes MahjongCraft
only from `build/published-libraries` in the repository root, never from the source modules, so it fails when a
library is missing, misses a target, or does not pass on a dependency its users need.

Run it from the repository root; the task publishes the libraries first:

```shell
./gradlew verifyPublishedLibraries --stacktrace "-PmahjongcraftTarget=core"
```

Before a release, check the files that will be uploaded instead of freshly published ones. Unpack the bundle and
pass its folder; nothing is published or changed:

```shell
./gradlew verifyLibraryBundle --stacktrace "-PmahjongcraftTarget=core" "-PmahjongcraftLibraryBundle=<folder>"
```

A release can hold only some of the libraries. Pass its plan with `-PmahjongcraftReleasePlan=<file>`, and the
others come from Maven Central. Projects that use a library whose version is still in development are skipped then,
because that version is in neither place.

Each project declares only the libraries it uses directly:

- `all`: resolves every published library for every target, all at once and each one alone, and checks that this
  build tests every target the libraries are published for. It lists the libraries that are meant to be
  published, because a release on Maven Central cannot be withdrawn: publishing one more or one less fails until
  the list changes. A release with a plan may hold fewer. The POM files must name the same dependencies, with the same scopes and for the same target,
  as Gradle's module files.
- `extension`: registers a rule and plays a match through the real server flow.
- `baseline`: compiles the example rule of the last compatible release against that release and runs its tests with the
  current libraries, as an extension that was not updated would. It is left out while there is no such release.
- `example`: compiles the [example rule](../example/README.md) and runs its test that uses only public APIs.
  The main build compiles the same files against the source modules.
- `tutorial`: compiles the files shown on the pages of the [extension tutorial](../docs/tutorial/README.md) and runs
  their tests. The pages for a platform are checked with that platform's API. The versions in the Gradle files on the
  pages are not checked; change them when a new version is released.
- `client`: uses the client flow types.
- `platform`: sets up the extension registries the way a platform does, with the platform API.
- `storage`: writes a match record into a database file and reads it back.
- `maven`: runs the tests of `client`, `extension` and `storage` with the `-jvm` libraries and only their POM
  files, the way Maven and other tools that do not read Gradle's metadata resolve them.

The API for Minecraft mods is checked by a build of its own, so that checking the libraries never needs
Minecraft; see [Published Minecraft API Test](platform/minecraft/README.md).

When the libraries get a new target, add it to `build.gradle.kts` in this folder, add the parts of the
`storage` tests that depend on the platform, and list the platform under
[Requirements](../docs/contributing/versioning.md#requirements).
