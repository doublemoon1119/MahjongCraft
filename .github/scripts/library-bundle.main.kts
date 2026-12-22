#!/usr/bin/env kotlin
@file:Import("json-support.main.kts")

// Turns the unsigned library files Gradle prepared into a bundle for Maven Central. Signing happens here and not in
// Gradle, so no build plugin or dependency ever runs next to the signing key.
//
// The manifest is the files.sha256 that prepareLibraryBundle writes: one line `<SHA-256>  <path>` for each unsigned file.
// Its own SHA-256 identifies the approved files; every later step takes it and refuses anything else.
//
// Usage: kotlin library-bundle.main.kts <command> --name value ...
//
// require-ci  Fails unless every given workflow passed on the commit on main in its first attempt without skipping a job.
//             --repository <owner/name> --commit <SHA> --workflows <file,file>; GITHUB_TOKEN
// select      Leaves the version lines that already have their tag out of the release plan of writeReleasePlan, and lists
//             the jobs for the rest. Fails when nothing is left.
//             --plan <file> --targets <matrix of writeCiTargetMatrix> --repository <owner/name> --output <file>; GITHUB_TOKEN
// merge       Compares two builds and joins the files of the plan's targets into one folder. Fails unless both builds are
//             identical and hold exactly the planned publications. Folders of other targets are ignored: they are left from
//             an earlier attempt with another plan.
//             --plan <file> --first <folder with one prepared folder for each target> --second <folder> --to <folder>
// sign        Signs the files, checks each signature with the published public key and writes the ZIP.
//             --files <folder> --manifest <file> --manifest-digest <SHA-256> --fingerprint <key> --public-key <URL or file>
//             --zip <file>; SIGNING_KEY, SIGNING_KEY_PASSWORD
// check       Checks that a ZIP is the one sign wrote and holds exactly the approved files and one signature for each.
//             --zip <file> --zip-digest <SHA-256> --manifest <file> --manifest-digest <SHA-256>
// upload      Uploads the ZIP for validation and waits for the result. It never publishes.
//             --zip <file> --zip-digest <SHA-256> --name <deployment name>; MAVEN_CENTRAL_USERNAME, MAVEN_CENTRAL_PASSWORD
//
// select writes the outputs producers and checks: job matrices with the target, its JDKs and, for a check, the Gradle task
// that tests its files. merge writes the output manifest-digest. sign writes the output zip-digest: the hash of the ZIP
// whose signatures it verified. For tests, --api replaces the server's address and --poll-seconds and --limit-minutes the
// waiting times of upload.

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Duration
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.system.exitProcess

/** Endings of the files that need no signature. */
val checksumEndings = listOf(".md5", ".sha1")

/** Time stamp of every ZIP entry, so that the ZIP depends only on the files in it. */
val entryTime: java.time.LocalDateTime = java.time.LocalDateTime.of(1980, 2, 1, 0, 0)

/** Reads `--name value` pairs. */
fun options(arguments: List<String>): Map<String, String> {
    require(arguments.size % 2 == 0) { "Expected --name value pairs: $arguments" }
    return arguments.chunked(2).associate { (name, value) ->
        require(name.startsWith("--")) { "Expected an option name: $name" }
        name.removePrefix("--") to value
    }
}

fun Map<String, String>.required(name: String): String = requireNotNull(this[name]?.takeIf { it.isNotBlank() }) { "--$name is missing" }

fun secret(name: String): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: error("$name is not set")

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** Appends text to a file GitHub Actions names in the environment; prints it when run elsewhere. */
fun appendTo(variable: String, text: String) {
    val file = System.getenv(variable)
    if (file.isNullOrEmpty()) println(text) else File(file).appendText("$text\n")
}

/** Reads the approved manifest as path to SHA-256. */
fun approvedFiles(options: Map<String, String>): Map<String, String> {
    val bytes = File(options.required("manifest")).readBytes()
    val expected = options.required("manifest-digest")
    check(sha256(bytes) == expected) { "The manifest is not the approved one: its SHA-256 is ${sha256(bytes)}, expected $expected" }
    return parseManifest(bytes)
}

