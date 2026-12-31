#!/usr/bin/env kotlinr
@file:Import("../../json-support.main.kts")

// Checks that the shards of the automated client test together ran every step of every target.
//
// Usage: kotlinr client-steps.main.kts --reports <folder> --shards <count>
//
// - The TARGETS environment variable holds the target matrix as JSON: {"include": [{"target": ...}]}.
// - The report of a shard is the only report.json somewhere under <folder>/client-steps-<target>-<shard>/.
// - Every shard lists every step of its target; the ones it did not run have the status "skipped".
// - A step must have passed in one shard. It may pass in several only when each of those shards names it as a
//   preparation that other steps need first.
//
// Prints how many steps each target ran, then every problem, and exits 1 when there is one.

import java.io.File
import kotlin.system.exitProcess

/** What one shard reported: the status of each step, in order, and the preparations that several shards may run. */
class ShardReport(val statuses: List<Pair<String, String>>, val preparations: Set<String>)

@Suppress("UNCHECKED_CAST")
fun Any?.fields(what: String): Map<String, Any?> = requireNotNull(this as? Map<String, Any?>) { "$what is not an object" }

fun Any?.items(what: String): List<Any?> = requireNotNull(this as? List<Any?>) { "$what is not an array" }

fun Any?.text(what: String): String = requireNotNull(this as? String) { "$what is not a string" }

/** Reads the report of one shard and checks that it is the report of that shard. */
fun read(folder: File, index: Int, count: Int): ShardReport {
    val file = folder.walkTopDown().filter { it.name == "report.json" }.toList().singleOrNull()
    val report = parseJson(requireNotNull(file) { "it needs exactly one report.json under $folder" }.readText()).fields("the report")
    val shard = report["shard"].fields("shard")
    require(shard["index"] == index.toLong() && shard["count"] == count.toLong()) { "the report is for shard ${shard["index"]}/${shard["count"]}" }
    return ShardReport(
        statuses = report["steps"].items("steps").map { step -> step.fields("a step").let { it["id"].text("a step ID") to it["status"].text("a step status") } },
        preparations = shard["preparationStepIds"].items("preparationStepIds").map { it.text("a preparation ID") }.toSet(),
    )
}

/** The problems of one target, given the reports of all its shards. */
fun problems(reports: List<ShardReport>): List<String> {
    val steps = reports.first().statuses.map { it.first }
    if (steps.isEmpty()) return listOf("the report lists no steps")
    if (steps.toSet().size != steps.size) return listOf("the report lists a step twice")
    if (reports.any { report -> report.statuses.map { it.first } != steps }) return listOf("its shards list different steps")
    return steps.flatMap { step ->
        val ran = reports.withIndex().filter { (_, report) -> report.statuses.first { it.first == step }.second != "skipped" }
        val failed = ran.filter { (_, report) -> report.statuses.first { it.first == step }.second != "passed" }
        val shards = ran.joinToString { (it.index + 1).toString() }
        listOfNotNull(
            "$step ran in no shard".takeIf { ran.isEmpty() },
            "$step ran in shards $shards".takeIf { ran.size > 1 && !ran.all { (_, report) -> step in report.preparations } },
            "$step did not pass in shard ${failed.joinToString { (it.index + 1).toString() }}".takeIf { failed.isNotEmpty() },
        )
    }
}

val options = args.toList().chunked(2).associate { pair ->
    require(pair.size == 2 && pair[0] in setOf("--reports", "--shards")) { "Unexpected argument ${pair.joinToString(" ")}" }
    pair[0] to pair[1]
}
val root = File(requireNotNull(options["--reports"]) { "--reports is required" })
val count = requireNotNull(options["--shards"]?.toIntOrNull()?.takeIf { it >= 1 }) { "--shards must be a positive number" }
val targets = parseJson(requireNotNull(System.getenv("TARGETS")) { "TARGETS is required" }).fields("TARGETS")["include"].items("include")
    .map { it.fields("a target")["target"].text("a target name") }
require(targets.isNotEmpty()) { "TARGETS lists no target" }

val found = targets.flatMap { target ->
    val reports = (1..count).map { index ->
        runCatching { read(File(root, "client-steps-$target-$index"), index, count) }.recoverCatching { throw IllegalStateException("shard $index: ${it.message}") }
    }
    val unreadable = reports.mapNotNull { it.exceptionOrNull()?.message }
    val problems = unreadable.ifEmpty { problems(reports.map { it.getOrThrow() }) }
    println("$target: " + if (unreadable.isEmpty()) "${reports.first().getOrThrow().statuses.size} steps over $count shard(s)" else "unreadable")
    problems.map { "$target: $it" }
}
found.forEach { println("::error::$it") }
if (found.isNotEmpty()) exitProcess(1)
