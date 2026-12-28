#!/usr/bin/env kotlinr
@file:Import("json-support.main.kts")
@file:Import("release-support.main.kts")

// Deletes the Gradle caches of the default branch that newer ones have replaced. GitHub keeps 10 GB of caches for a repository and
// drops the ones unused for longest, but a job without a cache of its own can go on restoring an old one, which GitHub then keeps
// instead of the new ones.
//
// Usage: kotlinr cache-cleanup.main.kts clean --name value ...
//   --repository <owner/name>  The repository on GitHub. Reads GITHUB_TOKEN.
//   --branch <name>            The default branch, the only one that saves caches.
//   --workflows <files>        The workflows whose jobs save caches, separated by commas.
//   --job-prefix <text>        How the names of the jobs that save caches start.
//   --own-workflow <file>      The workflow that runs this script. Its runs do not count as using caches.
//   --delete <true|false>      Whether to delete the replaced caches or only list them.
//   --api <address>            The address of the GitHub API, for the self-test.
//
// A job that saves caches lists in its log every cache its Gradle user home consists of, also those that existed already. The
// caches in the newest list of each job are in use, and all others are replaced. Nothing is deleted while a workflow runs, or when
// a job's list cannot be found. Only caches of the default branch whose keys start with "gradle-" are considered.

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** How many finished runs of a workflow are searched for the list of a job that failed or was cancelled before it saved. */
val searchedRuns = 20

/** A job's log names each cache it saved, or found saved already, in a line such as `Saved Key : gradle-home-v2|...`. */
val savedKey = Regex("Saved\\s+Key\\s*: (gradle-\\S+)")

val withoutRedirects: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NEVER).build()

fun request(options: Map<String, String>, path: String): HttpRequest.Builder = requestTo("${options["api"] ?: "https://api.github.com"}/repos/${options.required("repository")}/$path")
    .header("Authorization", "Bearer ${secret("GITHUB_TOKEN")}")
    .header("Accept", "application/vnd.github+json")

/** The runs that could restore a cache now. A run waiting for an approval is not one of them. */
fun activeRuns(options: Map<String, String>): List<String> = listOf("queued", "in_progress", "pending", "requested")
    .flatMap { status -> objects((github(options, "actions/runs?status=$status&per_page=100") as Map<*, *>)["workflow_runs"]) }
    .filter { it["status"] != "completed" && it["path"] != ".github/workflows/${options.required("own-workflow")}" }
    .map { "${it["name"]} on ${it["head_branch"]}" }
    .distinct()

/** The keys a finished job lists as saved; empty when its log is gone or it ended before saving. */
fun savedKeys(options: Map<String, String>, job: Map<*, *>): Set<String> {
    // GitHub answers with the address of the log on another host, which must not receive the token.
    val answer = send(request(options, "actions/jobs/${job["id"]}/logs").build(), withoutRedirects)
    if (answer.statusCode() in setOf(404, 410)) return emptySet()
    check(answer.statusCode() == 302) { "GitHub answered ${answer.statusCode()} to the request for the log of ${job["name"]}" }
    val log = send(requestTo(answer.headers().firstValue("Location").orElseThrow()).build())
    if (log.statusCode() == 404) return emptySet()
    check(log.statusCode() == 200) { "The log of ${job["name"]} was answered with ${log.statusCode()}" }
    return savedKey.findAll(log.body()).map { it.groupValues[1] }.toSet()
}

/** The keys in use by the jobs of a workflow, or null when the list of one of them cannot be found. */
fun keysInUse(options: Map<String, String>, workflow: String): Set<String>? {
    val branch = options.required("branch")
    val runs = objects((github(options, "actions/workflows/$workflow/runs?branch=$branch&status=completed&per_page=$searchedRuns") as Map<*, *>)["workflow_runs"])
        // A pull request from a fork may come from a branch with the same name.
        .filter { it["head_branch"] == branch && it["event"] in setOf("push", "workflow_dispatch") }
        .sortedByDescending { it["run_number"] as Long }
    val lists = mutableMapOf<String, Set<String>>()
    var names: Set<String>? = null
    for (run in runs) {
        val jobs = objects((github(options, "actions/runs/${run["id"]}/jobs?per_page=100") as Map<*, *>)["jobs"])
            .filter { it["name"].toString().startsWith(options.required("job-prefix")) && it["conclusion"] != "skipped" }
        if (jobs.isEmpty()) continue
        val wanted = names ?: jobs.map { it["name"].toString() }.toSet().also { names = it }
        jobs.filter { it["name"] in wanted && it["name"] !in lists }.forEach { job ->
            val keys = savedKeys(options, job)
            if (keys.any { it.startsWith("gradle-home-") }) {
                lists[job["name"].toString()] = keys
            } else {
                check(job["conclusion"] != "success") { "The log of ${job["name"]} lists no saved cache, so the caches in use are unknown (${run["html_url"]})" }
            }
        }
        if (lists.keys == wanted) return lists.values.flatten().toSet()
    }
    println("::warning::No list of saved caches was found for ${names?.minus(lists.keys) ?: "the jobs"} of $workflow, so nothing is deleted")
    return null
}

fun caches(options: Map<String, String>): List<Map<*, *>> {
    val found = mutableListOf<Map<*, *>>()
    while (true) {
        val answer = github(options, "actions/caches?ref=refs/heads/${options.required("branch")}&per_page=100&page=${found.size / 100 + 1}") as Map<*, *>
        val page = objects(answer["actions_caches"])
        found += page
        if (page.size < 100) return found.filter { it["ref"] == "refs/heads/${options["branch"]}" && it["key"].toString().startsWith("gradle-") }
    }
}

fun megabytes(caches: List<Map<*, *>>): Long = caches.sumOf { it["size_in_bytes"] as Long } / 1_000_000

fun clean(options: Map<String, String>) {
    val delete = options.required("delete").toBooleanStrict()
    fun busy(): Boolean {
        val active = activeRuns(options)
        if (active.isNotEmpty()) println("Nothing is deleted while a workflow runs: ${active.joinToString()}")
        return active.isNotEmpty()
    }
    if (delete && busy()) return

    val inUse = options.required("workflows").split(",").map { keysInUse(options, it) ?: return }.flatten().toSet()
    val (current, replaced) = caches(options).partition { it["key"] in inUse }
    check(current.isNotEmpty()) { "None of the caches in use exists, so the replaced ones cannot be told apart" }
    val report = replaced.sortedBy { it["key"].toString() }.map { "${it["key"]} (${megabytes(listOf(it))} MB, saved ${it["created_at"]})" }
    report.forEach { println("Replaced: $it") }
    println("In use: ${current.size} caches, ${megabytes(current)} MB. Replaced: ${replaced.size} caches, ${megabytes(replaced)} MB")
    // A run that started in the meantime may be restoring one of them.
    if (!delete || replaced.isEmpty() || busy()) return

    replaced.forEach { cache ->
        val answer: HttpResponse<String> = send(request(options, "actions/caches/${cache["id"]}").DELETE().build())
        // GitHub may have dropped the cache itself.
        if (answer.statusCode() != 404) githubAnswer(answer)
    }
    println("Deleted ${replaced.size} caches")
}

runCommand(args, mapOf("clean" to ::clean))
