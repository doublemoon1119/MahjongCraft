<p align="center"><img src="docs/assets/branding/logo.png" alt="MahjongCraft logo" width="200"></p>
<h1 align="center">MahjongCraft  <br>
	<a href="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-core.yml?query=branch%3Amain"><img src="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-core.yml/badge.svg?branch=main" alt="CI (core)"></a>
	<a href="LICENSE"><img src="https://img.shields.io/github/license/doublemoon1119/MahjongCraft" alt="MIT License"></a>
	<br>
</h1>

MahjongCraft is a Kotlin Multiplatform mahjong library and an in-development Minecraft mod built on
it. The library runs on the JVM (Java 17 or later) and as Kotlin/Wasm on Node.js. Each mahjong rule is
a rule module registered through the extension API. The [built-in rules](mahjong-rules/README.md) are
the rules that ship with the project, and the [Minecraft guide](platform/minecraft/README.md) lists the
supported Minecraft versions and loaders.

The mod's pages on [CurseForge](https://www.curseforge.com/minecraft/mc-mods/mahjongcraft) and
[Modrinth](https://modrinth.com/mod/mahjongcraft) currently offer 0.3.x, the versions from before this rewrite.
The libraries are on Maven Central in the group `com.doublemoon1119.mahjongcraft`;
[Depending on MahjongCraft](docs/contributing/versioning.md#depending-on-mahjongcraft) shows how to use
them.

The project is under active development. This documentation describes the code that exists today and
does not promise future rules, platforms, interfaces, or release schedules.

## 🗺️ Project map

| Area | Purpose |
| --- | --- |
| [Mahjong logic](mahjong-logic/README.md) | Platform-independent tiles, table state, scoring, and rule modules, with their test fixtures. |
| [Mahjong flow](mahjong-flow/README.md) | Application state and client/server orchestration. |
| [Mahjong format](mahjong-format/README.md) | Data exchanged between client and server, and saved data. |
| [Mahjong storage](mahjong-storage/README.md) | Storage backends for saved data, such as game records. |
| [Mahjong AI](mahjong-ai/README.md) | Pluggable AI strategies for gameplay and rule decision. |
| [Mahjong extension](mahjong-extension/README.md) | Public surface for third-party MahjongCraft extensions. |
| [Built-in rules](mahjong-rules/README.md) | The rules that ship with MahjongCraft, built only on the extension API. |
| [Platforms](platform/README.md) | Runtime adapters, currently including Minecraft. |
| [Examples](example/README.md) | Opt-in extension examples and their platform adapters. |
| [Published library tests](published-library-test/README.md) | A separate Gradle build that checks the published libraries. |
| [Build logic](build-logic/README.md) | Gradle conventions and platform-target selection. |

## 🛠️ Building

Run commands from the repository root. Select `core` explicitly to build only the platform-independent
modules, regardless of local target settings:

```shell
./gradlew build "-PmahjongcraftTarget=core"
```

Run a Minecraft build by selecting its target, for example Fabric for Minecraft 1.20.1:

```shell
./gradlew build "-PmahjongcraftTarget=minecraft-v1.20.1-fabric"
```

Separate several targets with commas to build them together, for example
`"-PmahjongcraftTarget=minecraft-v1.20.1-fabric,minecraft-v1.20.1-forge"`.

On Windows PowerShell, replace `./gradlew` with `.\gradlew.bat` and keep the target argument quoted.
Use `./gradlew listPlatformTargets` to inspect the catalog-backed platform targets; directory names
alone do not establish supported releases.

`build` compiles, tests, packages, and runs the configured checks for the selected modules;
detekt is a separate command. See [CONTRIBUTING.md](CONTRIBUTING.md) for toolchain policy,
target-selection precedence, conventions, and the complete verification workflow.

## 📄 License

MahjongCraft is available under the [MIT License](LICENSE), except for files explicitly identified
in a `notice.txt` inside a Minecraft resource folder, where file names must be lowercase.

## 💬 Support

- Questions, ideas and anything else to discuss: [Discussions](https://github.com/doublemoon1119/MahjongCraft/discussions).
- Bug reports and feature requests: [the issue tracker](https://github.com/doublemoon1119/MahjongCraft/issues), using its forms.
- Security problems, such as ways to crash or cheat on a server: report them privately through
  [Report a vulnerability](https://github.com/doublemoon1119/MahjongCraft/security/advisories/new)
  instead of opening an issue.

我是臺灣人，除了英文以外，你也可以用中文到 [Discussions](https://github.com/doublemoon1119/MahjongCraft/discussions) 發問或留言，或到 [issue](https://github.com/doublemoon1119/MahjongCraft/issues) 回報問題