/** Reads the lines of a manifest as path to SHA-256. */
fun parseManifest(bytes: ByteArray): Map<String, String> {
    val files = bytes.decodeToString().lines().filter { it.isNotEmpty() }.map { line ->
        val match = checkNotNull(Regex("([0-9a-f]{64}) {2}(\\S+)").matchEntire(line)) { "Unexpected line in the manifest: $line" }
        match.groupValues[2] to match.groupValues[1]
    }
    check(files.isNotEmpty() && files.map { it.first }.distinct().size == files.size) { "The manifest is empty or names a file twice" }
    return files.toMap()
}

/** The approved files that need a signature. */
fun Map<String, String>.payload(): List<String> = keys.filter { path -> checksumEndings.none(path::endsWith) }.sorted()

/** Fails unless the files are exactly the expected ones, each with the approved content. */
fun checkInventory(approved: Map<String, String>, actual: Map<String, ByteArray>, signed: Boolean) {
    val expected = approved.keys + if (signed) approved.payload().map { "$it.asc" } else emptyList()
    val problems = (expected - actual.keys).map { "missing: $it" } + (actual.keys - expected).map { "not expected: $it" } +
        approved.filter { (path, digest) -> actual[path]?.let(::sha256)?.equals(digest) == false }.keys.map { "changed: $it" } +
        actual.filter { (path, bytes) -> path.endsWith(".asc") && bytes.isEmpty() }.keys.map { "empty: $it" }
    check(problems.isEmpty()) { "The files are not the approved ones:\n${problems.sorted().joinToString("\n")}" }
}

/** Reads a ZIP and fails unless it is the one with the given SHA-256. */
fun approvedZip(options: Map<String, String>): ByteArray {
    val bytes = File(options.required("zip")).readBytes()
    val expected = options.required("zip-digest")
    check(sha256(bytes) == expected) { "The ZIP is not the signed one: its SHA-256 is ${sha256(bytes)}, expected $expected" }
    return bytes
}

/** Reads a folder as path to content. */
fun readFolder(folder: File): Map<String, ByteArray> = folder.walk().filter { it.isFile }.associate { it.relativeTo(folder).invariantSeparatorsPath to it.readBytes() }

/** Runs gpg with its own home folder and returns its output; fails when gpg does. */
fun gpg(home: File, vararg arguments: String, input: ByteArray = ByteArray(0)): String {
    val process = ProcessBuilder("gpg", "--homedir", home.invariantSeparatorsPath, "--batch", "--no-tty", *arguments).redirectErrorStream(true).start()
    process.outputStream.use { it.write(input) }
    val output = process.inputStream.readAllBytes().decodeToString()
    check(process.waitFor() == 0) { "gpg ${arguments.first()} failed:\n$output" }
    return output
}

/** Gives the block a gpg home folder that is deleted afterwards, together with the agent that serves it. */
fun <T> withGpgHome(block: (File) -> T): T {
    val home = Files.createTempDirectory("mc-gpg").toFile()
    home.setReadable(false, false)
    home.setReadable(true, true)
    home.setWritable(false, false)
    home.setWritable(true, true)
    home.setExecutable(false, false)
    home.setExecutable(true, true)
    try {
        return block(home)
    } finally {
        runCatching { ProcessBuilder("gpgconf", "--homedir", home.invariantSeparatorsPath, "--kill", "all").start().waitFor() }
        home.deleteRecursively()
    }
}

/** The fingerprints of the primary keys in a gpg home folder. */
fun primaryKeys(home: File): List<String> = gpg(home, "--with-colons", "--list-keys").lines()
    .zipWithNext()
    .filter { (key, _) -> key.startsWith("pub:") }
    .map { (_, fingerprint) -> fingerprint.split(":")[9] }

val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL).build()

