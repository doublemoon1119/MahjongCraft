<p align="center"><img src="docs/assets/branding/logo.png" alt="MahjongCraft logo" width="200"></p>
<h1 align="center">MahjongCraft  <br>
	<a href="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-core.yml?query=branch%3Amain"><img src="https://github.com/doublemoon1119/MahjongCraft/actions/workflows/ci-core.yml/badge.svg?branch=main" alt="CI (core)"></a>
	<a href="LICENSE"><img src="https://img.shields.io/github/license/doublemoon1119/MahjongCraft" alt="MIT License"></a>
	<br>
</h1>

MahjongCraft is a Kotlin Multiplatform mahjong library and the games built on it. Each mahjong rule is a
rule module registered through the extension API; the [built-in rules](mahjong-rules/README.md) are the
rules that ship with the project.

## 🚀 Where to start

- To play: [Platforms](platform/README.md) lists the platforms MahjongCraft runs on and links to their
  guides, which cover downloads and installation.
- To use the libraries: they are on Maven Central in the group `com.doublemoon1119.mahjongcraft`.
  [Depending on MahjongCraft](docs/contributing/versioning.md#depending-on-mahjongcraft) shows how to add
  them to a Gradle project and [which platforms they support](docs/contributing/versioning.md#requirements).
- To add rules, AI strategies or other features: the [extension tutorial](docs/tutorial/README.md) starts
  from an empty project, and the [extension API](mahjong-extension/api/README.md) describes
  what an extension can register.
- To work on MahjongCraft itself: start with [CONTRIBUTING.md](CONTRIBUTING.md).

The project is under active development. This documentation describes the code that exists today and
does not promise future rules, platforms, interfaces, or release schedules.

## 🗺️ Project map

| Area | Purpose |
| --- | --- |
| [Mahjong logic](mahjong-logic/README.md) | Platform-independent tiles, hands, walls, table state, and rule-module contracts, with their test fixtures. |
| [Mahjong flow](mahjong-flow/README.md) | Application state and client/server orchestration. |
| [Mahjong format](mahjong-format/README.md) | Data exchanged between client and server, and saved data. |
| [Mahjong storage](mahjong-storage/README.md) | Storage backends for saved data, such as game records. |
| [Mahjong AI](mahjong-ai/README.md) | Pluggable AI strategies for play decisions and rule-specific choices. |
| [Mahjong extension](mahjong-extension/README.md) | Public surface for third-party MahjongCraft extensions. |
| [Built-in rules](mahjong-rules/README.md) | The rules that ship with MahjongCraft, built only on the extension API. |
| [Platforms](platform/README.md) | Runtime adapters for the games built on MahjongCraft. |
| [Examples](example/README.md) | Opt-in extension examples and their platform adapters. |
| [Published library tests](published-library-test/README.md) | A separate Gradle build that checks the published libraries. |
| [Build logic](build-logic/README.md) | Gradle conventions and platform-target selection. |

## 🛠️ Building

Run commands from the repository root. Select `core` explicitly to build only the platform-independent
modules, regardless of local target settings:

```shell
./gradlew build "-PmahjongcraftTarget=core"
```

To build a platform, select one of its targets with `"-PmahjongcraftTarget=<target>"`, and separate
several targets with commas to build them together. `./gradlew listPlatformTargets` lists the
catalog-backed targets; directory names alone do not establish supported releases. Each platform's
README, reached from [Platforms](platform/README.md), names its targets and shows example commands.

On Windows PowerShell, replace `./gradlew` with `.\gradlew.bat` and keep the target argument quoted.

`build` compiles, tests, packages, and runs the configured checks for the selected modules. Static
analysis runs separately with `./gradlew detektAll`. See [CONTRIBUTING.md](CONTRIBUTING.md) for toolchain
policy, target-selection precedence, conventions, and the complete verification workflow.

## 📄 License

MahjongCraft is available under the [MIT License](LICENSE), except for the files that a `notice.txt` lists
together with their own terms, such as the voice recordings of the built-in rules.

## 💬 Support

- Questions, ideas and anything else to discuss: [Discussions](https://github.com/doublemoon1119/MahjongCraft/discussions).
- Bug reports and feature requests: [the issue tracker](https://github.com/doublemoon1119/MahjongCraft/issues), using its forms.
- Security problems, such as ways to crash or cheat on a server: report them privately through
  [Report a vulnerability](https://github.com/doublemoon1119/MahjongCraft/security/advisories/new)
  instead of opening an issue.

我是臺灣人，除了英文以外，你也可以用中文到
[Discussions](https://github.com/doublemoon1119/MahjongCraft/discussions) 發問或留言，或到
[issue](https://github.com/doublemoon1119/MahjongCraft/issues) 回報問題
