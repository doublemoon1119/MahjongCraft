#!/usr/bin/env kotlinr
@file:Import("release-test-support.main.kts")

// Self-test of release-tags.main.kts, with a throwaway key and a Git repository in a temporary folder as the remote.
// Needs JAVA_HOME, git and gpg.

import java.io.File

val script = File(__FILE__.parentFile, "release-tags.main.kts").absolutePath

fun git(vararg arguments: String): String {
    val outcome = run(listOf("git", *arguments))
    check(outcome.code == 0) { "git ${arguments.toList()} failed: ${outcome.text}" }
    return outcome.text.trim()
}

try {
    val (fingerprint, privateKey, publicKey) = makeKey("pass word")
    // The script runs in the folder this test runs in, so git is pointed at the test's own repository.
    val repository = work.resolve("repository").path
    val remote = work.resolve("remote.git").path
    git("init", "--quiet", "--bare", remote)
    git("init", "--quiet", repository)
    fun commit(text: String): String {
        git("-C", repository, "-c", "user.name=Test", "-c", "user.email=test@example.invalid", "-c", "commit.gpgsign=false", "commit", "--quiet", "--allow-empty", "-m", text)
        return git("-C", repository, "rev-parse", "HEAD")
    }
    val older = commit("older")
    val released = commit("released")
    git("-C", repository, "push", "--quiet", remote, "HEAD:refs/heads/main")
    val plan = work.resolve("plan.json")
    plan.writeText("""{"schemaVersion":1,"releases":[{"id":"lib","version":"1.0","tag":"lib/v1.0"},{"id":"mod","version":"2.0","tag":"mod/v2.0"}],"skipped":[]}""")
    fun create(commit: String = released, key: String = fingerprint) = runScript(
        script, "create", "--plan", plan.path, "--commit", commit, "--remote", remote, "--fingerprint", key,
        environment = mapOf("SIGNING_KEY" to privateKey, "SIGNING_KEY_PASSWORD" to "pass word", "GIT_DIR" to "$repository/.git"),
    )
    fun remoteTags() = git("-C", remote, "tag", "--list").lines().filter { it.isNotBlank() }

    expect("signing with another key than expected fails", create(key = "0".repeat(40)), passes = false, "The signing key is not 0000")
    check(remoteTags().isEmpty()) { "A refused run made tags" }
    expect("the missing tags are created", create(), passes = true, "- `lib/v1.0`")
    check(remoteTags() == listOf("lib/v1.0", "mod/v2.0")) { "Unexpected tags: ${remoteTags()}" }
    val tag = git("-C", remote, "cat-file", "tag", "mod/v2.0")
    check("object $released\n" in tag && "\ntagger Bundle Test <test@example.invalid> " in tag && "\n\nMahjongCraft mod 2.0\n" in tag) { "Unexpected tag: $tag" }
    val home = work.resolve("home").apply { mkdirs() }.invariantSeparatorsPath
    run(listOf("gpg", "--homedir", home, "--batch", "--import", publicKey.invariantSeparatorsPath))
    val verified = run(listOf("git", "-C", remote, "verify-tag", "--raw", "mod/v2.0"), environment = mapOf("GNUPGHOME" to home))
    check(verified.code == 0 && "VALIDSIG $fingerprint" in verified.text) { "The signature is not valid: ${verified.text}" }
    run(listOf("gpgconf", "--homedir", home, "--kill", "all"))

    val before = git("-C", remote, "rev-parse", "lib/v1.0")
    git("-C", remote, "tag", "-d", "mod/v2.0")
    expect("a repeated run adds only what is missing", create(), passes = true, "lib/v1.0 exists")
    check(remoteTags().size == 2 && git("-C", remote, "rev-parse", "lib/v1.0") == before) { "An existing tag changed" }
    git("-C", remote, "tag", "-d", "mod/v2.0")
    expect("a tag on another commit fails", create(commit = older), passes = false, "it is not an annotated tag of $older")
    git("-C", remote, "tag", "--no-sign", "mod/v2.0", released)
    expect("a tag without its own object fails", create(), passes = false, "The tag mod/v2.0 exists, but it is not an annotated tag")
} finally {
    work.deleteRecursively()
}

finish()