fun requestTo(address: String): HttpRequest.Builder = HttpRequest.newBuilder(URI(address)).timeout(Duration.ofMinutes(10))

fun send(request: HttpRequest): HttpResponse<String> = http.send(request, HttpResponse.BodyHandlers.ofString())

fun signBundle(options: Map<String, String>) {
    val approved = approvedFiles(options)
    val files = readFolder(File(options.required("files")))
    checkInventory(approved, files, signed = false)
    val fingerprint = options.required("fingerprint")
    val source = options.required("public-key")
    val publicKey = if (source.startsWith("https://")) {
        val response = send(requestTo(source).build())
        check(response.statusCode() == 200) { "The public key could not be fetched from $source: ${response.statusCode()}" }
        response.body()
    } else {
        File(source).readText()
    }
    val work = Files.createTempDirectory("mc-sign").toFile()
    try {
        files.forEach { (path, bytes) -> work.resolve(path).apply { parentFile.mkdirs() }.writeBytes(bytes) }
        withGpgHome { home ->
            gpg(home, "--import", input = secret("SIGNING_KEY").encodeToByteArray())
            check(primaryKeys(home) == listOf(fingerprint)) { "The signing key is not $fingerprint" }
            approved.payload().forEach { path ->
                val file = work.resolve(path).invariantSeparatorsPath
                gpg(
                    home,
                    "--pinentry-mode", "loopback", "--passphrase-fd", "0", "--local-user", fingerprint, "--digest-algo", "SHA512",
                    "--armor", "--output", "$file.asc", "--detach-sign", file,
                    input = secret("SIGNING_KEY_PASSWORD").encodeToByteArray(),
                )
            }
        }
        // A home folder without the private key, so only what everyone can download decides whether a signature is valid.
        withGpgHome { home ->
            gpg(home, "--import", input = publicKey.encodeToByteArray())
            check(primaryKeys(home) == listOf(fingerprint)) { "The published key is not $fingerprint" }
            approved.payload().forEach { path ->
                val file = work.resolve(path).invariantSeparatorsPath
                val valid = gpg(home, "--status-fd", "1", "--verify", "$file.asc", file).lines().singleOrNull { "[GNUPG:] VALIDSIG " in it }
                check(valid?.trim()?.endsWith(fingerprint) == true) { "The signature of $path is not from $fingerprint" }
            }
        }
        val signed = readFolder(work)
        checkInventory(approved, signed, signed = true)
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            signed.toSortedMap().forEach { (path, content) ->
                zip.putNextEntry(ZipEntry(path).apply { timeLocal = entryTime })
                zip.write(content)
                zip.closeEntry()
            }
        }
        File(options.required("zip")).writeBytes(bytes.toByteArray())
        println("Signed ${approved.payload().size} files; the bundle holds ${signed.size} files, ${bytes.size()} bytes")
        appendTo("GITHUB_OUTPUT", "zip-digest=${sha256(bytes.toByteArray())}")
    } finally {
        work.deleteRecursively()
    }
}

fun checkBundle(options: Map<String, String>) {
    val approved = approvedFiles(options)
    approvedZip(options)
    val entries = ZipFile(File(options.required("zip"))).use { zip ->
        val entries = zip.entries().asSequence().toList()
        check(entries.map { it.name }.distinct().size == entries.size) { "The ZIP names a file twice" }
        entries.associate { entry -> entry.name to zip.getInputStream(entry).use { it.readBytes() } }
    }
    checkInventory(approved, entries, signed = true)
    println("The bundle holds the ${approved.size} approved files and ${approved.payload().size} signatures")
}

/** Asks the GitHub API and returns the JSON value it answers with. */
fun github(options: Map<String, String>, path: String): Any? {
    val address = "${options["api"] ?: "https://api.github.com"}/repos/${options.required("repository")}/$path"
    val response = send(requestTo(address).header("Authorization", "Bearer ${secret("GITHUB_TOKEN")}").header("Accept", "application/vnd.github+json").build())
    check(response.statusCode() == 200) { "GitHub answered ${response.statusCode()} to $path" }
    return parseJson(response.body())
}

