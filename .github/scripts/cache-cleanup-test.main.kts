#!/usr/bin/env kotlinr
@file:Import("release-test-support.main.kts")

// Self-test of cache-cleanup.main.kts. Runs the script with the `kotlinr` command, or with the one named by the KOTLIN
// environment variable. A server on this machine answers in place of GitHub.

import java.io.File

val script = File(__FILE__.parentFile, "cache-cleanup.main.kts").absolutePath
val repository = "/repos/o/r/actions"

fun run(id: Int, event: String = "push", status: String = "completed", path: String = "ci.yml") = """{"id":$id,"name":"CI","run_number":$id,"head_branch":"main","event":"$event","status":"$status","path":".github/workflows/$path","html_url":"url"}"""

fun runs(vararg runs: String) = 200 to """{"workflow_runs":[${runs.joinToString(",")}]}"""

fun jobs(vararg jobs: Triple<Int, String, String>) = 200 to """{"jobs":[${jobs.joinToString(",") { (id, name, conclusion) -> """{"id":$id,"name":"$name","conclusion":"$conclusion"}""" }}]}"""

fun cache(id: Int, key: String, branch: String = "main") = """{"id":$id,"key":"$key","ref":"refs/heads/$branch","size_in_bytes":2000000,"created_at":"2026-01-01T00:00:00Z"}"""

fun caches(vararg caches: String) = 200 to """{"actions_caches":[${caches.joinToString(",")}]}"""

fun log(vararg keys: String) = 200 to keys.joinToString("\n", prefix = "Restored  Key : gradle-home-v2|Linux|other-1\n") { "2026-01-01T00:00:00Z     Saved     Key : $it" }

/** Prepares two finished runs of one workflow, whose newest caches are home-2 and shared, starts the script and returns what it deleted. */
fun case(delete: Boolean = true, prepare: FakeServer.() -> Unit = {}): Pair<Outcome, List<String>> {
    val server = FakeServer()
    try {
        server.answer("$repository/runs", runs())
        server.answer("$repository/workflows/ci.yml/runs", runs(run(1), run(2)))
        server.answer("$repository/runs/1/jobs", jobs(Triple(10, "Verify (a)", "success")))
        server.answer("$repository/runs/2/jobs", jobs(Triple(20, "Verify (a)", "success"), Triple(21, "Other", "success")))
        listOf(10, 20, 21).forEach { server.answer("$repository/jobs/$it/logs", 302 to "${server.address}/logs/$it") }
        server.answer("/logs/10", log("gradle-home-v2|Linux|verify[a]-1", "gradle-shared", "gradle-old"))
        server.answer("/logs/20", log("gradle-home-v2|Linux|verify[a]-2", "gradle-shared"))
        server.answer(
            "$repository/caches",
            caches(
                cache(1, "gradle-home-v2|Linux|verify[a]-1"),
                cache(2, "gradle-home-v2|Linux|verify[a]-2"),
                cache(3, "gradle-shared"),
                cache(4, "gradle-old"),
                cache(5, "gradle-old", branch = "topic"),
                cache(6, "another-cache"),
            ),
        )
        (1..6).forEach { server.answer("DELETE $repository/caches/$it", 204 to "") }
        server.prepare()
        val outcome = runScript(
            script, "clean", "--repository", "o/r", "--branch", "main", "--workflows", "ci.yml", "--job-prefix", "Verify (",
            "--own-workflow", "cleanup.yml", "--delete", "$delete", "--api", server.address,
            environment = mapOf("GITHUB_TOKEN" to "token"),
        )
        check(server.requests.filter { " /logs/" in it }.all { it.endsWith(" null") }) { "The token was sent to the host of the logs" }
        return outcome to server.requests.filter { it.startsWith("DELETE") }.map { it.substringAfter("caches/").substringBefore(" ") }
    } finally {
        server.stop()
    }
}

fun expectDeleted(name: String, result: Pair<Outcome, List<String>>, deleted: List<String>, passes: Boolean = true, text: String = "") {
    val (outcome, requests) = result
    expect(name, Outcome(outcome.code, "${outcome.text}\ndeleted: $requests\n"), passes, text)
    expect("$name: deleted caches", Outcome(0, "deleted: $requests"), passes = true, "deleted: $deleted")
}

try {
    expectDeleted("replaced caches of the default branch are deleted", case(), listOf("1", "4"), text = "In use: 2 caches, 4 MB. Replaced: 2 caches, 4 MB")
    expectDeleted("a list deletes nothing", case(delete = false), emptyList(), text = "Replaced: gradle-old (2 MB")
    expectDeleted(
        "a cache that is already gone does not stop the cleanup",
        case { answer("DELETE $repository/caches/1", 404 to "gone") },
        listOf("1", "4"),
        text = "Deleted 2 caches",
    )
    expectDeleted("a refused deletion fails", case { answer("DELETE $repository/caches/1", 403 to "no") }, listOf("1"), passes = false, text = "GitHub answered 403")
    expectDeleted("nothing is deleted while a workflow runs", case { answer("$repository/runs", runs(run(3, status = "in_progress"))) }, emptyList(), text = "Nothing is deleted while a workflow runs")
    expectDeleted(
        "a run that starts in the meantime stops the cleanup",
        case { answer("$repository/runs", runs(), runs(), runs(), runs(), runs(run(3, status = "queued"))) },
        emptyList(),
        text = "Nothing is deleted while a workflow runs",
    )
    expectDeleted("the cleanup does not wait for itself", case { answer("$repository/runs", runs(run(3, status = "in_progress", path = "cleanup.yml"))) }, listOf("1", "4"))
    expectDeleted(
        "a job that failed before saving keeps its earlier caches",
        case {
            answer("$repository/runs/2/jobs", jobs(Triple(20, "Verify (a)", "failure")))
            answer("/logs/20", 200 to "stopped")
        },
        listOf("2"),
    )
    expectDeleted("a run without such a job is passed over", case { answer("$repository/runs/2/jobs", jobs(Triple(20, "Verify (a)", "skipped"))) }, listOf("2"))
    expectDeleted("a pull request does not count", case { answer("$repository/workflows/ci.yml/runs", runs(run(1), run(2, event = "pull_request"))) }, listOf("2"))
    expectDeleted(
        "a failed job without earlier caches deletes nothing",
        case {
            answer("$repository/runs/2/jobs", jobs(Triple(20, "Verify (a)", "success"), Triple(22, "Verify (new)", "failure")))
            answer("$repository/jobs/22/logs", 404 to "")
        },
        emptyList(),
        text = "No list of saved caches was found for [Verify (new)] of ci.yml",
    )
    expectDeleted("a log without its list fails", case { answer("/logs/20", 200 to "changed format") }, emptyList(), passes = false, text = "lists no saved cache")
    expectDeleted("missing caches in use fail", case { answer("$repository/caches", caches(cache(4, "gradle-old"))) }, emptyList(), passes = false, text = "None of the caches in use exists")
} finally {
    work.deleteRecursively()
}

finish()
