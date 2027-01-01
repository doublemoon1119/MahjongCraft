#!/usr/bin/env kotlinr
@file:Import("release-test-support.main.kts")

// Self-test of library-bundle.main.kts. Needs JAVA_HOME and gpg; runs the script with the `kotlinr` command, or with the
// one named by the KOTLIN environment variable. It signs with a key made for the test, and a server on this machine
// answers in place of GitHub and Maven Central.

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

val script = File(__FILE__.parentFile, "library-bundle.main.kts").absolutePath

fun script(vararg arguments: String, environment: Map<String, String> = emptyMap()): Outcome = runScript(script, *arguments, environment = environment)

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

    val server = FakeServer()
    try {
        val address = server.address
        val requests = server.requests
        val bodies = server.bodies
        fun answer(path: String, vararg texts: Pair<Int, String>) = server.answer(path, *texts)

        val deployment = "28570f16-da32-4c14-bd2e-c1acc0782365"
        val central = mapOf("MAVEN_CENTRAL_USERNAME" to "user", "MAVEN_CENTRAL_PASSWORD" to "secret")
        val record = work.resolve("deployment.json")
        fun upload(file: File = zip, zipDigest: String = sha256(file)) = script(
            "upload", "--zip", file.path, "--zip-digest", zipDigest, "--name", "libraries-1", "--deployment", record.path, "--api", address, environment = central,
        )
        fun await(state: String, limit: String = "1", environment: Map<String, String> = central) = script(
            "await", "--deployment", record.path, "--state", state, "--api", address, "--poll-seconds", "0", "--limit-minutes", limit, environment = environment,
        )
        fun state(name: String) = 200 to """{"deploymentId":"$deployment","deploymentState":"$name","errors":{"lib":["bad"]}}"""
        expect("another ZIP than the signed one is not uploaded", upload(zipDigest = "0".repeat(64)), passes = false, "The ZIP is not the signed one")
        check(requests.isEmpty()) { "A refused ZIP was uploaded: $requests" }
        answer("/api/v1/publisher/upload", 502 to "bad gateway")
        expect("an unclear upload names the deployment to look for", upload(), passes = false, "Look for the deployment \"libraries-1\"")
        check(!record.exists()) { "An unclear upload was written down" }
        answer("/api/v1/publisher/upload", 201 to deployment)
        requests.clear()
        bodies.clear()
        expect("an upload lists the libraries", upload(), passes = true, "- `com.example:lib:1.0`")
        val expectedRequest = "POST /api/v1/publisher/upload?publishingType=USER_MANAGED&name=libraries-1 Bearer dXNlcjpzZWNyZXQ="
        check(requests.single() == expectedRequest) { "Unexpected upload request: $requests" }
        check(zip.readBytes().decodeToString() in bodies.single().decodeToString()) { "The uploaded form does not hold the ZIP" }
        expect("a repeated upload keeps the deployment", upload(), passes = true, "Already uploaded as $deployment")
        expect("a recorded deployment of another ZIP fails", upload(file = extra), passes = false, "The deployment $deployment holds another ZIP")
        check(requests.size == 1) { "A recorded deployment was uploaded again: $requests" }
        answer("/api/v1/publisher/status", state("PENDING"), 500 to "", state("VALIDATED"))
        expect("waiting goes on until the state is reached", await("VALIDATED"), passes = true, "State: VALIDATED")
        expect("a validated deployment is not published", await("PUBLISHED", limit = "0"), passes = false, "The deployment $deployment is not published yet")
        answer("/api/v1/publisher/status", state("PUBLISHING"), state("PUBLISHED"))
        expect("waiting ends when it is published", await("PUBLISHED"), passes = true, "State: PUBLISHED")
        expect("a published deployment was validated", await("VALIDATED"), passes = true, "State: PUBLISHED")
        answer("/api/v1/publisher/status", state("FAILED"))
        expect("a refused bundle fails with the reasons", await("VALIDATED"), passes = false, "Maven Central refused the bundle: {\"lib\":[\"bad\"]}")
        expect("GitHub is told to hide the token", await("VALIDATED", environment = central + ("GITHUB_ACTIONS" to "true")), passes = false, "::add-mask::dXNlcjpzZWNyZXQ=")

        val targets = work.resolve("targets.json")
        targets.writeText("""{"include":[{"target":"core","javaToolchains":[17]},{"target":"game-a","javaToolchains":[17,21]},{"target":"game-b","javaToolchains":[21]}]}""")
        val selected = work.resolve("selected.json")
        fun select(libTags: String, modTags: String): Outcome {
            selected.delete()
            answer("/repos/o/r/git/matching-refs/tags/lib/v1.0", 200 to libTags)
            answer("/repos/o/r/git/matching-refs/tags/mod/v1.0", 200 to modTags)
            return script(
                "select", "--plan", plan.path, "--targets", targets.path, "--repository", "o/r", "--output", selected.path, "--api", address, "--central", address,
                environment = mapOf("GITHUB_TOKEN" to "token"),
            )
        }
        val everything = select("[]", """[{"ref":"refs/tags/mod/v1.0.1"}]""")
        expect(
            "each planned target gets a job",
            everything,
            passes = true,
            """builds={"include":[{"target":"core","javaToolchains":[17],"tasks":"prepareLibraryBundle"},""" +
                """{"target":"game-a","javaToolchains":[17,21],"tasks":"prepareLibraryBundle collectCiArtifacts"},{"target":"game-b","javaToolchains":[21],"tasks":"collectCiArtifacts"}]}""",
        )
        expect("a release with files for players says so", everything, passes = true, "players=true")
        expect(
            "every loader is checked",
            everything,
            passes = true,
            """checks={"include":[{"target":"core","javaToolchains":[17],"task":"verifyLibraryBundle"},""" +
                """{"target":"game-a","javaToolchains":[17,21],"task":"verifyMinecraftApiBundle"},{"target":"game-b","javaToolchains":[21],"task":"verifyMinecraftApiBundle"}]}""",
        )
        val modOnly = select("""[{"ref":"refs/tags/lib/v1.0"}]""", "[]")
        expect("a line with its tag is left out", modOnly, passes = true, """builds={"include":[{"target":"game-a",""")
        check("com.example:lib:1.0" !in selected.readText() && "already released" in selected.readText()) { "The selected plan is wrong: ${selected.readText()}" }
        val libOnly = select("[]", """[{"ref":"refs/tags/mod/v1.0"}]""")
        expect("a release of libraries has no files for players", libOnly, passes = true, "players=false")
        answer("/com/example/lib/1.0/lib-1.0.pom", 200 to "")
        expect("a published line without its tag has to be finished", select("[]", "[]"), passes = false, "lib 1.0 is on Maven Central, but lib/v1.0 does not exist")
        answer("/com/example/lib/1.0/lib-1.0.pom", 429 to "", 404 to "")
        expect("a busy service is asked again", select("[]", """[{"ref":"refs/tags/mod/v1.0"}]"""), passes = true, "yet (429), asking again")
        expect(
            "a plan without anything left fails",
            select("""[{"ref":"refs/tags/lib/v1.0"}]""", """[{"ref":"refs/tags/mod/v1.0"}]"""),
            passes = false,
            "Nothing to release",
        )
        check(!selected.exists()) { "A plan without releases was written" }

        val commit = "a".repeat(40)
        fun runs(conclusion: String = "success", branch: String = "main", attempt: Int = 1, earlierConclusion: String = "failure") = 200 to """{"workflow_runs":[{"id":7,"name":"Title of this run","run_number":3,"run_attempt":$attempt,"head_sha":"$commit","head_branch":"$branch","event":"push","status":"completed","conclusion":"$conclusion","html_url":"url"},""" +
            """{"id":6,"name":"Title of this run","run_number":2,"run_attempt":1,"head_sha":"$commit","head_branch":"main","event":"push","status":"completed","conclusion":"$earlierConclusion","html_url":"old"}]}"""
        fun jobs(vararg jobs: Pair<String, String>, total: Int = jobs.size) = 200 to """{"total_count":$total,"jobs":[${jobs.joinToString(",") { (name, conclusion) -> """{"name":"$name","conclusion":"$conclusion"}""" }}]}"""
        fun requireCi(run: Pair<Int, String>, firstJobs: Pair<Int, String>, branch: String = "main"): Outcome {
            // GitHub gives the title that "run-name" sets as the name of the run; only the workflow has its own name.
            answer("/repos/o/r/actions/workflows/ci.yml", 200 to """{"id":1,"name":"CI","path":".github/workflows/ci.yml"}""")
            answer("/repos/o/r/actions/workflows/ci.yml/runs", run)
            answer("/repos/o/r/actions/runs/7/attempts/1/jobs", firstJobs)
            // What GitHub lists once the run is repeated: never to be read.
            answer("/repos/o/r/actions/runs/7/jobs", jobs("CI result" to "success"))
            return script("require-ci", "--repository", "o/r", "--commit", commit, "--branch", branch, "--workflows", "ci.yml", "--api", address, environment = mapOf("GITHUB_TOKEN" to "token"))
        }
        val complete = jobs("Verify" to "success", "CI result" to "success")
        expect("a complete run passes", requireCi(runs(), complete), passes = true, "ci.yml passed with 2 jobs")
        expect("a failed run fails", requireCi(runs(conclusion = "failure"), complete), passes = false, "ci.yml: completed, failure")
        expect("a repeated run fails, because its list of jobs may be incomplete", requireCi(runs(attempt = 2), jobs("CI result" to "success")), passes = false, "ci.yml was repeated")
        answer("/repos/o/r/actions/runs/6/attempts/1/jobs", complete)
        expect("a run on another branch does not count", requireCi(runs(branch = "topic"), complete), passes = false, "ci.yml: completed, failure (old)")
        expect("a release branch uses its own runs", requireCi(runs(branch = "release/1.0.x"), complete, branch = "release/1.0.x"), passes = true, "ci.yml passed with 2 jobs")
        expect("a run on main does not count for a release branch", requireCi(runs(), complete, branch = "release/1.0.x"), passes = false, "ci.yml has not run completely on $commit on release/1.0.x")
        expect("a skipped job fails", requireCi(runs(), jobs("Verify" to "skipped", "CI result" to "success")), passes = false, "ci.yml did not run everything: [Verify: skipped]")
        expect("a run without its result job fails", requireCi(runs(), jobs("Verify" to "success")), passes = false, "ci.yml has no result job")
        expect("an incomplete list of jobs fails", requireCi(runs(), jobs("CI result" to "success", total = 2)), passes = false, "only 1 were listed")
        expect("a commit without a run fails", requireCi(200 to """{"workflow_runs":[]}""", complete), passes = false, "ci.yml has not run completely on $commit on main")

        // Run 6 is a complete run; run 7 is newer and may have chosen only some of the tests.
        val partial = jobs("Server" to "success", "Client" to "skipped", "CI partial result" to "success")
        fun requireCiAfter(newest: Pair<Int, String>, newestConclusion: String = "success", earlierConclusion: String = "success"): Outcome {
            answer("/repos/o/r/actions/runs/6/attempts/1/jobs", complete)
            return requireCi(runs(newestConclusion, earlierConclusion = earlierConclusion), newest)
        }
        expect("a partial run does not hide an earlier complete run", requireCiAfter(partial), passes = true, "ci.yml passed with 2 jobs: old")
        expect("a failed partial run does not hide it either", requireCiAfter(partial, newestConclusion = "failure"), passes = true, "ci.yml passed with 2 jobs: old")
        expect("a partial run does not make up for a failed complete run", requireCiAfter(partial, earlierConclusion = "failure"), passes = false, "ci.yml: completed, failure (old)")
        val onlyPartial = 200 to """{"workflow_runs":[{"id":7,"name":"Title of this run","run_number":3,"run_attempt":1,"head_sha":"$commit","head_branch":"main","event":"workflow_dispatch","status":"completed","conclusion":"success","html_url":"url"}]}"""
        expect("a partial run alone is not enough", requireCi(onlyPartial, partial), passes = false, "ci.yml has not run completely on $commit on main")
        val unfinished = onlyPartial.first to onlyPartial.second.replace(""""status":"completed","conclusion":"success"""", """"status":"in_progress","conclusion":null""")
        expect("a run in progress fails", requireCi(unfinished, partial), passes = false, "ci.yml: in_progress, null (url)")
    } finally {
        server.stop()
    }
} finally {
    work.deleteRecursively()
}

finish()
