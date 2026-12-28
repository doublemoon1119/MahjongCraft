#!/usr/bin/env kotlinr
@file:Import("release-test-support.main.kts")

// Self-test of player-release.main.kts with small JARs and a server on this machine in place of GitHub, Modrinth and
// CurseForge. Needs JAVA_HOME.

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

val script = File(__FILE__.parentFile, "player-release.main.kts").absolutePath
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

try {
    val root = work.resolve("root")
    root.resolve("platform/game").mkdirs()
    root.resolve("platform/game/CHANGELOG.md").writeText(changelog)
    root.resolve("platform/game/stores.json").writeText(
        """{"name":"Mod","platform":"Game","stores":{"modrinth":{"project":"AAA"},"curseforge":{"project":7}},"loaders":{""" +
            """"fabric":{"name":"Fabric","dependencies":[{"modrinth":"api","curseforge":"fabric-api","required":true},{"modrinth":"menu","curseforge":"modmenu","required":false}],""" +
            """"tested":[{"name":"Shader","version":"shader"},{"name":"info","version":"info-fabric"}]},""" +
            """"neoforge":{"name":"NeoForge","dependencies":[],"tested":[{"name":"Maid","version":"maid-neoforge","minimum":"1.3.6"},{"name":"info","version":"info-neoforge"}]}}}""",
    )
    fun catalog(game: String, text: String) = root.resolve("gradle/platform/minecraft/v$game/versions.toml").apply { parentFile.mkdirs() }.writeText("[versions]\n$text\n")
    catalog("1.20.1", "info-fabric-compile = \"1.0\"\ninfo-fabric = \"11.13.3+fabric\"\nshader = \"1.20.1-1.8.0\"")
    catalog("1.21.1", "info-neoforge = \"15.11.0+neoforge\"\nmaid-neoforge = \"1.5.4-neoforge+mc1.21.1\"")
    fun plan(version: String = "1.0.0") = work.resolve("plan-$version.json").apply {
        fun distribution(target: String, game: String, loader: String) = """{"target":"$target","platform":"minecraft","attributes":{"loader":"$loader","minecraft-version":"v$game"}}"""
        writeText(
            """{"schemaVersion":1,"releases":[{"id":"lib","version":"1.0","tag":"lib/v1.0","directory":"lib","publications":[],"distributions":[]},""" +
                """{"id":"mod","version":"$version","tag":"mod/v$version","directory":"platform/game","publications":[],""" +
                """"distributions":[${distribution("a", "1.20.1", "fabric")},${distribution("b", "1.21.1", "neoforge")}]}],"skipped":[]}""",
        )
    }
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
    fun stage(folder: String, version: String = "1.0.0") = runScript(
        script, "stage", "--plan", plan(version).path, "--first", work.resolve("$folder/first").path, "--second", work.resolve("$folder/second").path,
        "--root", root.path, "--commit", commit, "--repository", "o/r", "--to", work.resolve("$folder-staged").path,
    )
    builds("good")
    val staged = stage("good")
    val files = work.resolve("good-staged")
    expect("the files of every target are staged", staged, passes = true, "digest=${sha256(files.resolve("players.sha256"))}")
    expect("the stores of the product are named", staged, passes = true, "stores=curseforge,modrinth")
    expect("the summary names what a JAR contains", staged, passes = true, "- Contains: `lib-1.0`")
    fun expectNotes(name: String, file: String, expected: String) = files.resolve("mod/$file").readText().let { expect(name, Outcome(if (it == expected) 0 else 1, it), passes = true, expected) }
    val table = "| Mod | 1.20.1 Fabric | 1.21.1 NeoForge |\n| --- | --- | --- |\n| info | 11.13.3 | 15.11.0 |\n| Maid | – | 1.5.4 |\n| Shader | 1.8.0 | – |"
    expectNotes("the page with all files has the section of the version and a table", "notes.md", tested(table, limited = true))
    val fabricNotes = tested("- info 11.13.3\n- Shader 1.8.0", limited = false)
    val neoforgeNotes = tested("- info 15.11.0\n- Maid 1.5.4", limited = true)
    expectNotes("a file lists only the mods it was tested with", "mod-fabric-1.20.1-1.0.0.jar.md", fabricNotes)
    expectNotes("a file names the versions that do not work with it", "mod-neoforge-1.21.1-1.0.0.jar.md", neoforgeNotes)
    expect("the summary shows the notes of the stores", staged, passes = true, neoforgeNotes)
    catalog("1.21.1", "info-neoforge = \"15.11.0\"")
    builds("untested")
    expect("a mod without a tested version fails", stage("untested"), passes = false, "The version catalog of Minecraft 1.21.1 has no maid-neoforge")
    catalog("1.21.1", "info-neoforge = \"15.11.0\"\nmaid-neoforge = \"3XPwCAVd\"")
    builds("internal")
    expect("an internal version ID fails", stage("internal"), passes = false, "maid-neoforge of Minecraft 1.21.1 is no version players know: 3XPwCAVd")
    catalog("1.21.1", "info-neoforge = \"15.11.0+neoforge\"\nmaid-neoforge = \"1.5.4-neoforge+mc1.21.1\"")
    builds("different", second = "# other")
    expect("two builds that differ fail", stage("different"), passes = false, "The two builds of b differ")
    builds("mislabelled", inside = "0.9.0")
    expect("a JAR of another version fails", stage("mislabelled"), passes = false, "says its version is 0.9.0+1.20.1-fabric, expected 1.0.0+1.20.1-fabric")
    builds("undescribed", version = "1.1.0")
    expect("a version without its changelog section fails", stage("undescribed", version = "1.1.0"), passes = false, "platform/game/CHANGELOG.md has no dated section for 1.1.0")

    val server = FakeServer()
    try {
        val fabric = files.resolve("mod/mod-fabric-1.20.1-1.0.0.jar")
        val neoforge = files.resolve("mod/mod-neoforge-1.21.1-1.0.0.jar")
        fun publish(command: String, vararg more: String, folder: File = files, digest: String = sha256(files.resolve("players.sha256"))): Outcome {
            server.requests.clear()
            server.bodies.clear()
            return runScript(
                script, command, "--files", folder.path, "--digest", digest, "--api", server.address, *more,
                environment = mapOf("GITHUB_TOKEN" to "gh", "MODRINTH_TOKEN" to "mr", "CURSEFORGE_TOKEN" to "cf"),
            )
        }
        fun texts() = server.bodies.map { it.decodeToString() }

        fun gitHub() = publish("github", "--repository", "o/r")
        fun asset(file: File, id: Int, digest: String = sha256(file)) = """{"id":$id,"name":"${file.name}","state":"uploaded","digest":"sha256:$digest"}"""
        fun release(draft: Boolean, vararg assets: String) = """{"id":5,"tag_name":"mod/v1.0.0","draft":$draft,"html_url":"page","upload_url":"${server.address}/upload{?name,label}","assets":[${assets.joinToString(",")}]}"""
        server.answer("GET /repos/o/r/releases", 200 to "[]")
        server.answer("POST /repos/o/r/releases", 201 to release(draft = true))
        server.answer("/upload", 201 to """{"state":"uploaded"}""")
        server.answer("/repos/o/r/releases/5", 200 to release(draft = false))
        expect("a release is published with all files", gitHub(), passes = true, "GitHub: [Mod 1.0.0 for Game](page)")
        check(
            server.requests.map { it.substringBefore(" Bearer") } == listOf(
                "GET /repos/o/r/releases?per_page=100&page=1",
                "POST /repos/o/r/releases",
                "POST /upload?name=${fabric.name}",
                "POST /upload?name=${neoforge.name}",
                "PATCH /repos/o/r/releases/5",
            ),
        ) { "Unexpected requests: ${server.requests}" }
        check("\"draft\":true" in texts()[1] && "\"prerelease\":false" in texts()[1] && "\"draft\":false" in texts()[4] && "\"make_latest\":\"true\"" in texts()[4]) { "Unexpected release: ${texts()}" }
        server.answer("GET /repos/o/r/releases", 200 to "[${release(true, asset(fabric, 1), asset(neoforge, 2, digest = "0"))}]", 200 to "[]")
        server.answer("/repos/o/r/releases/assets/2", 204 to "")
        expect("a draft that was left behind is completed", gitHub(), passes = true, "GitHub: [Mod 1.0.0 for Game](page)")
        check(server.requests.map { it.substringBefore(' ') } == listOf("GET", "GET", "DELETE", "POST", "PATCH")) { "Unexpected requests: ${server.requests}" }
        server.answer("GET /repos/o/r/releases", 200 to "[${release(false, asset(fabric, 1), asset(neoforge, 2))}]", 200 to "[]")
        expect("a published release is left alone", gitHub(), passes = true, "GitHub: [Mod 1.0.0 for Game](page)")
        check(server.requests.size == 2) { "A published release was changed: ${server.requests}" }
        fun other(version: String) = """{"id":9,"tag_name":"mod/v$version","draft":false,"prerelease":false}"""
        listOf("0.10.0" to "true", "1.0.1" to "false").forEach { (version, latest) ->
            server.answer("GET /repos/o/r/releases", 200 to "[${other(version)},${release(true, asset(fabric, 1), asset(neoforge, 2))}]", 200 to "[]")
            gitHub()
            check("\"make_latest\":\"$latest\"" in texts().last()) { "With $version published: ${texts().last()}" }
        }
        server.answer("GET /repos/o/r/releases", 200 to "[${release(false, asset(fabric, 1))}]", 200 to "[]")
        expect("a published release without a file fails", gitHub(), passes = false, "does not hold the approved ${neoforge.name}")

        server.answer("/project/AAA/version", 200 to "[]")
        server.answer("/version", 200 to """{"id":"VVV"}""")
        expect("each file becomes a version on Modrinth", publish("modrinth"), passes = true, "Modrinth: 1.0.0+1.21.1-neoforge is VVV")
        check(server.requests.size == 3 && server.requests.all { it.endsWith(" mr") }) { "Unexpected requests: ${server.requests}" }
        val version = texts()[1]
        listOf(
            "\"version_number\":\"1.0.0+1.20.1-fabric\"",
            "\"name\":\"Mod 1.0.0 (Fabric 1.20.1)\"",
            "\"game_versions\":[\"1.20.1\"]",
            "\"loaders\":[\"fabric\"]",
            "\"version_type\":\"release\"",
            "{\"project_id\":\"menu\",\"dependency_type\":\"optional\"}",
            "filename=\"${fabric.name}\"",
            "- Shader 1.8.0",
        ).forEach { check(it in version) { "$it is missing in $version" } }
        check("Maid" !in version && "- Maid 1.5.4" in texts()[2]) { "The versions on Modrinth have the notes of another file: ${texts()}" }
        fun sha512(file: File) = java.security.MessageDigest.getInstance("SHA-512").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        fun uploaded(hash: String, game: String = "1.20.1", type: String = "release") = 200 to """[{"version_number":"1.0.0+1.20.1-fabric","game_versions":["$game"],"loaders":["fabric"],"version_type":"$type","files":[{"hashes":{"sha512":"$hash"}}]}]"""
        server.answer("/project/AAA/version", uploaded(sha512(fabric)))
        expect("a version that exists is not uploaded again", publish("modrinth"), passes = true, "Modrinth: 1.0.0+1.20.1-fabric exists")
        check(server.requests.size == 2) { "Unexpected requests: ${server.requests}" }
        server.answer("/project/AAA/version", uploaded("0"))
        expect("a version with another file fails", publish("modrinth"), passes = false, "does not hold the approved ${fabric.name}")

        server.answer("/project/AAA/version", uploaded(sha512(fabric), game = "1.20.2"))
        expect("a version listed for another game version fails", publish("modrinth"), passes = false, "is listed as release for [1.20.2] and [fabric]")
        server.answer("/project/AAA/version", uploaded(sha512(fabric), type = "beta"))
        expect("a version in another channel fails", publish("modrinth"), passes = false, "is listed as beta")

        val record = work.resolve("curseforge/files.json")
        fun begin() = runScript(script, "begin-curseforge", "--record", record.path)
        fun curseForge(): Outcome = begin().takeIf { it.code != 0 } ?: publish("curseforge", "--record", record.path)
        server.answer("/api/projects/7/upload-file", 200 to """{"id":11}""", 422 to "bad version")
        expect("a refused upload fails with the reason", curseForge(), passes = false, "CurseForge refused ${neoforge.name} with 422: bad version")
        listOf("\"gameVersionNames\":[\"1.20.1\",\"Fabric\",\"Client\",\"Server\"]", "{\"slug\":\"fabric-api\",\"type\":\"requiredDependency\"}", "\"releaseType\":\"release\"", "- Shader 1.8.0")
            .forEach { check(it in texts()[0]) { "$it is missing in ${texts()[0]}" } }
        server.answer("/api/projects/7/upload-file", 200 to """{"id":12}""")
        expect("a repeated run uploads only the rest", curseForge(), passes = true, "CurseForge: ${neoforge.name} is 12")
        check(server.requests.size == 1) { "A recorded file was uploaded again: ${server.requests}" }

        begin()
        expect("an upload that never ended is not repeated", curseForge(), passes = false, "It is not known which files an earlier upload to CurseForge left there")
        record.delete()
        server.answer("/api/projects/7/upload-file", 502 to "bad gateway")
        expect("an unclear upload says what to do", curseForge(), passes = false, "CurseForge answered 502 to ${fabric.name}: bad gateway. Delete the files of this version")
        server.requests.clear()
        expect("an unclear upload is not repeated", curseForge(), passes = false, "It is not known which files")
        check(server.requests.isEmpty()) { "An unclear upload was repeated: ${server.requests}" }

        root.resolve("platform/game/CHANGELOG.md").appendText("\n## 1.1.0-beta.1 - 2027-02-01\n\n### Fixed\n\n- Something\n")
        builds("beta", version = "1.1.0-beta.1")
        stage("beta", version = "1.1.0-beta.1")
        val beta = work.resolve("beta-staged")
        server.answer("/project/AAA/version", 200 to "[]")
        expect("a beta is staged", publish("modrinth", folder = beta, digest = sha256(beta.resolve("players.sha256"))), passes = true, "is VVV")
        check("\"version_type\":\"beta\"" in texts()[1]) { "Unexpected channel: ${texts()[1]}" }

        val settings = root.resolve("platform/game/stores.json")
        val described = settings.readText()
        settings.writeText(described.replace("\"platform\":\"Game\",", ""))
        builds("unnamed")
        expect("a product has to name its platform", stage("unnamed"), passes = false, "stores.json does not give the platform of the product")

        // A product may use no store at all.
        settings.writeText(described.replace(Regex("\"stores\":.*?\\}\\}"), "\"stores\":{}"))
        builds("storeless")
        val storeless = work.resolve("storeless-staged")
        val storelessStaged = stage("storeless")
        expect("a product without stores is staged", storelessStaged, passes = "stores=\n" in storelessStaged.text.replace("\r", ""), "stores=")
        val storelessDigest = sha256(storeless.resolve("players.sha256"))
        server.answer("GET /repos/o/r/releases", 200 to "[]")
        expect("it gets its GitHub Release", publish("github", "--repository", "o/r", folder = storeless, digest = storelessDigest), passes = true, "GitHub: [Mod 1.0.0 for Game](page)")
        expect("nothing goes to a store it does not use", publish("modrinth", folder = storeless, digest = storelessDigest), passes = true, "")
        check(server.requests.isEmpty()) { "A store was asked: ${server.requests}" }
        settings.writeText(described.replace("\"curseforge\":{\"project\"", "\"shop\":{\"project\""))
        builds("unknown")
        expect("a store without a job fails", stage("unknown"), passes = false, "names stores this script does not know: [shop]")

        fabric.appendText("changed")
        expect("a changed file is not published", publish("modrinth"), passes = false, "The files are not the approved ones: [mod/${fabric.name}]")
        expect("another list of files is refused", publish("modrinth", digest = "0".repeat(64)), passes = false, "The list of files is not the approved one")
        check(server.requests.isEmpty()) { "Refused files were published: ${server.requests}" }
    } finally {
        server.stop()
    }
} finally {
    work.deleteRecursively()
}

finish()
