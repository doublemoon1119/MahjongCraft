#!/usr/bin/env kotlin
@file:Import("json-support.main.kts")

// Collects what an automated-test run left behind, whatever state it ended in.
//
// Usage: kotlin autotest-collect.main.kts --run-id <id> --summary-root <folder> [--run-dir <folder>]
//        [--supervisor <folder>] [--out <folder>]
//
// Reads the supervisor record, the summary of the given run ID, the run manifest and the phase records (live and
// the copy taken at the deadline), then writes outcome.md with three independent facts: whether every expected
// report is present, the test result, and the supervisor outcome. When the run is not complete (no summary of this
// run, an incomplete summary, or a supervisor outcome other than "exited"), it also writes incomplete.md and copies
// each phase's report folder, game logs and crash reports next to it.
//
// It never fails because evidence is missing or torn: what cannot be read is listed as such, and the test step itself
// carries the test failure. It exits with status 1 only when it cannot write its own output, so the workflow's raw
// upload of the run directories still runs.

import java.io.File

typealias JsonMap = Map<String, Any?>

/** A JSON file read as an object, or why it could not be: "missing" or "unreadable". */
sealed interface Read {
    data class Found(val value: JsonMap) : Read

    data class Problem(val reason: String) : Read
}

fun readJson(file: File): Read {
    if (!file.isFile) return Read.Problem("missing")
    val value = runCatching { parseJson(file.readText()) }.getOrNull()
    @Suppress("UNCHECKED_CAST")
    return if (value is Map<*, *>) Read.Found(value as JsonMap) else Read.Problem("unreadable")
}

fun Read.describe(): String = when (this) {
    is Read.Found -> "present"
    is Read.Problem -> reason
}

/** A field value as text, whatever its JSON type. */
fun text(value: Any?): String = value as? String ?: toJson(value)

/** A string field, or null when it is absent or not a string. */
fun JsonMap.string(key: String): String? = this[key] as? String

fun JsonMap.isTrue(key: String): Boolean = this[key] == true

/** The objects of an array field; empty when the field is absent or not an array. */
@Suppress("UNCHECKED_CAST")
fun JsonMap.objects(key: String): List<JsonMap> = (this[key] as? List<Any?>).orEmpty().filterIsInstance<Map<*, *>>().map { it as JsonMap }

/** The summary.json of this run under the summary root, or null. */
fun findSummary(root: File, runId: String): Pair<File, JsonMap>? = root.listFiles().orEmpty()
    .sortedBy { it.name }
    .map { File(it, "summary.json") }
    .mapNotNull { file -> (readJson(file) as? Read.Found)?.value?.takeIf { it.string("runId") == runId }?.let { file to it } }
    .lastOrNull()

/** Phase records by file name in a phases folder. */
fun readRecords(folder: File): Map<String, Read> = folder.listFiles { file -> file.name.endsWith(".json") }.orEmpty()
    .sortedBy { it.name }
    .associate { it.nameWithoutExtension to readJson(it) }

/** Copies a folder when it exists and notes the result. */
fun copyFolder(source: File, destination: File, lines: MutableList<String>) {
    if (!source.isDirectory) {
        lines += "  - $source: missing"
        return
    }
    runCatching { source.copyRecursively(destination, overwrite = true) }
        .onSuccess { lines += "  - $source: copied to $destination" }
        .onFailure { lines += "  - $source: copy failed ($it)" }
}

/**
 * Why a phase record cannot be used for this run, or null when its identity, state and paths are valid: the run
 * directory is absolute, a finished phase names its report folder, and a report folder sits directly in the run
 * directory's autotest folder.
 */
fun recordProblem(record: JsonMap, name: String, runId: String): String? {
    val target = record.string("target")
    val phase = record.string("phase")
    val runDirectory = record.string("runDirectory")?.let(::File)
    val folder = record["reportFolder"]
    return when {
        record.string("runId") != runId -> "belongs to run ${text(record["runId"])}"
        target == null || phase == null -> "no target or phase"
        "$target-$phase" != name -> "is for $target $phase"
        record.string("state") !in setOf("launched", "running", "finished") -> "unknown state ${text(record["state"])}"
        runDirectory == null || !runDirectory.isAbsolute || runCatching { runDirectory.canonicalFile }.isFailure -> "no absolute run directory"
        folder == null -> if (record["state"] == "finished") "finished without a report folder" else null
        folder !is String -> "malformed report folder"
        runCatching { File(folder).canonicalFile.parentFile != File(runDirectory, "autotest").canonicalFile }.getOrDefault(true) ->
            "report folder outside ${File(runDirectory, "autotest")}"
        else -> null
    }
}

class Options(val runId: String, val runDir: File, val supervisor: File, val summaryRoot: File, val out: File)

fun parse(arguments: Array<String>): Options {
    val named = arguments.toList().chunked(2).associate { pair ->
        require(pair.size == 2 && pair[0].startsWith("--")) { "Unexpected argument ${pair.joinToString(" ")}" }
        pair[0] to pair[1]
    }
    val unknown = named.keys - setOf("--run-id", "--run-dir", "--supervisor", "--summary-root", "--out")
    require(unknown.isEmpty()) { "Unknown options $unknown" }
    return Options(
        runId = requireNotNull(named["--run-id"]) { "--run-id is required" },
        runDir = File(named["--run-dir"] ?: "build/autotest/run"),
        supervisor = File(named["--supervisor"] ?: "build/autotest/supervisor"),
        summaryRoot = File(requireNotNull(named["--summary-root"]) { "--summary-root is required, for example build/reports/autotest-client" }),
        out = File(named["--out"] ?: "build/autotest/collected"),
    )
}