fun requireCi(options: Map<String, String>) {
    val commit = options.required("commit")
    val problems = options.required("workflows").split(",").mapNotNull { workflow ->
        val runs = objects((github(options, "actions/workflows/$workflow/runs?head_sha=$commit&branch=main&per_page=100") as Map<*, *>)["workflow_runs"])
        val run = runs.filter { it["head_sha"] == commit && it["head_branch"] == "main" && it["event"] in setOf("push", "workflow_dispatch") }
            .maxByOrNull { it["run_number"] as Long } ?: return@mapNotNull "$workflow has not run on $commit on main"
        val address = run["html_url"]
        if (run["status"] != "completed" || run["conclusion"] != "success") return@mapNotNull "$workflow: ${run["status"]}, ${run["conclusion"]} ($address)"
        // GitHub does not promise that the jobs of a repeated attempt include those that were not repeated. The jobs are read
        // from the first attempt by its number, in case the run is repeated in this moment.
        if (run["run_attempt"] != 1L) return@mapNotNull "$workflow was repeated. Start the workflow by hand on main to run every job in one attempt ($address)"
        val answer = github(options, "actions/runs/${run["id"]}/attempts/1/jobs?per_page=100") as Map<*, *>
        val jobs = objects(answer["jobs"])
        val unfinished = jobs.filter { it["conclusion"] != "success" }.map { "${it["name"]}: ${it["conclusion"]}" }
        when {
            answer["total_count"] != jobs.size.toLong() -> "$workflow has ${answer["total_count"]} jobs, but only ${jobs.size} were listed"
            jobs.none { it["name"] == "${run["name"]} result" } -> "$workflow has no result job ($address)"
            unfinished.isNotEmpty() -> "$workflow did not run everything: $unfinished. Start the workflow by hand on main to run every job ($address)"
            else -> null.also { println("$workflow passed with ${jobs.size} jobs: $address") }
        }
    }
    check(problems.isEmpty()) { problems.joinToString("\n") }
}

/** The objects in a JSON array. */
fun objects(value: Any?): List<Map<*, *>> = (value as List<*>).map { it as Map<*, *> }

/** Reads a release plan. */
fun readPlan(options: Map<String, String>): Map<*, *> {
    val plan = parseJson(File(options.required("plan")).readText()) as Map<*, *>
    check(plan["schemaVersion"] == 1L) { "Unknown version of the release plan: ${plan["schemaVersion"]}" }
    return plan
}

fun selectReleases(options: Map<String, String>) {
    val plan = readPlan(options)
    val (released, open) = objects(plan["releases"]).partition { release ->
        // GitHub answers with every tag that starts with the name.
        objects(github(options, "git/matching-refs/tags/${release["tag"]}")).any { it["ref"] == "refs/tags/${release["tag"]}" }
    }
    released.forEach { println("${it["tag"]} exists, so ${it["id"]} ${it["version"]} is already released") }
    check(open.isNotEmpty()) { "Nothing to release: every version is in development or already has its tag" }

    val toolchains = objects((parseJson(File(options.required("targets")).readText()) as Map<*, *>)["include"]).associate { it["target"] to it["javaToolchains"] }
    fun job(target: Any?, vararg more: Pair<String, String>): Map<String, Any?> = mapOf("target" to target, "javaToolchains" to checkNotNull(toolchains[target]) { "The target $target is not in the target matrix" }) + more
    val producers = open.flatMap { objects(it["publications"]) }.map { it["producer"].toString() }.distinct().sorted()
    val libraries = listOf("core").filter { it in producers }.map { job(it, "task" to "verifyLibraryBundle") }
    val minecraft = open.filter { objects(it["publications"]).isNotEmpty() }.flatMap { objects(it["distributions"]) }.filter { it["platform"] == "minecraft" }
        .map { job(it["target"], "task" to "verifyMinecraftApiBundle") }
    check(libraries.isNotEmpty() || minecraft.isNotEmpty()) { "The planned releases have no files that can be tested" }

    val skipped = objects(plan["skipped"]) + released.map { mapOf("id" to it["id"], "version" to it["version"], "reason" to "already released") }
    File(options.required("output")).writeText(toJson(mapOf("schemaVersion" to 1L, "releases" to open, "skipped" to skipped)) + "\n")
    appendTo("GITHUB_OUTPUT", "producers=${toJson(mapOf("include" to producers.map { job(it) }))}")
    appendTo("GITHUB_OUTPUT", "checks=${toJson(mapOf("include" to libraries + minecraft))}")
    appendTo("GITHUB_STEP_SUMMARY", "## Release plan\n\n${open.joinToString("\n") { "- `${it["tag"]}`: ${objects(it["publications"]).size} publications" }}\n")
}

