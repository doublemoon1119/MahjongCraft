#!/usr/bin/env kotlinr
@file:Import("../../release-test-support.main.kts", "player-release-example.main.kts")

// Self-test of store-release.main.kts with a small product and a server on this machine in place of Modrinth and
// CurseForge. Needs JAVA_HOME.

import java.io.File

val script = File(__FILE__.parentFile, "store-release.main.kts").absolutePath

try {
    builds("good")
    val staged = stage("good")
    val files = work.resolve("good-staged")
    expect("the files are staged", staged, passes = true, "stores=curseforge,modrinth")

    val server = FakeServer()
    try {
        val fabric = files.resolve("mod/mod-fabric-1.20.1-1.0.0.jar")
        val neoforge = files.resolve("mod/mod-neoforge-1.21.1-1.0.0.jar")
        fun store(command: String, vararg more: String, folder: File = files, digest: String = sha256(files.resolve("players.sha256"))) =
            publish(script, server, command, *more, folder = folder, digest = digest)
        fun texts() = server.bodies.map { it.decodeToString() }

        server.answer("/project/AAA/version", 200 to "[]")
        server.answer("/version", 200 to """{"id":"VVV"}""")
        expect("each file becomes a version on Modrinth", store("modrinth"), passes = true, "Modrinth: 1.0.0+1.21.1-neoforge is VVV")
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
        expect("a version that exists is not uploaded again", store("modrinth"), passes = true, "Modrinth: 1.0.0+1.20.1-fabric exists")
        check(server.requests.size == 2) { "Unexpected requests: ${server.requests}" }
        server.answer("/project/AAA/version", uploaded("0"))
        expect("a version with another file fails", store("modrinth"), passes = false, "does not hold the approved ${fabric.name}")

        server.answer("/project/AAA/version", uploaded(sha512(fabric), game = "1.20.2"))
        expect("a version listed for another game version fails", store("modrinth"), passes = false, "is listed as release for [1.20.2] and [fabric]")
        server.answer("/project/AAA/version", uploaded(sha512(fabric), type = "beta"))
        expect("a version in another channel fails", store("modrinth"), passes = false, "is listed as beta")

        val record = work.resolve("curseforge/files.json")
        fun begin() = runScript(script, "begin-curseforge", "--record", record.path)
        fun curseForge(): Outcome = begin().takeIf { it.code != 0 } ?: store("curseforge", "--record", record.path)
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
        expect("a beta is staged", store("modrinth", folder = beta, digest = sha256(beta.resolve("players.sha256"))), passes = true, "is VVV")
        check("\"version_type\":\"beta\"" in texts()[1]) { "Unexpected channel: ${texts()[1]}" }

        // A product may use no store at all.
        val settings = root.resolve("platform/game/stores.json")
        settings.writeText(settings.readText().replace(Regex("\"stores\":.*?\\}\\}"), "\"stores\":{}"))
        builds("storeless")
        stage("storeless")
        val storeless = work.resolve("storeless-staged")
        val storelessDigest = sha256(storeless.resolve("players.sha256"))
        expect("nothing goes to a store it does not use", store("modrinth", folder = storeless, digest = storelessDigest), passes = true, "")
        check(server.requests.isEmpty()) { "A store was asked: ${server.requests}" }

        fabric.appendText("changed")
        expect("a changed file is not published", store("modrinth"), passes = false, "The files are not the approved ones: [mod/${fabric.name}]")
        expect("another list of files is refused", store("modrinth", digest = "0".repeat(64)), passes = false, "The list of files is not the approved one")
        check(server.requests.isEmpty()) { "Refused files were published: ${server.requests}" }
    } finally {
        server.stop()
    }
} finally {
    work.deleteRecursively()
}

finish()
