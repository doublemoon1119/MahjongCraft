# Extension Tutorial

This tutorial builds a small MahjongCraft extension from an empty project: an AI strategy, then a rule of its own. The
extension works on every platform that MahjongCraft runs on, and the tests play it without any of them.

1. [Create a project](1-project.md): the Gradle settings, an extension with an AI strategy, and a test that plays a
   match with it.
2. [Add a rule](2-rule.md): the smallest complete rule, played and saved in a test, and where to go from there.

How a rule looks, such as its name, its settings screen and its tiles, depends on the platform. Each platform has a
chapter of its own that continues with the same extension:

- [Minecraft](platform/minecraft/README.md)

You need to know Kotlin and the basics of Gradle.

The [examples](../../example/README.md) are a larger extension that covers more of the API. Each page ends with links
to the parts of it that go further. [Finding the API](../../mahjong-extension/api/README.md#finding-the-api) lists what
an extension can use.

## Conventions

- `File:` above a code block is the path in your project. The block is the complete file.
- A block without `File:` is only a part of a file or a command.
- The namespace `my_mahjong` and the package `com.example.mymahjong` are placeholders. Replace them with your own.
  Every ID that an extension registers must be in its own namespace.
