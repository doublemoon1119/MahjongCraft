#!/usr/bin/env kotlinr
@file:Import("json-support.main.kts", "release-support.main.kts")

// Turns the unsigned library files Gradle prepared into a bundle for Maven Central. Signing happens here and not in
// Gradle, so no build plugin or dependency ever runs next to the signing key.
//
// The manifest is the files.sha256 that prepareLibraryBundle writes: one line `<SHA-256>  <path>` for each unsigned file.
// Its own SHA-256 identifies the approved files; every later step takes it and refuses anything else.
//
// Usage: kotlinr library-bundle.main.kts <command> --name value ...
//
// require-ci  Fails unless every given workflow passed on the commit on the given branch in its first attempt without
//             skipping a job.
//             The newest run of a workflow counts. Finished runs that chose only some of the tests are left out: their
//             result job is named "<workflow name> partial result".
//             --repository <owner/name> --commit <SHA> --workflows <file,file>; GITHUB_TOKEN
// select      Leaves the version lines that already have their tag out of the release plan of writeReleasePlan, and lists
//             the jobs for the rest. Fails when nothing is left, or when a line without its tag is on Maven Central.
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
// upload      Uploads the ZIP for validation and writes the deployment down. Does nothing when it is already written down.
//             It never publishes.
//             --zip <file> --zip-digest <SHA-256> --name <deployment name> --deployment <file>
//             MAVEN_CENTRAL_USERNAME, MAVEN_CENTRAL_PASSWORD
// await       Waits until the deployment has reached a state.
//             --deployment <file> --state <VALIDATED|PUBLISHED>; MAVEN_CENTRAL_USERNAME, MAVEN_CENTRAL_PASSWORD
//
// select writes the outputs builds and checks, job matrices with the target, its JDKs and the Gradle tasks that build or
// test its files, and players, whether the release has files for players. merge writes the output manifest-digest. sign
// writes the output zip-digest: the hash of the ZIP whose signatures it verified. --limit-minutes ends await. For tests,
// --api and --central replace the servers' addresses and --poll-seconds the pause of await.

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.net.http.HttpRequest
import java.nio.file.Files
import java.time.Duration
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Endings of the files that need no signature. */
val checksumEndings = listOf(".md5", ".sha1")

/** Time stamp of every ZIP entry, so that the ZIP depends only on the files in it. */
val entryTime: java.time.LocalDateTime = java.time.LocalDateTime.of(1980, 2, 1, 0, 0)

