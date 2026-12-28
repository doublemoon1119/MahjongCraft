#!/usr/bin/env kotlinr
@file:Import("json-support.main.kts", "release-support.main.kts")

// Creates the signed Git tags of a release, once Maven Central has published its files.
//
// - A tag that already exists on the released commit stays as it is; one on another commit fails.
// - All missing tags are pushed together, so either all of them exist or none.
// - The tags are signed with the key that signs the files on Maven Central. The tagger is the user that key names.
//
// Usage, in a checkout of the released commit: kotlinr release-tags.main.kts create --name value ...
//             --plan <file> --commit <SHA> --remote <name or address> --fingerprint <key>
//             SIGNING_KEY, SIGNING_KEY_PASSWORD

import java.io.File
import java.time.Instant

/** Runs git and returns its output; fails when git does. */
fun git(vararg arguments: String, input: ByteArray = ByteArray(0)): String {
    val process = ProcessBuilder("git", *arguments).withoutSecrets().redirectError(ProcessBuilder.Redirect.INHERIT).start()
    process.outputStream.use { it.write(input) }
    val output = process.inputStream.readAllBytes().decodeToString()
    check(process.waitFor() == 0) { "git ${arguments.first()} failed" }
    return output.trim()
}

/** The object each of the tags has on the remote, and under `<tag>^{}` the commit an annotated tag points to. */
fun remoteTags(remote: String, tags: List<String>): Map<String, String> = git("ls-remote", "--tags", remote, *tags.flatMap { listOf("refs/tags/$it", "refs/tags/$it^{}") }.toTypedArray()).lines().filter { it.isNotBlank() }
    .associate { line -> line.substringAfter('\t').removePrefix("refs/tags/") to line.substringBefore('\t') }

/** Leaves out the tags that already exist on the commit; fails when one is not an annotated tag of it. */
fun missingTags(tags: List<String>, remote: String, commit: String): List<String> {
    val existing = remoteTags(remote, tags)
    val (present, missing) = tags.partition { it in existing }
    present.forEach { tag ->
        check(existing["$tag^{}"] == commit) { "The tag $tag exists, but it is not an annotated tag of $commit: ${existing["$tag^{}"] ?: existing[tag]}" }
        println("$tag exists")
    }
    return missing
}

fun createTags(options: Map<String, String>) {
    val releases = objects(readPlan(options)["releases"]).associateBy { it["tag"].toString() }
    val commit = options.required("commit")
    val remote = options.required("remote")
    val fingerprint = options.required("fingerprint")
    val missing = missingTags(releases.keys.sorted(), remote, commit)
    if (missing.isEmpty()) return
    val objects = withGpgHome { home ->
        gpg(home, "--import", input = secret("SIGNING_KEY").encodeToByteArray())
        check(primaryKeys(home) == listOf(fingerprint)) { "The signing key is not $fingerprint" }
        val tagger = gpg(home, "--with-colons", "--list-keys").lines().first { it.startsWith("uid:") }.split(":")[9]
        check(Regex("[^<>]+ <[^<>\\s]+>").matches(tagger)) { "The signing key does not name a user with an address" }
        missing.associateWith { tag ->
            val release = releases.getValue(tag)
            val text = "object $commit\ntype commit\ntag $tag\ntagger $tagger ${Instant.now().epochSecond} +0000\n\nMahjongCraft ${release["id"]} ${release["version"]}\n"
            val unsigned = home.resolve("tag").apply { writeText(text) }.invariantSeparatorsPath
            gpg(
                home,
                "--pinentry-mode", "loopback", "--passphrase-fd", "0", "--local-user", fingerprint, "--digest-algo", "SHA512",
                "--yes", "--armor", "--output", "$unsigned.asc", "--detach-sign", unsigned,
                input = secret("SIGNING_KEY_PASSWORD").encodeToByteArray(),
            )
            git("mktag", input = (text + File("$unsigned.asc").readText().replace("\r\n", "\n")).encodeToByteArray())
        }
    }
    git("push", "--atomic", remote, *objects.map { (tag, id) -> "$id:refs/tags/$tag" }.toTypedArray())
    check(missingTags(missing, remote, commit).isEmpty()) { "The tags were pushed, but do not exist" }
    appendTo("GITHUB_STEP_SUMMARY", "## Tags\n\n${missing.joinToString("\n") { "- `$it`" }}\n")
}

runCommand(args, mapOf("create" to ::createTags))