/** Appends the evidence of an incomplete run to lines and copies its files into the output folder. */
fun describeIncomplete(options: Options, supervisor: JsonMap?, outcome: String, found: Pair<File, JsonMap>?, lines: MutableList<String>) {
    val manifest = readJson(File(options.runDir, "manifest.json"))
    val manifestState = when (manifest) {
        is Read.Found -> if (manifest.value.string("runId") == options.runId) "this run" else "run ${text(manifest.value["runId"])}"
        is Read.Problem -> manifest.reason
    }
    val elapsed = supervisor?.get("elapsedSeconds")
    lines += "- Supervisor: $outcome" + (elapsed?.let { " after ${text(it)} s" } ?: "")
    lines += "- Manifest: $manifestState"
    lines += "- Summary: ${found?.first ?: "none for this run"}"
    found?.second?.objects("entries").orEmpty().forEach { entry ->
        val reason = entry.string("reason")?.let { " - $it" } ?: ""
        lines += "  - ${text(entry["label"])}: ${text(entry["status"])}$reason"
    }
    val snapshots = linkedMapOf(
        "live" to readRecords(File(options.runDir, "phases")),
        "at deadline" to readRecords(File(options.supervisor, "at-deadline/phases")),
    )
    val names = snapshots.values.flatMap { it.keys }.toSortedSet()
    val copied = mutableSetOf<File>()
    lines += listOf("", "## Phases", "")
    if (names.isEmpty()) lines += "- No phase records: no game reached mod initialisation, or Gradle never started the run."
    for (name in names) {
        lines += "- $name"
        val usable = mutableListOf<Pair<String, JsonMap>>()
        for ((label, records) in snapshots) {
            val record = records[name] ?: Read.Problem("missing")
            if (record !is Read.Found) {
                lines += "  - $label: ${record.describe()}"
                continue
            }
            val problem = recordProblem(record.value, name, options.runId)
            lines += "  - $label: state ${text(record.value["state"])}, pid ${text(record.value["pid"])}, " +
                "last update ${text(record.value["updatedAt"])}" + (problem?.let { ", not used: $it" } ?: "")
            if (problem == null) usable += label to record.value
        }
        // A record whose report folder still exists wins, so an existing report is copied even when the other
        // record names a folder that is gone or no folder yet; otherwise the first usable record is used.
        val (label, record) = usable.firstOrNull { (_, record) -> record.string("reportFolder")?.let { File(it).isDirectory } == true }
            ?: usable.firstOrNull()
            ?: continue
        lines += "  - using the $label record"
        val folder = record.string("reportFolder")?.let(::File)
        if (folder != null) {
            val report = readJson(File(folder, "report.json"))
            lines += "  - report: ${if (report is Read.Found) text(report.value["status"]) else report.describe()}"
            if (!copied.add(folder)) lines += "  - $folder: copied with an earlier phase" else copyFolder(folder, File(options.out, "reports/$name"), lines)
        } else {
            lines += "  - report: no report folder yet"
        }
        for (part in listOf("logs", "crash-reports")) {
            val source = File(checkNotNull(record.string("runDirectory")), part)
            if (!copied.add(source)) lines += "  - $source: copied with an earlier phase" else copyFolder(source, File(options.out, "runs/$name/$part"), lines)
        }
    }
    val dumps = supervisor?.objects("dumps").orEmpty()
    if (dumps.isNotEmpty()) {
        lines += listOf("", "## Thread dumps", "")
        dumps.forEach { lines += "- pid ${text(it["pid"])}: ${text(it["result"])} (${File(options.supervisor, "dumps/${text(it["file"])}")})" }
    }
    val errors = (supervisor?.get("errors") as? List<*>).orEmpty()
    if (errors.isNotEmpty()) lines += listOf("", "## Supervisor errors", "") + errors.map { "- ${text(it)}" }
}

fun collect(options: Options) {
    options.out.mkdirs()
    val supervisorRead = readJson(File(options.supervisor, "supervisor.json"))
    // Durations, dumps and errors of another run are not evidence of this one, so only this run's record is kept.
    val supervisor = (supervisorRead as? Read.Found)?.value?.takeIf { it.string("runId") == options.runId }
    val outcome = when {
        supervisorRead !is Read.Found -> supervisorRead.describe()
        supervisor == null -> "record of another run (${text(supervisorRead.value["runId"])})"
        else -> supervisor.string("outcome") ?: "unknown"
    }
    val found = findSummary(options.summaryRoot, options.runId)
    val complete = found?.second?.isTrue("complete")
    val passed = found?.second?.isTrue("passed")
    fun yesNo(value: Boolean?) = when (value) {
        null -> "unknown (no summary of this run)"
        true -> "yes"
        false -> "no"
    }
    File(options.out, "outcome.md").writeText(
        listOf(
            "# Automated test outcome",
            "",
            "- Run: ${options.runId}",
            "- Every expected report present: ${yesNo(complete)}",
            "- Tests passed: ${yesNo(passed)}",
            "- Supervisor: $outcome",
            "- Summary: ${found?.first ?: "none for this run"}",
            "",
        ).joinToString("\n"),
    )
    if (complete == true && outcome == "exited") return
    val lines = mutableListOf("# Incomplete automated test run", "", "- Run: ${options.runId}")
    try {
        describeIncomplete(options, supervisor, outcome, found, lines)
    } catch (error: Exception) {
        // Whatever was gathered is still written.
        lines += listOf("", "Collection stopped early: $error")
    }
    File(options.out, "incomplete.md").writeText(lines.joinToString("\n") + "\n")
}

try {
    collect(parse(args))
} catch (error: Exception) {
    System.err.println("Collecting the automated test evidence failed: $error")
    kotlin.system.exitProcess(1)
}
