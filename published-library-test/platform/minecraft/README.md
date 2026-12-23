# Published Minecraft API Test

A separate Gradle build that uses the published Minecraft API the way another mod would. It takes MahjongCraft
only from `build/published-minecraft-api` in the repository root, never from the source modules.

Run it from the repository root; the task publishes the files first and checks only the selected targets:

```shell
./gradlew verifyPublishedMinecraftApi --stacktrace "-PmahjongcraftTarget=minecraft-v1.21.1-fabric"
```

Before a release, `verifyMinecraftApiBundle` checks the files that will be uploaded instead of freshly published
ones. It takes the folder and the release plan like `verifyLibraryBundle` in the
[library tests](../../README.md).

- `checkPublishedMinecraftApi`: checks the published names and files, the dependencies in the POM files, the
  Java version, and that the JARs hold exactly the classes in the `api/` reference signatures.
- `common`: compiles the [example rule](../../../example/README.md) and the part of the
  [Minecraft example](../../../example/platform/minecraft/README.md) that needs no Minecraft classes.
- `tutorial`: compiles the files shown on the pages of the [extension tutorial](../../../docs/tutorial/README.md),
  including its Minecraft chapter.
- `v<version>/mod`: compiles the loader-neutral part of the example against vanilla Minecraft, with a small
  Java class that uses the API the way a mod written in Java does. It reads only the POM files, the way Maven
  does.
- `v<version>/<loader>`: compiles the example's code for that loader, applies the loader's names to the JAR,
  and checks that the JAR holds only the example's own classes. The JAR is not a complete mod: it has no
  resources and no mod metadata, which the main build packages and tests.

The main build compiles the same example files against the source modules. A new Minecraft target needs a
folder here; the build fails for a selected target without one.