fun mergeBundles(options: Map<String, String>) {
    val publications = objects(readPlan(options)["releases"]).flatMap { objects(it["publications"]) }
    val target = File(options.required("to"))
    check(!target.exists()) { "$target already exists" }
    val merged = sortedMapOf<String, String>()
    val contents = mutableMapOf<String, ByteArray>()
    publications.groupBy { it["producer"].toString() }.toSortedMap().forEach { (producer, assigned) ->
        val (first, second) = listOf("first", "second").map { copy ->
            val bundle = File(options.required(copy)).resolve(producer)
            check(bundle.resolve("files.sha256").isFile) { "The $copy build of $producer is missing" }
            val approved = parseManifest(bundle.resolve("files.sha256").readBytes())
            approved to readFolder(bundle.resolve("files")).also { checkInventory(approved, it, signed = false) }
        }
        val (approved, files) = first
        val different = (approved.keys + second.first.keys).filter { approved[it] != second.first[it] }
        check(different.isEmpty()) { "The two builds of $producer differ: ${different.sorted()}" }
        val planned = assigned.map { it["coordinates"].toString() }.toSortedSet()
        val prepared = approved.keys.map(::coordinatesOf).toSortedSet()
        check(prepared == planned) { "The files of $producer do not match the plan: not expected ${prepared - planned}, missing ${planned - prepared}" }
        merged += approved
        contents += files
    }
    contents.forEach { (path, bytes) -> target.resolve("files/$path").apply { parentFile.mkdirs() }.writeBytes(bytes) }
    val manifest = merged.entries.joinToString("") { (path, digest) -> "$digest  $path\n" }.encodeToByteArray()
    target.resolve("files.sha256").writeBytes(manifest)
    println("Joined ${merged.size} files of ${publications.size} publications")
    appendTo("GITHUB_OUTPUT", "manifest-digest=${sha256(manifest)}")
}

/** The coordinates a file belongs to, from its path in a Maven repository. */
fun coordinatesOf(path: String): String {
    val folders = path.split("/").dropLast(1)
    return "${folders.dropLast(2).joinToString(".")}:${folders.takeLast(2).joinToString(":")}"
}

/** The published coordinates in a bundle, from the paths of its POM files. */
fun coordinates(zip: File): List<String> = ZipFile(zip).use { file ->
    file.entries().asSequence().map { it.name }.filter { it.endsWith(".pom") }.map(::coordinatesOf).sorted().toList()
}

