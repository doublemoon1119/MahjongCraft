#!/usr/bin/env kotlin

// Self-test of library-bundle.main.kts. Needs JAVA_HOME and gpg; runs the script with the `kotlin` command, or with the
// one named by the KOTLIN environment variable. It signs with a key made for the test, and a server on this machine
// answers in place of GitHub and Maven Central.

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

val script = File(__FILE__.parentFile, "library-bundle.main.kts").absolutePath
val kotlinCommand = System.getenv("KOTLIN") ?: "kotlin"

/** Variables the Kotlin launcher leaves behind on Windows; a nested launcher would read them as its own. */
val launcherVariables = setOf("KOTLIN_OPTS", "JAVA_OPTS", "_KOTLIN_RUNNER")

val work: File = Files.createTempDirectory("mc-bundle").toFile()
val failures = mutableListOf<String>()

fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

class Outcome(val code: Int, val text: String)

/** Runs a command and returns its exit code and output. */
fun run(command: List<String>, environment: Map<String, String> = emptyMap(), input: String = ""): Outcome {
    val process = ProcessBuilder(command).redirectErrorStream(true)
    process.environment().apply {
        launcherVariables.forEach(::remove)
        listOf("GITHUB_ACTIONS", "GITHUB_OUTPUT", "GITHUB_STEP_SUMMARY").forEach(::remove)
        putAll(environment)
    }
    val started = process.start()
    started.outputStream.use { it.write(input.encodeToByteArray()) }
    val text = started.inputStream.readAllBytes().decodeToString()
    return Outcome(started.waitFor(), text)
}

fun script(vararg arguments: String, environment: Map<String, String> = emptyMap()): Outcome = run(listOf(kotlinCommand, script, *arguments), environment)

/** Records a case: the exit code, and a text the output must contain. */
fun expect(name: String, outcome: Outcome, passes: Boolean, text: String) {
    val matches = (outcome.code == 0) == passes && text in outcome.text
    println((if (matches) "ok   " else "FAIL ") + name)
    if (!matches) {
        failures += name
        println(outcome.text.prependIndent("     "))
    }
}

/** Makes a key and returns its fingerprint, private key and public key. */
fun makeKey(password: String): Triple<String, String, File> {
    val home = Files.createTempDirectory("mc-key").toFile()
    fun gpg(vararg arguments: String): String {
        val outcome = run(listOf("gpg", "--homedir", home.invariantSeparatorsPath, "--batch", "--pinentry-mode", "loopback", "--passphrase", password, *arguments))
        check(outcome.code == 0) { "gpg failed: ${outcome.text}" }
        return outcome.text
    }
    try {
        gpg("--quick-generate-key", "Bundle Test <test@example.invalid>", "rsa2048", "sign", "1d")
        val fingerprint = gpg("--with-colons", "--list-keys").lines().first { it.startsWith("fpr:") }.split(":")[9]
        val privateKey = home.resolve("private.asc")
        gpg("--armor", "--output", privateKey.invariantSeparatorsPath, "--export-secret-keys", fingerprint)
        val publicKey = work.resolve("$fingerprint.asc")
        gpg("--armor", "--output", publicKey.invariantSeparatorsPath, "--export", fingerprint)
        return Triple(fingerprint, privateKey.readText(), publicKey)
    } finally {
        run(listOf("gpgconf", "--homedir", home.invariantSeparatorsPath, "--kill", "all"))
        home.deleteRecursively()
    }
}

/** Copies a ZIP with one change to its entries. */
fun changedZip(source: File, name: String, change: (MutableMap<String, ByteArray>) -> Unit): File {
    val entries = ZipFile(source).use { zip -> zip.entries().asSequence().associateTo(linkedMapOf()) { entry -> entry.name to zip.getInputStream(entry).use { it.readBytes() } } }
    change(entries)
    return work.resolve(name).also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }
}