/** Reads the approved manifest as path to SHA-256. */
fun approvedFiles(options: Map<String, String>): Map<String, String> {
    val bytes = File(options.required("manifest")).readBytes()
    val expected = options.required("manifest-digest")
    check(sha256(bytes) == expected) { "The manifest is not the approved one: its SHA-256 is ${sha256(bytes)}, expected $expected" }
    return parseManifest(bytes)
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

fun requireCi(options: Map<String, String>) {
    val commit = options.required("commit")
    val branch = options.required("branch")

    // GitHub does not promise that the jobs of a repeated attempt include those that were not repeated. The jobs are read
    // from the first attempt by its number, in case the run is repeated in this moment.
    fun firstJobs(run: Map<*, *>) = github(options, "actions/runs/${run["id"]}/attempts/1/jobs?per_page=100") as Map<*, *>
    val problems = options.required("workflows").split(",").mapNotNull { workflow ->
        // The name of a run is its own title where the workflow sets "run-name", so the jobs are named after the workflow.
        val name = (github(options, "actions/workflows/$workflow") as Map<*, *>)["name"]
        val runs = objects((github(options, "actions/workflows/$workflow/runs?head_sha=$commit&branch=${URLEncoder.encode(branch, Charsets.UTF_8)}&per_page=100") as Map<*, *>)["workflow_runs"])
        val (run, answer) = runs.asSequence()
            .filter { it["head_sha"] == commit && it["head_branch"] == branch && it["event"] in setOf("push", "workflow_dispatch") }
            .sortedByDescending { it["run_number"] as Long }
            .map { run -> run to if (run["status"] == "completed") firstJobs(run) else null }
            .firstOrNull { (run, answer) -> answer == null || objects(answer["jobs"]).none { it["name"] == "$name partial result" } }
            ?: return@mapNotNull "$workflow has not run completely on $commit on $branch"
        val address = run["html_url"]
        if (answer == null || run["conclusion"] != "success") return@mapNotNull "$workflow: ${run["status"]}, ${run["conclusion"]} ($address)"
        if (run["run_attempt"] != 1L) return@mapNotNull "$workflow was repeated. Start the workflow by hand on $branch to run every job in one attempt ($address)"
        val jobs = objects(answer["jobs"])
        val unfinished = jobs.filter { it["conclusion"] != "success" }.map { "${it["name"]}: ${it["conclusion"]}" }
        when {
            answer["total_count"] != jobs.size.toLong() -> "$workflow has ${answer["total_count"]} jobs, but only ${jobs.size} were listed"
            jobs.none { it["name"] == "$name result" } -> "$workflow has no result job ($address)"
            unfinished.isNotEmpty() -> "$workflow did not run everything: $unfinished. Start the workflow by hand on $branch to run every job ($address)"
            else -> null.also { println("$workflow passed with ${jobs.size} jobs: $address") }
        }
    }
    check(problems.isEmpty()) { problems.joinToString("\n") }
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
    // A run that stopped between publishing and tagging has to be finished first.
    open.forEach { release ->
        val (group, name, version) = objects(release["publications"]).firstOrNull()?.get("coordinates")?.toString()?.split(":") ?: return@forEach
        val address = "${options["central"] ?: "https://repo1.maven.org/maven2"}/${group.replace('.', '/')}/$name/$version/$name-$version.pom"
        val status = send(requestTo(address).build()).statusCode()
        check(status != 200) { "${release["id"]} $version is on Maven Central, but ${release["tag"]} does not exist. Finish that release first" }
        check(status == 404) { "Maven Central answered $status to $address" }
    }
    val producers = open.flatMap { objects(it["publications"]) }.map { it["producer"].toString() }.toSet()
    val playerTargets = open.flatMap { objects(it["distributions"]) }.map { it["target"].toString() }.toSet()
    val builds = (producers + playerTargets).sorted().map { target ->
        job(target, "tasks" to listOfNotNull("prepareLibraryBundle".takeIf { target in producers }, "collectCiArtifacts".takeIf { target in playerTargets }).joinToString(" "))
    }
    val libraries = listOf("core").filter { it in producers }.map { job(it, "task" to "verifyLibraryBundle") }
    val minecraft = open.filter { objects(it["publications"]).isNotEmpty() }.flatMap { objects(it["distributions"]) }.filter { it["platform"] == "minecraft" }
        .map { job(it["target"], "task" to "verifyMinecraftApiBundle") }
    check(libraries.isNotEmpty() || minecraft.isNotEmpty()) { "The planned releases have no files that can be tested" }

    val skipped = objects(plan["skipped"]) + released.map { mapOf("id" to it["id"], "version" to it["version"], "reason" to "already released") }
    File(options.required("output")).writeText(toJson(mapOf("schemaVersion" to 1L, "releases" to open, "skipped" to skipped)) + "\n")
    appendTo("GITHUB_OUTPUT", "builds=${toJson(mapOf("include" to builds))}")
    appendTo("GITHUB_OUTPUT", "players=${playerTargets.isNotEmpty()}")
    appendTo("GITHUB_OUTPUT", "checks=${toJson(mapOf("include" to libraries + minecraft))}")
    appendTo("GITHUB_STEP_SUMMARY", "## Release plan\n\n${open.joinToString("\n") { "- `${it["tag"]}`: ${objects(it["publications"]).size} publications, ${objects(it["distributions"]).size} files for players" }}\n")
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

/** The address of the publisher API and the header that opens it. */
fun central(options: Map<String, String>): Pair<String, String> {
    val token = Base64.getEncoder().encodeToString("${secret("MAVEN_CENTRAL_USERNAME")}:${secret("MAVEN_CENTRAL_PASSWORD")}".encodeToByteArray())
    // GitHub hides the two secrets in the log, but not what is made of them, and an answer could repeat it.
    if (System.getenv("GITHUB_ACTIONS") == "true") println("::add-mask::$token")
    return "${options["api"] ?: "https://central.sonatype.com"}/api/v1/publisher" to "Bearer $token"
}

/** Reads the deployment `upload` wrote down. */
fun recordedDeployment(record: File): Map<*, *> = parseJson(record.readText()) as Map<*, *>

fun uploadBundle(options: Map<String, String>) {
    val file = File(options.required("zip"))
    val content = approvedZip(options)
    val digest = sha256(content)
    val record = File(options.required("deployment"))
    if (record.isFile) {
        val recorded = recordedDeployment(record)
        check(recorded["zip"] == digest) { "The deployment ${recorded["id"]} holds another ZIP. Drop it in the Central Portal and start a new run" }
        println("Already uploaded as ${recorded["id"]}")
        return
    }
    val name = options.required("name")
    val libraries = coordinates(file)
    val (api, authorization) = central(options)
    appendTo("GITHUB_STEP_SUMMARY", "## $name\n\n- SHA-256 of the ZIP: `$digest`\n- Size: ${content.size} bytes\n\n${libraries.size} libraries:\n\n${libraries.joinToString("\n") { "- `$it`" }}\n")
    val unclear = "Look for the deployment \"$name\" in the Central Portal and drop it before uploading again"
    val upload = requestTo("$api/upload?publishingType=USER_MANAGED&name=${URLEncoder.encode(name, Charsets.UTF_8)}")
        .header("Authorization", authorization)
        .postForm(listOf(FormPart(name = "bundle", content = content, type = "application/octet-stream", file = file.name)))
        .build()
    val answer = try {
        send(upload)
    } catch (failure: IOException) {
        throw IllegalStateException("The result of the upload is unknown: $failure. $unclear", failure)
    }
    val deployment = answer.body().trim()
    check(answer.statusCode() == 201 && Regex("[0-9a-f-]{36}").matches(deployment)) { "The upload was answered with ${answer.statusCode()}: $deployment. $unclear" }
    record.absoluteFile.parentFile.mkdirs()
    record.writeText(toJson(mapOf("id" to deployment, "zip" to digest)) + "\n")
    appendTo("GITHUB_STEP_SUMMARY", "- Deployment: `$deployment`")
    println("Uploaded as $deployment")
}

fun awaitDeployment(options: Map<String, String>) {
    val deployment = recordedDeployment(File(options.required("deployment")))["id"].toString()
    // A deployment that got further than asked is fine: the owner may publish it before a repeated job looks again.
    val expected = options.required("state")
    val order = listOf("VALIDATED", "PUBLISHING", "PUBLISHED")
    require(expected in order) { "Unknown state: $expected" }
    val (api, authorization) = central(options)
    val pause = Duration.ofSeconds((options["poll-seconds"] ?: "15").toLong())
    val deadline = System.nanoTime() + Duration.ofMinutes((options["limit-minutes"] ?: "30").toLong()).toNanos()
    while (true) {
        // A failed question says nothing about the deployment, so it is asked again until the deadline.
        val status = try {
            send(requestTo("$api/status?id=$deployment").header("Authorization", authorization).POST(HttpRequest.BodyPublishers.noBody()).build())
                .also { if (it.statusCode() != 200) println("The state could not be read: ${it.statusCode()}") }
                .takeIf { it.statusCode() == 200 }
        } catch (failure: IOException) {
            null.also { println("The state could not be read: $failure") }
        }
        val answer = status?.let { parseJson(it.body()) as Map<*, *> }
        val state = answer?.get("deploymentState")
        println("State: $state")
        check(state != "FAILED") { "Maven Central refused the bundle: ${toJson(answer?.get("errors"))}" }
        if (order.indexOf(state) >= order.indexOf(expected)) {
            appendTo("GITHUB_STEP_SUMMARY", "- State: ${state.toString().lowercase()}")
            return
        }
        check(System.nanoTime() < deadline) { "The deployment $deployment is not ${expected.lowercase()} yet; its state is in the Central Portal" }
        Thread.sleep(pause.toMillis())
    }
}

runCommand(
    args,
    mapOf(
        "require-ci" to ::requireCi,
        "select" to ::selectReleases,
        "merge" to ::mergeBundles,
        "sign" to ::signBundle,
        "check" to ::checkBundle,
        "upload" to ::uploadBundle,
        "await" to ::awaitDeployment,
    ),
)
