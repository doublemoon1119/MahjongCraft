@file:Import("../../release-test-support.main.kts")

// The product the self-tests of player-release.main.kts and store-release.main.kts publish, imported with
// @file:Import("player-release-example.main.kts"): a small Minecraft mod for two loaders, with its changelog, version
// catalogs, release plan and JARs.

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

val stageScript = File(__FILE__.parentFile, "../../player-release.main.kts").canonicalPath
val commit = "c".repeat(40)

val changelog = """
    # Changelog

    ## Unreleased

    ### Breaking changes

    ## 1.0.0 - 2027-01-15

    ### Breaking changes

    ### Added

    - A long entry that
      wraps, see the [guide](../../docs/guide.md#part)
      and the [site](https://example.invalid/a).
    - Second:
      - nested

      A paragraph
      of the entry.

    ```
    code  stays
      as it is
    ```

    ### 不相容改動

    ### 新增

    - 很長的說明，
      會換行並且接
      著寫，使用
      Fabric 的人。

    ## 0.9.0 - 2026-01-15

    ### Added

    - Old
""".trimIndent()

/** The notes with what was tested, as [english] and [chinese] show it. */
fun notes(english: String, chinese: String) = """
    ### Added

    - A long entry that wraps, see the [guide](https://github.com/o/r/blob/$commit/docs/guide.md#part) and the [site](https://example.invalid/a).
    - Second:
      - nested

      A paragraph of the entry.

    ```
    code  stays
      as it is
    ```

    ENGLISH
    ### 新增

    - 很長的說明，會換行並且接著寫，使用 Fabric 的人。
    CHINESE
""".trimIndent().replace("ENGLISH", if (english.isEmpty()) "" else "$english\n").replace("\nCHINESE", if (chinese.isEmpty()) "\n" else "\n\n$chinese\n").replace("```\n\n\n###", "```\n\n###")

/** What the notes say about versions other than the [versions] tested. */
fun tested(versions: String, limited: Boolean) = notes(
    "### Tested with\n\n$versions\n\nYou do not need exactly these versions. Other versions may work too" + if (limited) ", except:\n\n- Maid older than 1.3.6" else ".",
    "### 測試過的模組\n\n${versions.replace("| Mod |", "| 模組 |")}\n\n不需要安裝完全相同的版本，其他版本也可能可以使用" + if (limited) "，但不支援：\n\n- Maid 低於 1.3.6 的版本" else "",
)

val root = work.resolve("root")
root.resolve("platform/game").mkdirs()
root.resolve("platform/game/CHANGELOG.md").writeText(changelog)
root.resolve("platform/game/stores.json").writeText(
    """{"name":"Mod","platform":"Game","stores":{"modrinth":{"project":"AAA"},"curseforge":{"project":7}},"loaders":{""" +
        """"fabric":{"name":"Fabric","dependencies":[{"modrinth":"api","curseforge":"fabric-api","required":true},{"modrinth":"menu","curseforge":"modmenu","required":false}],""" +
        """"tested":[{"name":"Shader","version":"shader"},{"name":"info","version":"info-fabric"}]},""" +
        """"neoforge":{"name":"NeoForge","dependencies":[],"tested":[{"name":"Maid","version":"maid-neoforge","minimum":"1.3.6"},{"name":"info","version":"info-neoforge"}]}}}""",
)
/** Writes the version catalog of a Minecraft version. */
fun catalog(game: String, text: String) = root.resolve("gradle/platform/minecraft/v$game/versions.toml").apply { parentFile.mkdirs() }.writeText("[versions]\n$text\n")
catalog("1.20.1", "info-fabric-compile = \"1.0\"\ninfo-fabric = \"11.13.3+fabric\"\nshader = \"1.20.1-1.8.0\"")
catalog("1.21.1", "info-neoforge = \"15.11.0+neoforge\"\nmaid-neoforge = \"1.5.4-neoforge+mc1.21.1\"")

/** Writes the release plan of the product, which has a file on each of two targets. */
fun plan(version: String = "1.0.0", platform: String = "minecraft") = work.resolve("plan-$version.json").apply {
    fun distribution(target: String, game: String, loader: String) = """{"target":"$target","platform":"$platform","attributes":{"loader":"$loader","minecraft-version":"v$game"}}"""
    writeText(
        """{"schemaVersion":1,"releases":[{"id":"lib","version":"1.0","tag":"lib/v1.0","directory":"lib","publications":[],"distributions":[]},""" +
            """{"id":"mod","version":"$version","tag":"mod/v$version","directory":"platform/game","publications":[],""" +
            """"distributions":[${distribution("a", "1.20.1", "fabric")},${distribution("b", "1.21.1", "neoforge")}]}],"skipped":[]}""",
    )
}

/** Writes a JAR with the given entries. */
fun jar(file: File, vararg entries: Pair<String, String>) {
    file.parentFile.mkdirs()
    ZipOutputStream(file.outputStream()).use { zip ->
        entries.forEach { (name, text) ->
            zip.putNextEntry(ZipEntry(name).apply { time = 0 })
            zip.write(text.encodeToByteArray())
            zip.closeEntry()
        }
    }
}

/** Writes two builds of both targets. */
fun builds(folder: String, version: String = "1.0.0", inside: String = version, second: String = "") {
    listOf("first" to "", "second" to second).forEach { (copy, extra) ->
        jar(work.resolve("$folder/$copy/a/players/mod-fabric-1.20.1-$version.jar"), "fabric.mod.json" to """{"version":"$inside+1.20.1-fabric"}""", "META-INF/jars/lib-1.0.jar" to "x")
        jar(
            work.resolve("$folder/$copy/b/players/mod-neoforge-1.21.1-$version.jar"),
            "META-INF/neoforge.mods.toml" to "[[mods]]\nversion = \"$version+1.21.1-neoforge\"\n[[dependencies.mod]]\nversionRange = \"[1,)\"\n$extra",
        )
    }
}

/** Stages two builds, see [builds]. */
fun stage(folder: String, version: String = "1.0.0", platform: String = "minecraft") = runScript(
    stageScript, "stage", "--plan", plan(version, platform).path, "--first", work.resolve("$folder/first").path, "--second", work.resolve("$folder/second").path,
    "--root", root.path, "--commit", commit, "--repository", "o/r", "--to", work.resolve("$folder-staged").path,
)

/** Publishes staged files with a [script], which talks to the [server] on this machine. */
fun publish(script: String, server: FakeServer, command: String, vararg more: String, folder: File, digest: String): Outcome {
    server.requests.clear()
    server.bodies.clear()
    return runScript(
        script, command, "--files", folder.path, "--digest", digest, "--api", server.address, *more,
        environment = mapOf("GITHUB_TOKEN" to "gh", "MODRINTH_TOKEN" to "mr", "CURSEFORGE_TOKEN" to "cf"),
    )
}
