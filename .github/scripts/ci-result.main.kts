#!/usr/bin/env kotlin
@file:Import("json-support.main.kts")

// Decides a workflow's result job from the jobs it needs, read as JSON from the RESULTS environment variable
// (`toJSON(needs)`). A required check can then name this one job whatever the change skipped.
//
// Usage: kotlin ci-result.main.kts --gate <job> [--skippable <job>]
//
// - The gate job decides whether the change needs verification and must succeed. Its `code` output must be "true" when
//   it does and "false" when it does not; a missing or other value fails, so a lost output cannot skip verification.
// - When verification is needed, every other job must succeed: a skipped or cancelled one fails the result, so a later
//   job that never ran, such as a comparison after both matrices passed, cannot pass unnoticed.
// - The skippable job may also be skipped then, because the workflow leaves it out on this branch. It must be a needed
//   job other than the gate.
// - When it is not needed, every other job must have succeeded or been skipped.
//
// Prints each job's result, then exits 1 when the workflow did not pass.

import kotlin.system.exitProcess

/** Reads `--name value` pairs. */
fun options(arguments: Array<String>): Map<String, String> {
    require(arguments.size % 2 == 0) { "Expected --name value pairs: ${arguments.toList()}" }
    return arguments.toList().chunked(2).associate { (name, value) ->
        require(name.startsWith("--")) { "Expected an option name: $name" }
        name.removePrefix("--") to value
    }
}

/** The problems that keep the workflow from passing; empty when it passed. */
fun problems(needs: Map<String, Any?>, gate: String, skippable: String?): List<String> {
    val results = needs.mapValues { (_, job) -> (job as? Map<*, *>)?.get("result") as? String }
    if (gate !in needs) return listOf("The gate job $gate is not among the needed jobs ${needs.keys}")
    if (skippable != null && (skippable == gate || skippable !in needs)) return listOf("The skippable job $skippable is not among the needed jobs ${needs.keys - gate}")
    val found = mutableListOf<String>()
    if (results[gate] != "success") found += "$gate: ${results[gate]}; expected success"
    val code = ((needs[gate] as? Map<*, *>)?.get("outputs") as? Map<*, *>)?.get("code")
    if (code != "true" && code != "false") return found + "$gate: the code output is $code; expected true or false"
    if (code == "true") {
        results.filter { (name, result) -> name != gate && result != "success" && !(name == skippable && result == "skipped") }
            .forEach { (name, result) -> found += "$name: $result; expected success because the change needs verification" }
    } else {
        results.filter { (name, result) -> name != gate && result != "success" && result != "skipped" }.forEach { (name, result) -> found += "$name: $result; expected success or skipped" }
    }
    return found
}

try {
    val options = options(args)
    val gate = options["gate"] ?: error("--gate is missing")

    @Suppress("UNCHECKED_CAST")
    val needs = parseJson(System.getenv("RESULTS") ?: error("RESULTS is not set")) as? Map<String, Any?> ?: error("RESULTS is not a JSON object")
    needs.forEach { (name, job) -> println("$name: ${(job as? Map<*, *>)?.get("result")}") }
    val found = problems(needs, gate, options["skippable"])
    if (found.isNotEmpty()) {
        found.forEach { println("::error::$it") }
        exitProcess(1)
    }
} catch (invalid: IllegalArgumentException) {
    println("::error::${invalid.message}")
    exitProcess(1)
} catch (invalid: IllegalStateException) {
    println("::error::${invalid.message}")
    exitProcess(1)
}