fun uploadBundle(options: Map<String, String>) {
    val file = File(options.required("zip"))
    val content = approvedZip(options)
    val expected = sha256(content)
    val name = options.required("name")
    val libraries = coordinates(file)
    val api = "${options["api"] ?: "https://central.sonatype.com"}/api/v1/publisher"
    val token = Base64.getEncoder().encodeToString("${secret("MAVEN_CENTRAL_USERNAME")}:${secret("MAVEN_CENTRAL_PASSWORD")}".encodeToByteArray())
    // GitHub hides the two secrets in the log, but not what is made of them, and an answer could repeat it.
    if (System.getenv("GITHUB_ACTIONS") == "true") println("::add-mask::$token")
    appendTo("GITHUB_STEP_SUMMARY", "## $name\n\n- SHA-256 of the ZIP: `$expected`\n- Size: ${content.size} bytes\n\n${libraries.size} libraries:\n\n${libraries.joinToString("\n") { "- `$it`" }}\n")
    val boundary = "mahjongcraft-${expected.take(32)}"
    val head = "--$boundary\r\nContent-Disposition: form-data; name=\"bundle\"; filename=\"${file.name}\"\r\nContent-Type: application/octet-stream\r\n\r\n"
    val body = head.encodeToByteArray() + content + "\r\n--$boundary--\r\n".encodeToByteArray()
    val unclear = "Look for the deployment \"$name\" in the Central Portal before uploading again"
    val upload = requestTo("$api/upload?publishingType=USER_MANAGED&name=${URLEncoder.encode(name, Charsets.UTF_8)}")
        .header("Authorization", "Bearer $token")
        .header("Content-Type", "multipart/form-data; boundary=$boundary")
        .POST(HttpRequest.BodyPublishers.ofByteArray(body))
        .build()
    val answer = try {
        send(upload)
    } catch (failure: IOException) {
        throw IllegalStateException("The result of the upload is unknown: $failure. $unclear", failure)
    }
    val deployment = answer.body().trim()
    check(answer.statusCode() == 201 && Regex("[0-9a-f-]{36}").matches(deployment)) { "The upload was answered with ${answer.statusCode()}: $deployment. $unclear" }
    appendTo("GITHUB_STEP_SUMMARY", "- Deployment: `$deployment`")
    println("Uploaded as $deployment")
    val pause = Duration.ofSeconds((options["poll-seconds"] ?: "15").toLong())
    val deadline = System.nanoTime() + Duration.ofMinutes((options["limit-minutes"] ?: "30").toLong()).toNanos()
    while (true) {
        // A failed question says nothing about the deployment, so it is asked again until the deadline.
        val status = try {
            send(requestTo("$api/status?id=$deployment").header("Authorization", "Bearer $token").POST(HttpRequest.BodyPublishers.noBody()).build()).takeIf { it.statusCode() == 200 }
        } catch (failure: IOException) {
            null.also { println("The state could not be read: $failure") }
        }
        val state = status?.let { parseJson(it.body()) as Map<*, *> }
        println("State: ${state?.get("deploymentState")}")
        when (state?.get("deploymentState")) {
            "VALIDATED" -> {
                appendTo("GITHUB_STEP_SUMMARY", "- State: validated. Compare the deployment and the list above in the Central Portal, then publish or drop it there.")
                return
            }
            "FAILED" -> error("Maven Central refused the bundle: ${toJson(state["errors"])}")
            "PUBLISHING", "PUBLISHED" -> error("The deployment $deployment is being published, although this workflow only validates")
        }
        check(System.nanoTime() < deadline) { "The deployment $deployment was not validated in time; its state is in the Central Portal" }
        Thread.sleep(pause.toMillis())
    }
}

try {
    require(args.isNotEmpty()) { "Name a command" }
    val options = options(args.drop(1))
    when (val command = args.first()) {
        "require-ci" -> requireCi(options)
        "select" -> selectReleases(options)
        "merge" -> mergeBundles(options)
        "sign" -> signBundle(options)
        "check" -> checkBundle(options)
        "upload" -> uploadBundle(options)
        else -> throw IllegalArgumentException("Unknown command: $command")
    }
} catch (invalid: IllegalArgumentException) {
    println("::error::${invalid.message?.replace("\n", "%0A")}")
    exitProcess(1)
} catch (invalid: IllegalStateException) {
    println("::error::${invalid.message?.replace("\n", "%0A")}")
    exitProcess(1)
}
