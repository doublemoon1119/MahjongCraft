# Published Library Tests

A separate Gradle build that uses the published libraries the way another project would. It takes MahjongCraft
only from `build/published-libraries` in the repository root, never from the source modules, so it fails when a
library is missing, misses a target, or does not pass on a dependency its users need.

Run it from the repository root; the task publishes the libraries first:

```shell
./gradlew verifyPublishedLibraries --stacktrace "-PmahjongcraftTarget=core"
```

Each project declares only the libraries it uses directly:

- `all`: resolves every published library for every target, and checks that this build tests every target the
  libraries are published for. The main build passes the list of libraries, so a library that was not published
  fails, and a new one needs no entry here. It depends on all of them at once, so a dependency that one library
  leaves out on another shows only in the other projects, for the parts they use.
- `extension`: registers a rule and plays a match through the real server flow.
- `example`: compiles the [example rule](../example/README.md) and runs its test that uses only public APIs.
  The main build compiles the same files against the source modules.
- `client`: uses the client flow types.
- `platform`: sets up the extension registries the way a platform does, with the platform API.
- `storage`: writes a match record into a database file and reads it back.

When the libraries get a new target, add it to `build.gradle.kts` in this folder, and add the parts of the
`storage` tests that depend on the platform.