try {
    val library = "com/example/lib/1.0"
    val files = work.resolve("files")
    listOf("lib-1.0.jar", "lib-1.0.pom").forEach { name ->
        listOf("", ".md5", ".sha1").forEach { ending -> files.resolve("$library/$name$ending").apply { parentFile.mkdirs() }.writeText("content of $name$ending") }
    }
    val manifest = work.resolve("files.sha256")
    manifest.writeText(files.walk().filter { it.isFile }.map { "${sha256(it)}  ${it.relativeTo(files).invariantSeparatorsPath}\n" }.sortedBy { it.substringAfter("  ") }.joinToString(""))
    val digest = sha256(manifest)
    val approved = arrayOf("--manifest", manifest.path, "--manifest-digest", digest)

    val (fingerprint, privateKey, publicKey) = makeKey("pass word")
    val (otherFingerprint, _, otherPublicKey) = makeKey("other")
    val signing = mapOf("SIGNING_KEY" to privateKey, "SIGNING_KEY_PASSWORD" to "pass word")
    val zip = work.resolve("bundle.zip")
    fun sign(key: String = fingerprint, published: File = publicKey, folder: File = files, manifestDigest: String = digest) = script(
        "sign", "--files", folder.path, "--manifest", manifest.path, "--manifest-digest", manifestDigest, "--fingerprint", key, "--public-key", published.path, "--zip", zip.path,
        environment = signing,
    )

    expect("signing another key than expected fails", sign(key = otherFingerprint), passes = false, "The signing key is not $otherFingerprint")
    expect("a published key that is not the signing key fails", sign(published = otherPublicKey), passes = false, "The published key is not $fingerprint")
    expect("another manifest than the approved one fails", sign(manifestDigest = "0".repeat(64)), passes = false, "The manifest is not the approved one")
    val changed = work.resolve("changed").also { files.copyRecursively(it) }
    changed.resolve("$library/lib-1.0.jar").writeText("other")
    changed.resolve("$library/extra.jar").writeText("extra")
    expect("changed and extra files are not signed", sign(folder = changed), passes = false, "changed: $library/lib-1.0.jar%0Anot expected: $library/extra.jar")
    check(!zip.exists()) { "A refused bundle was written" }
    val signed = sign()
    expect("the approved files are signed", signed, passes = true, "Signed 2 files; the bundle holds 8 files")
    expect("signing names the hash of the ZIP", signed, passes = true, "zip-digest=${sha256(zip)}")

    fun checkZip(file: File, zipDigest: String = sha256(file)) = script("check", "--zip", file.path, "--zip-digest", zipDigest, *approved)
    expect("the signed bundle passes", checkZip(zip), passes = true, "The bundle holds the 6 approved files and 2 signatures")
    val forged = changedZip(zip, "forged.zip") { it["$library/lib-1.0.jar.asc"] = "not a signature".encodeToByteArray() }
    expect("a replaced signature fails", checkZip(forged, zipDigest = sha256(zip)), passes = false, "The ZIP is not the signed one")
    val tampered = changedZip(zip, "tampered.zip") { it["$library/lib-1.0.jar"] = "other".encodeToByteArray() }
    expect("a changed file fails", checkZip(tampered), passes = false, "changed: $library/lib-1.0.jar")
    val extra = changedZip(zip, "extra.zip") { it["$library/extra.jar"] = "extra".encodeToByteArray() }
    expect("an extra file fails", checkZip(extra), passes = false, "not expected: $library/extra.jar")
    val unsigned = changedZip(zip, "unsigned.zip") { it.remove("$library/lib-1.0.pom.asc") }
    expect("a missing signature fails", checkZip(unsigned), passes = false, "missing: $library/lib-1.0.pom.asc")

    // Two targets prepared one library each, both twice.
    fun prepared(folder: String, target: String, name: String, secondContent: String = "content of $name", change: (File) -> Unit = {}) {
        listOf("first" to "content of $name", "second" to secondContent).forEach { (copy, content) ->
            val bundle = work.resolve("$folder/$copy/$target")
            val path = "com/example/$name/1.0/$name-1.0.pom"
            val file = bundle.resolve("files/$path").apply { parentFile.mkdirs() }
            file.writeText(content)
            bundle.resolve("files.sha256").writeText("${sha256(file)}  $path\n")
            change(file)
        }
    }
    fun publication(name: String, producer: String) = """{"coordinates":"com.example:$name:1.0","module":":$name","producer":"$producer"}"""
    val plan = work.resolve("plan.json")
    plan.writeText(
        """{"schemaVersion":1,"releases":[{"id":"lib","version":"1.0","tag":"lib/v1.0","publications":[${publication("lib", "core")}],"distributions":[]},""" +
            """{"id":"mod","version":"1.0","tag":"mod/v1.0","publications":[${publication("mod-api", "game-a")}],""" +
            """"distributions":[{"target":"game-a","platform":"minecraft","attributes":{}},{"target":"game-b","platform":"minecraft","attributes":{}}]}],""" +
            """"skipped":[{"id":"rules","version":"1.0-SNAPSHOT","reason":"version in development"}]}""",
    )
    fun merge(folder: String) = script(
        "merge", "--plan", plan.path, "--first", work.resolve("$folder/first").path, "--second", work.resolve("$folder/second").path,
        "--to", work.resolve("$folder-merged").path,
    )
    prepared("complete", "core", "lib")
    prepared("complete", "game-a", "mod-api")
    prepared("complete", "game-old", "old-api")
    val merged = merge("complete")
    expect("the files of every target are joined", merged, passes = true, "Joined 2 files of 2 publications")
    expect("joining names the hash of the manifest", merged, passes = true, "manifest-digest=${sha256(work.resolve("complete-merged/files.sha256"))}")
    check(work.resolve("complete-merged/files/com/example/mod-api/1.0/mod-api-1.0.pom").readText() == "content of mod-api") { "A joined file has other content" }
    prepared("incomplete", "core", "lib")
    expect("a target without its files fails", merge("incomplete"), passes = false, "The first build of game-a is missing")
    prepared("unplanned", "core", "lib")
    prepared("unplanned", "game-a", "other-api")
    expect("another publication than planned fails", merge("unplanned"), passes = false, "not expected [com.example:other-api:1.0], missing [com.example:mod-api:1.0]")
    prepared("different", "core", "lib", secondContent = "other")
    expect("two builds that differ fail", merge("different"), passes = false, "The two builds of core differ: [com/example/lib/1.0/lib-1.0.pom]")
    prepared("repeated", "core", "lib")
    prepared("repeated", "game-a", "lib")
    expect("files another target should prepare fail", merge("repeated"), passes = false, "The files of game-a do not match the plan: not expected [com.example:lib:1.0]")
    prepared("altered", "core", "lib") { it.writeText("other") }
    expect("a file that changed after it was prepared fails", merge("altered"), passes = false, "changed: com/example/lib/1.0/lib-1.0.pom")

    val answers = mutableMapOf<String, ArrayDeque<Pair<Int, String>>>()
    val requests = CopyOnWriteArrayList<String>()
    val bodies = CopyOnWriteArrayList<ByteArray>()
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/") { exchange ->
        val path = exchange.requestURI.path
        requests += "${exchange.requestMethod} ${exchange.requestURI} ${exchange.requestHeaders.getFirst("Authorization")}"
        bodies += exchange.requestBody.readAllBytes()
        // The last answer for a path is given again and again.
        val (code, text) = answers[path]?.let { if (it.size > 1) it.removeFirst() else it.first() } ?: (404 to "no answer for $path")
        val bytes = text.encodeToByteArray()
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
    server.start()
    try {
        val address = "http://127.0.0.1:${server.address.port}"
        fun answer(path: String, vararg texts: Pair<Int, String>) = answers.set(path, ArrayDeque(texts.toList()))

        val deployment = "28570f16-da32-4c14-bd2e-c1acc0782365"
        val central = mapOf("MAVEN_CENTRAL_USERNAME" to "user", "MAVEN_CENTRAL_PASSWORD" to "secret")
        fun upload(zipDigest: String = sha256(zip), limit: String = "1", environment: Map<String, String> = central) = script(
            "upload", "--zip", zip.path, "--zip-digest", zipDigest, "--name", "libraries-1", "--api", address, "--poll-seconds", "0", "--limit-minutes", limit,
            environment = environment,
        )
        fun state(name: String) = 200 to """{"deploymentId":"$deployment","deploymentState":"$name","errors":{"lib":["bad"]}}"""
        answer("/api/v1/publisher/upload", 201 to deployment)
        answer("/api/v1/publisher/status", state("PENDING"), 500 to "", state("VALIDATED"))
        expect("another ZIP than the signed one is not uploaded", upload(zipDigest = "0".repeat(64)), passes = false, "The ZIP is not the signed one")
        check(requests.isEmpty()) { "A refused ZIP was uploaded: $requests" }
        expect("a validated upload passes and lists the libraries", upload(), passes = true, "- `com.example:lib:1.0`")
        val expectedRequest = "POST /api/v1/publisher/upload?publishingType=USER_MANAGED&name=libraries-1 Bearer dXNlcjpzZWNyZXQ="
        check(requests.first() == expectedRequest) { "Unexpected upload request: ${requests.first()}" }
        check(zip.readBytes().decodeToString() in bodies.first().decodeToString()) { "The uploaded form does not hold the ZIP" }
        answer("/api/v1/publisher/status", state("FAILED"))
        expect("a refused bundle fails with the reasons", upload(), passes = false, "Maven Central refused the bundle: {\"lib\":[\"bad\"]}")
        answer("/api/v1/publisher/status", state("VALIDATING"))
        expect("waiting ends at the limit", upload(limit = "0"), passes = false, "The deployment $deployment was not validated in time")
        expect("GitHub is told to hide the token", upload(limit = "0", environment = central + ("GITHUB_ACTIONS" to "true")), passes = false, "::add-mask::dXNlcjpzZWNyZXQ=")
        answer("/api/v1/publisher/upload", 502 to "bad gateway")
        expect("an unclear upload names the deployment to look for", upload(), passes = false, "Look for the deployment \"libraries-1\"")

        val targets = work.resolve("targets.json")
        targets.writeText("""{"include":[{"target":"core","javaToolchains":[17]},{"target":"game-a","javaToolchains":[17,21]},{"target":"game-b","javaToolchains":[21]}]}""")
        val selected = work.resolve("selected.json")
        fun select(libTags: String, modTags: String): Outcome {
            selected.delete()
            answer("/repos/o/r/git/matching-refs/tags/lib/v1.0", 200 to libTags)
            answer("/repos/o/r/git/matching-refs/tags/mod/v1.0", 200 to modTags)
            return script(
                "select", "--plan", plan.path, "--targets", targets.path, "--repository", "o/r", "--output", selected.path, "--api", address,
                environment = mapOf("GITHUB_TOKEN" to "token"),
            )
        }
        val everything = select("[]", """[{"ref":"refs/tags/mod/v1.0.1"}]""")
        expect(
            "each planned target gets a job",
            everything,
            passes = true,
            """producers={"include":[{"target":"core","javaToolchains":[17]},{"target":"game-a","javaToolchains":[17,21]}]}""",
        )
        expect(
            "every loader is checked",
            everything,
            passes = true,
            """checks={"include":[{"target":"core","javaToolchains":[17],"task":"verifyLibraryBundle"},""" +
                """{"target":"game-a","javaToolchains":[17,21],"task":"verifyMinecraftApiBundle"},{"target":"game-b","javaToolchains":[21],"task":"verifyMinecraftApiBundle"}]}""",
        )
        val modOnly = select("""[{"ref":"refs/tags/lib/v1.0"}]""", "[]")
        expect("a line with its tag is left out", modOnly, passes = true, """producers={"include":[{"target":"game-a","javaToolchains":[17,21]}]}""")
        check("com.example:lib:1.0" !in selected.readText() && "already released" in selected.readText()) { "The selected plan is wrong: ${selected.readText()}" }
        expect(
            "a plan without anything left fails",
            select("""[{"ref":"refs/tags/lib/v1.0"}]""", """[{"ref":"refs/tags/mod/v1.0"}]"""),
            passes = false,
            "Nothing to release",
        )
        check(!selected.exists()) { "A plan without releases was written" }

        val commit = "a".repeat(40)
        fun runs(conclusion: String = "success", branch: String = "main", attempt: Int = 1) = 200 to """{"workflow_runs":[{"id":7,"name":"CI","run_number":3,"run_attempt":$attempt,"head_sha":"$commit","head_branch":"$branch","event":"push","status":"completed","conclusion":"$conclusion","html_url":"url"},""" +
            """{"id":6,"name":"CI","run_number":2,"run_attempt":1,"head_sha":"$commit","head_branch":"main","event":"push","status":"completed","conclusion":"failure","html_url":"old"}]}"""
        fun jobs(vararg jobs: Pair<String, String>, total: Int = jobs.size) = 200 to """{"total_count":$total,"jobs":[${jobs.joinToString(",") { (name, conclusion) -> """{"name":"$name","conclusion":"$conclusion"}""" }}]}"""
        fun requireCi(run: Pair<Int, String>, firstJobs: Pair<Int, String>): Outcome {
            answer("/repos/o/r/actions/workflows/ci.yml/runs", run)
            answer("/repos/o/r/actions/runs/7/attempts/1/jobs", firstJobs)
            // What GitHub lists once the run is repeated: never to be read.
            answer("/repos/o/r/actions/runs/7/jobs", jobs("CI result" to "success"))
            return script("require-ci", "--repository", "o/r", "--commit", commit, "--workflows", "ci.yml", "--api", address, environment = mapOf("GITHUB_TOKEN" to "token"))
        }
        val complete = jobs("Verify" to "success", "CI result" to "success")
        expect("a complete run passes", requireCi(runs(), complete), passes = true, "ci.yml passed with 2 jobs")
        expect("a failed run fails", requireCi(runs(conclusion = "failure"), complete), passes = false, "ci.yml: completed, failure")
        expect("a repeated run fails, because its list of jobs may be incomplete", requireCi(runs(attempt = 2), jobs("CI result" to "success")), passes = false, "ci.yml was repeated")
        expect("a run on another branch does not count", requireCi(runs(branch = "topic"), complete), passes = false, "ci.yml: completed, failure (old)")
        expect("a skipped job fails", requireCi(runs(), jobs("Verify" to "skipped", "CI result" to "success")), passes = false, "ci.yml did not run everything: [Verify: skipped]")
        expect("a run without its result job fails", requireCi(runs(), jobs("Verify" to "success")), passes = false, "ci.yml has no result job")
        expect("an incomplete list of jobs fails", requireCi(runs(), jobs("CI result" to "success", total = 2)), passes = false, "only 1 were listed")
        expect("a commit without a run fails", requireCi(200 to """{"workflow_runs":[]}""", complete), passes = false, "ci.yml has not run on $commit on main")
    } finally {
        server.stop(0)
    }
} finally {
    work.deleteRecursively()
}

if (failures.isNotEmpty()) {
    println("${failures.size} case(s) failed")
    exitProcess(1)
}
println("All cases passed")
