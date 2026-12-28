#!/usr/bin/env kotlinr

// Self-test of client-steps.main.kts. Needs JAVA_HOME; runs the script with the `kotlinr` command, or with the one named
// by the KOTLIN environment variable. Each case writes the reports of the shards and checks the exit code and output.

import java.io.File
import java.nio.file.Files
import kotlin.system.exitProcess

val script = File(__FILE__.parentFile, "client-steps.main.kts").absolutePath
val kotlinCommand = System.getenv("KOTLIN") ?: "kotlinr"

/** Variables the Kotlin launcher leaves behind on Windows; a nested launcher would read them as its own. */
val launcherVariables = setOf("KOTLIN_OPTS", "JAVA_OPTS", "_KOTLIN_RUNNER")

/** A report of one shard: `+step` ran and passed, `!step` failed, a bare name was skipped. */
fun report(index: Int, steps: String, preparations: List<String> = listOf("world"), count: Int = 2): String {
    val list = steps.split(' ').joinToString(",") { step ->
        val status = when (step.first()) {
            '+' -> "passed"
            '!' -> "failed"
            else -> "skipped"
        }
        """{"id":"${step.trimStart('+', '!')}","status":"$status"}"""
    }
    return """{"shard":{"index":$index,"count":$count,"preparationStepIds":[${preparations.joinToString(",") { "\"$it\"" }}]},"steps":[$list]}"""
}

/** A case: the reports of the only target's shards (null when missing) and the problem the output must name, or null to pass. */
class Case(val name: String, val reports: List<String?>, val problem: String?)

val cases = listOf(
    Case("every step ran once and the preparation twice", listOf(report(1, "+world +a b"), report(2, "+world a +b")), null),
    Case("a step ran nowhere", listOf(report(1, "+world +a b"), report(2, "+world a b")), "b ran in no shard"),
    Case("a step that is no preparation ran twice", listOf(report(1, "+world +a +b"), report(2, "+world a +b")), "b ran in shards 1, 2"),
    Case("only one shard names the repeated step as a preparation", listOf(report(1, "+world +a", listOf("world", "a")), report(2, "+world +a")), "a ran in shards 1, 2"),
    Case("a step failed", listOf(report(1, "+world !a b"), report(2, "+world a +b")), "a did not pass in shard 1"),
    Case("the shards know different steps", listOf(report(1, "+world +a"), report(2, "+world a +b")), "different steps"),
    Case("a report is missing", listOf(report(1, "+world +a +b"), null), "shard 2: it needs exactly one report.json"),
    Case("a report belongs to another shard", listOf(report(1, "+world +a b"), report(1, "+world a +b")), "shard 2: the report is for shard 1/2"),
    Case("a report has no shard", listOf(report(1, "+world +a b"), """{"shard":null,"steps":[]}"""), "shard 2: shard is not an object"),
)

/** Runs the script for one case and returns its exit code and output. */
fun run(case: Case): Pair<Int, String> {
    val root = Files.createTempDirectory("client-steps").toFile()
    try {
        case.reports.forEachIndexed { index, report ->
            if (report != null) File(root, "client-steps-t-${index + 1}/run/client/report.json").apply { parentFile.mkdirs() }.writeText(report)
        }
        val process = ProcessBuilder(kotlinCommand, script, "--reports", root.path, "--shards", case.reports.size.toString()).redirectErrorStream(true)
        process.environment().apply { launcherVariables.forEach(::remove) }["TARGETS"] = """{"include":[{"target":"t"}]}"""
        val started = process.start()
        val output = started.inputStream.readAllBytes().decodeToString()
        return started.waitFor() to output
    } finally {
        root.deleteRecursively()
    }
}

// The cases do not share files, so they run at the same time; the results are printed in the order of the list.
val results = cases.parallelStream().map { it to run(it) }.toList()
val failures = results.filter { (case, result) ->
    val (exit, output) = result
    val passed = if (case.problem == null) exit == 0 else exit == 1 && case.problem in output
    println("${if (passed) "ok" else "FAILED"}: ${case.name}")
    if (!passed) println(output)
    !passed
}
if (failures.isNotEmpty()) exitProcess(1)
