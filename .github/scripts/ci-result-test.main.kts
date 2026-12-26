#!/usr/bin/env kotlin

// Self-test of ci-result.main.kts. Needs JAVA_HOME; runs the script with the `kotlin` command, or with the one named
// by the KOTLIN environment variable. Each case passes a sample `needs` context and checks the exit code.

import java.io.File
import kotlin.system.exitProcess

val script = File(__FILE__.parentFile, "ci-result.main.kts").absolutePath
val kotlinCommand = System.getenv("KOTLIN") ?: "kotlin"

/** Variables the Kotlin launcher leaves behind on Windows; a nested launcher would read them as its own. */
val launcherVariables = setOf("KOTLIN_OPTS", "JAVA_OPTS", "_KOTLIN_RUNNER")

/** A `needs` context: the change detection with its `code` output, then the other jobs and their results. */
fun needs(code: Boolean, changes: String = "success", vararg jobs: Pair<String, String>): String = (listOf("\"changes\":{\"result\":\"$changes\",\"outputs\":{\"code\":\"$code\"}}") + jobs.map { (name, result) -> "\"$name\":{\"result\":\"$result\",\"outputs\":{}}" })
    .joinToString(",", "{", "}")

/** Runs the script and returns its exit code. */
fun run(results: String, vararg arguments: String): Int {
    val process = ProcessBuilder(kotlinCommand, script, *arguments).redirectErrorStream(true)
    process.environment().apply { launcherVariables.forEach(::remove) }["RESULTS"] = results
    val started = process.start()
    started.inputStream.readAllBytes()
    return started.waitFor()
}

val all = arrayOf("targets", "verify", "accelerated", "compare")
val cases = listOf(
    Triple("every job succeeded", needs(true, "success", *all.map { it to "success" }.toTypedArray()), 0),
    Triple("only documentation changed and the rest was skipped", needs(false, "success", *all.map { it to "skipped" }.toTypedArray()), 0),
    Triple(
        "both matrices succeeded but the comparison was skipped",
        needs(true, "success", "targets" to "success", "verify" to "success", "accelerated" to "success", "compare" to "skipped"),
        1,
    ),
    Triple("verification needed but the targets were skipped", needs(true, "success", *all.map { it to "skipped" }.toTypedArray()), 1),
    Triple(
        "the accelerated matrix failed",
        needs(true, "success", "targets" to "success", "verify" to "success", "accelerated" to "failure", "compare" to "skipped"),
        1,
    ),
    Triple("the comparison was cancelled", needs(true, "success", "targets" to "success", "verify" to "success", "accelerated" to "success", "compare" to "cancelled"), 1),
    Triple("the change detection failed", needs(false, "failure", *all.map { it to "skipped" }.toTypedArray()), 1),
    Triple("a job failed without verification", needs(false, "success", "targets" to "failure", "verify" to "skipped", "accelerated" to "skipped", "compare" to "skipped"), 1),
    Triple("the change detection lost its output", needs(false, "success", *all.map { it to "skipped" }.toTypedArray()).replace("{\"code\":\"false\"}", "{}"), 1),
    Triple("the change detection wrote another value", needs(false, "success", *all.map { it to "skipped" }.toTypedArray()).replace("\"code\":\"false\"", "\"code\":\"yes\""), 1),
    Triple("the gate job is not among the needed jobs", needs(true, "success", *all.map { it to "success" }.toTypedArray()).replace("\"changes\"", "\"detect\""), 1),
)
val failures = cases.mapNotNull { (name, results, expected) ->
    val code = run(results, "--gate", "changes")
    if (code == expected) null else "$name: exit $code; expected $expected"
}.toMutableList()
val succeeded = arrayOf("targets", "verify", "accelerated").map { it to "success" }.toTypedArray()
val skippableCases = listOf(
    Triple("the skippable job was skipped", needs(true, "success", *succeeded, "compare" to "skipped"), 0),
    Triple("the skippable job succeeded", needs(true, "success", *succeeded, "compare" to "success"), 0),
    Triple("the skippable job failed", needs(true, "success", *succeeded, "compare" to "failure"), 1),
    Triple("the skippable job was cancelled", needs(true, "success", *succeeded, "compare" to "cancelled"), 1),
    Triple("another job was skipped", needs(true, "success", "targets" to "success", "verify" to "success", "accelerated" to "skipped", "compare" to "skipped"), 1),
    Triple("the skippable job is not among the needed jobs", needs(true, "success", *succeeded), 1),
)
skippableCases.forEach { (name, results, expected) ->
    val code = run(results, "--gate", "changes", "--skippable", "compare")
    if (code != expected) failures += "$name: exit $code; expected $expected"
}
if (run(needs(true), "--gate") == 0) failures += "an incomplete option list passed"
if (failures.isEmpty()) {
    println("All ${cases.size + skippableCases.size + 1} cases passed")
} else {
    failures.forEach { println("FAILED $it") }
    exitProcess(1)
}
