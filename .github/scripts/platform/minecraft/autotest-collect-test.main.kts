#!/usr/bin/env kotlinr

// Self-test of autotest-collect.main.kts. Needs JAVA_HOME; runs the collector with the `kotlinr` command, or with the
// one named by the KOTLIN environment variable.
//
// One run of the collector reads a run without a summary, so it writes incomplete.md, over phase folders that hold
// the cases below; each case checks the lines the collector writes for one phase. Nothing waits on time: the collector
// runs to completion and its output is read afterwards.

import java.io.File
import java.nio.file.Files
import kotlin.system.exitProcess

val collector = File(__FILE__.parentFile, "autotest-collect.main.kts").absolutePath
val kotlinCommand = System.getenv("KOTLIN") ?: "kotlinr"

/** Variables the Kotlin launcher leaves behind on Windows; a nested launcher would read them as its own. */
val launcherVariables = setOf("KOTLIN_OPTS", "JAVA_OPTS", "_KOTLIN_RUNNER")

val runId = "run-1"

/** A wait as the game writes it, with fields replaced or removed by [change]. */
fun wait(operation: String, change: MutableMap<String, String>.() -> Unit = {}): String {
    val fields = linkedMapOf(
        "id" to "1",
        "owner" to "\"client\"",
        "step" to "\"step\"",
        "operation" to "\"$operation\"",
        "startedGameTime" to "5",
        "startedAt" to "\"2026-01-01T00:00:00Z\"",
        "observation" to "\"seen\"",
        "observedGameTime" to "6",
    )
    fields.change()
    return fields.entries.joinToString(",", "{", "}") { (key, value) -> "\"$key\":$value" }
}

/** A pending-wait record as the game writes it, with fields replaced or removed by [change]. */
fun record(target: String, phase: String, waits: List<String>, change: MutableMap<String, String>.() -> Unit = {}): String {
    val fields = linkedMapOf(
        "runId" to "\"$runId\"",
        "target" to "\"$target\"",
        "phase" to "\"$phase\"",
        "revision" to "3",
        "updatedAt" to "\"2026-01-01T00:00:01Z\"",
        "failedWrites" to "0",
        "waits" to waits.joinToString(",", "[", "]"),
    )
    fields.change()
    return fields.entries.joinToString(",", "{", "}") { (key, value) -> "\"$key\":$value" }
}

val root = Files.createTempDirectory("autotest-collect-test").toFile()
val failures = mutableListOf<String>()
try {
    val live = File(root, "run/phases").apply { mkdirs() }
    val deadline = File(root, "supervisor/at-deadline/phases").apply { mkdirs() }
    File(root, "summaries").mkdirs()
    fun write(folder: File, name: String, text: String) = File(folder, name).writeText(text)

    // A phase with only pending-wait records, valid live and with a malformed wait at the deadline.
    write(live, "lonely-client-pending-waits.json", record("lonely", "client", listOf(wait("lonely wait"))))
    write(deadline, "lonely-client-pending-waits.json", record("lonely", "client", listOf(wait("bad") { remove("id") })))
    // A record naming another phase, with an unreadable phase record beside it.
    write(deadline, "named-client.json", "{broken")
    write(deadline, "named-client-pending-waits.json", record("named", "server", emptyList()))
    write(live, "named-client-pending-waits.json", record("named", "client", listOf(wait("named wait")), change = { put("failedWrites", "2") }))
    // Malformed records and waits.
    write(live, "shape-client-pending-waits.json", record("shape", "client", emptyList()) { remove("waits") })
    write(deadline, "shape-client-pending-waits.json", record("shape", "client", listOf(wait("robot") { put("owner", "\"robot\"") })))
    write(live, "fields-client-pending-waits.json", record("fields", "client", emptyList()) { put("revision", "\"three\"") })
    write(deadline, "fields-client-pending-waits.json", record("fields", "client", listOf(wait("no time") { remove("startedAt") })))
    // A record of another run.
    write(live, "other-client-pending-waits.json", record("other", "client", emptyList()) { put("runId", "\"run-0\"") })

    val out = File(root, "out")
    val arguments = listOf(
        kotlinCommand, collector, "--run-id", runId, "--summary-root", File(root, "summaries").path,
        "--run-dir", File(root, "run").path, "--supervisor", File(root, "supervisor").path, "--out", out.path,
    )
    val builder = ProcessBuilder(arguments).inheritIO()
    builder.environment().keys.removeAll(launcherVariables)
    val exit = builder.start().waitFor()
    if (exit != 0) failures += "collector exited with $exit"
    val lines = File(out, "incomplete.md").takeIf { it.isFile }?.readLines().orEmpty()

    /** The lines the collector wrote under one phase, up to the next phase. */
    fun phase(name: String): List<String> = lines.dropWhile { it != "- $name" }.drop(1).takeWhile { it.startsWith("  ") }

    fun expect(case: String, name: String, vararg expected: String) {
        val section = phase(name)
        val missing = expected.filter { line -> section.none { it.trim() == line } }
        println("${if (missing.isEmpty()) "PASS" else "FAIL"} $case")
        if (missing.isNotEmpty()) failures += "$case: missing $missing in $section"
    }

    expect(
        "a phase with only pending-wait records is listed",
        "lonely-client",
        "- live: missing",
        "- live pending waits (last published, revision 3, taken 2026-01-01T00:00:01Z): 1",
        "- client step: lonely wait, since game time 5 - last seen: seen (game time 6)",
        "- at deadline pending waits: malformed wait",
    )
    expect(
        "a record is checked against its file name even when the phase record is unreadable",
        "named-client",
        "- at deadline: unreadable",
        "- at deadline pending waits: belongs to named server",
        "- live pending waits (last published, revision 3, taken 2026-01-01T00:00:01Z): 1, 2 failed writes before",
    )
    expect(
        "a record without waits or with a wait of an unknown owner is malformed",
        "shape-client",
        "- live pending waits: malformed waits",
        "- at deadline pending waits: malformed wait",
    )
    expect(
        "a record or a wait with a field of the wrong type or missing is malformed",
        "fields-client",
        "- live pending waits: malformed revision, failed writes or time",
        "- at deadline pending waits: malformed wait",
    )
    expect(
        "a record of another run is not used",
        "other-client",
        "- live pending waits: belongs to run run-0",
        "- at deadline pending waits: no record",
    )
} finally {
    root.deleteRecursively()
}

if (failures.isNotEmpty()) {
    failures.forEach { System.err.println("FAILED $it") }
    exitProcess(1)
}
println("All collector cases passed")
