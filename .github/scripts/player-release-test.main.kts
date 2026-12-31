#!/usr/bin/env kotlinr
@file:Import("release-test-support.main.kts", "platform/minecraft/player-release-example.main.kts")

// Self-test of player-release.main.kts with a small product and a server on this machine in place of GitHub. Needs
// JAVA_HOME.

import java.io.File

val script = stageScript

try {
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
        fun gitHub(folder: File = files, digest: String = sha256(files.resolve("players.sha256"))) = publish(script, server, "github", "--repository", "o/r", folder = folder, digest = digest)
        fun texts() = server.bodies.map { it.decodeToString() }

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
        expect("it gets its GitHub Release", gitHub(folder = storeless, digest = storelessDigest), passes = true, "GitHub: [Mod 1.0.0 for Game](page)")
        settings.writeText(described.replace("\"curseforge\":{\"project\"", "\"shop\":{\"project\""))
        builds("unknown")
        expect("a store without a job fails", stage("unknown"), passes = false, "names stores its platform does not know: [shop]")

        settings.writeText(described)
        builds("elsewhere")
        expect("a platform without its own part fails", stage("elsewhere", platform = "other"), passes = false, "a is on a platform this script does not know: other")

        fabric.appendText("changed")
        expect("a changed file is not published", gitHub(), passes = false, "The files are not the approved ones: [mod/${fabric.name}]")
        expect("another list of files is refused", gitHub(digest = "0".repeat(64)), passes = false, "The list of files is not the approved one")
        check(server.requests.isEmpty()) { "Refused files were published: ${server.requests}" }
    } finally {
        server.stop()
    }
} finally {
    work.deleteRecursively()
}

finish()
