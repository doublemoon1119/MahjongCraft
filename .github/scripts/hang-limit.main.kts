#!/usr/bin/env kotlinr
@file:Import("json-support.main.kts")

// Runs a command under a hang limit and keeps the evidence of a hang.
//
// Usage: kotlinr hang-limit.main.kts --limit-minutes <n> --evidence <folder> [options] -- <command> [arguments...]
//
// The `kotlinr` command takes every argument that starts with -D or -J as an option of its own JVM, wherever it
// stands, so such an argument never reaches the command. Pass a Gradle system property as
// --system-prop=<name>=<value> instead.
//
// Options:
// - --run-dir <folder>: run records copied as they were at the deadline, for example build/autotest/run.
// - --run-id <id>: recorded in supervisor.json so a collector can match it to its run.
// - --jvm-scope descendants|all: which JVMs count as part of the run. "descendants" (the default) is the command
//   and its own process tree. "all" treats every JVM of the machine as part of it, which also reaches a Gradle
//   daemon the command only connected to; use it only where the machine belongs to the run, as a CI runner does.
// - --latch-file <file>: the hang outcome is also latched as soon as this file exists, so a test can reach the hang
//   path without waiting for the limit.
// - --first-check after-exit: the first check waits until the command has exited, so a test sees an exit and an
//   expired deadline in the same check.
// - --signal-helper <command>: the program that sends SIGSTOP, kill(1) by default; a test replaces it with one that
//   hangs or cannot start.
// - --grace-seconds <n>: the time stopped processes get after SIGTERM, 120 by default; a test shortens it.
//
// Before the command starts, the `kotlinr` command compiles this script, which takes some seconds; the limit counts
// from the start of the command, so a CI step limit leaves room for that, for the evidence and for the stopping.
//
// The command's exit is polled. An exit observed before the deadline keeps the command's exit status and the
// outcome "exited". Otherwise, also when the exit is first observed at or after the deadline, the outcome
// "hang-limit" is latched and written to <evidence>/supervisor.json before anything else, and the supervisor:
// 1. copies the run records (--run-dir) to <evidence>/at-deadline;
// 2. dumps the threads of every JVM in scope to <evidence>/dumps (each attach at most 60 s, all of them 180 s).
//    Gradle daemons go first and are then stopped (SIGSTOP, confirmed through /proc), so they launch no further
//    JVM; a second scan catches a JVM launched before that;
// 3. asks the command, its processes and the game JVMs to stop (SIGTERM), so shutdown hooks can still write an
//    aborted report, and waits up to 120 s;
// 4. freezes what is left (SIGSTOP until a scan finds nothing new, which also catches a child that has not yet
//    started java), kills it, and kills whatever one more scan finds, all within 60 s;
// 5. waits up to 30 s for every killed process to be gone and records those it could not confirm;
// 6. exits with status 124.
// Every wait has a bound and the waits of one stage share its budget, so the whole hang path takes about seven
// minutes after the deadline at most, apart from copying the run records. Cleanup is best effort: a process it misses
// (for example one stuck in the kernel, or one whose parent exited before it was seen) is recorded where it is
// known. On a GitHub-hosted runner the runner ends the job's processes it finds at the end of the job, and the VM is
// discarded afterwards; until then such a process can still write report folders or logs that the collector copies.
// Evidence steps are best effort too: a failure is recorded in supervisor.json and the stopping still runs, and a
// failed stop never skips the forced kills or the final record. A process is identified by its PID and start time
// and only signalled after both are checked. Stopping and freezing use POSIX signals and /proc, so on Windows the
// hang path only dumps and kills.

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.util.concurrent.TimeUnit
import java.util.stream.Stream
import kotlin.system.exitProcess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Exit status of a run that reached the limit. */
val hangExitCode = 124

/** Longest wait for one thread dump. */
val attachLimit = 60.seconds

/** Time all thread dumps share. */
val dumpBudget = 180.seconds

/** Default time stopped processes get to exit after SIGTERM; see --grace-seconds. */
val defaultTerminateGrace = 120.seconds

/** Longest wait for the kernel to report a stopped process. */
val stopConfirmLimit = 10.seconds

/** Interval between checks of the command and of stopping processes. */
val pollInterval = 100.milliseconds

/** Time freezing and killing after the grace period share. */
val freezeBudget = 60.seconds

/** Longest wait for killed processes to be gone, and for a killed helper to be reaped. */
val killConfirmLimit = 30.seconds

/** Scans of a frozen tree before it counts as still changing. */
val freezeRounds = 50

val isLinux = File("/proc/self/stat").isFile

/** The program that sends SIGSTOP; see --signal-helper. */
var signalHelper = "kill"

/** A process identified by its PID and start time. */
data class Tracked(val pid: Long, val start: Instant?, val command: String, val daemon: Boolean)

class Options(
    val limit: Duration,
    val evidence: File,
    val runDir: File?,
    val runId: String?,
    val allJvms: Boolean,
    val latchFile: File?,
    val firstCheckAfterExit: Boolean,
    val signalHelper: String,
    val terminateGrace: Duration,
    val command: List<String>,
)

fun parse(arguments: Array<String>): Options {
    val separator = arguments.indexOf("--")
    require(separator >= 0 && separator < arguments.lastIndex) { "Usage: --limit-minutes <n> --evidence <folder> [options] -- <command>" }
    val named = arguments.take(separator).chunked(2).associate { pair ->
        require(pair.size == 2 && pair[0].startsWith("--")) { "Unexpected argument ${pair.joinToString(" ")}" }
        pair[0] to pair[1]
    }
    val unknown = named.keys - setOf("--limit-minutes", "--evidence", "--run-dir", "--run-id", "--jvm-scope", "--latch-file", "--first-check", "--signal-helper", "--grace-seconds")
    require(unknown.isEmpty()) { "Unknown options $unknown" }
    require(named["--first-check"] in setOf(null, "after-exit")) { "--first-check takes only after-exit" }
    val scope = named["--jvm-scope"] ?: "descendants"
    require(scope == "all" || scope == "descendants") { "--jvm-scope must be all or descendants" }
    return Options(
        limit = requireNotNull(named["--limit-minutes"]?.toLongOrNull()?.takeIf { it >= 0 }) { "--limit-minutes must be a number" }.minutes,
        evidence = File(requireNotNull(named["--evidence"]) { "--evidence is required" }),
        runDir = named["--run-dir"]?.let(::File),
        runId = named["--run-id"],
        allJvms = scope == "all",
        latchFile = named["--latch-file"]?.let(::File),
        firstCheckAfterExit = named["--first-check"] == "after-exit",
        signalHelper = named["--signal-helper"] ?: "kill",
        terminateGrace = named["--grace-seconds"]?.let { value ->
            requireNotNull(value.toLongOrNull()?.takeIf { it >= 0 }) { "--grace-seconds must be a number" }.seconds
        } ?: defaultTerminateGrace,
        command = arguments.drop(separator + 1),
    )
}

/** A tracked process as a JSON object. */
fun Tracked.toMap(): Map<String, Any?> = mapOf("pid" to pid, "start" to start?.toString(), "command" to command, "daemon" to daemon)

/** Replaces a file through a temporary file in the same folder. */
fun writeAtomically(file: File, text: String) {
    file.parentFile?.mkdirs()
    val temporary = File(file.parentFile, "${file.name}.tmp")
    temporary.writeText(text)
    Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}

/** Runs one evidence step; a failure is recorded and does not stop what follows. */
fun attempt(errors: MutableList<String>, what: String, action: () -> Unit) {
    try {
        action()
    } catch (error: Exception) {
        errors += "$what: $error"
    }
}

fun startOf(handle: ProcessHandle): Instant? = handle.info().startInstant().orElse(null)

fun track(handle: ProcessHandle): Tracked {
    val command = handle.info().commandLine().orElse(handle.info().command().orElse(""))
    return Tracked(handle.pid(), startOf(handle), command.take(500), daemon = "GradleDaemon" in command)
}

/**
 * The live handle of a tracked process, or null when the PID is gone or now belongs to another process. A zombie counts
 * as gone, but its /proc entry can vanish at any moment, and an unreadable state does not count as a zombie. The state
 * is therefore read first: a process that vanishes before or after that is no longer alive in the check that follows.
 */
fun live(process: Tracked): ProcessHandle? {
    if (isZombie(process.pid)) return null
    return ProcessHandle.of(process.pid).orElse(null)?.takeIf { it.isAlive && startOf(it) == process.start }
}

fun procState(pid: Long): String? = if (!isLinux) {
    null
} else {
    runCatching { File("/proc/$pid/stat").readText().let { it.substring(it.lastIndexOf(')') + 2).substringBefore(' ') } }.getOrNull()
}

fun isZombie(pid: Long): Boolean = procState(pid).let { it == "Z" || it == "X" }

fun isJava(handle: ProcessHandle): Boolean = handle.info().command().map { File(it).name == "java" || File(it).name == "java.exe" }.orElse(false)

fun findJvms(options: Options, root: ProcessHandle): List<Tracked> {
    val candidates = if (options.allJvms) ProcessHandle.allProcesses() else Stream.concat(Stream.of(root), root.descendants())
    val own = ProcessHandle.current().pid()
    return candidates.filter { it.pid() != own && it.isAlive && isJava(it) }.map(::track).toList()
}

/**
 * Sends a POSIX signal through the signal helper after checking that the process is still the tracked one, at most
 * until [end]; whether the signal was sent is returned, and a helper that fails, cannot start or does not finish is
 * recorded. The check and the signal are not atomic: Linux hands out PIDs cyclically, so a PID is reused only after
 * many other processes have started, and the remaining risk in the moment between them is accepted. The same holds
 * for jcmd, which attaches by PID.
 */
fun signal(process: Tracked, name: String, end: TimeSource.Monotonic.ValueTimeMark, errors: MutableList<String>): Boolean {
    if (!isLinux || live(process) == null) return false
    val remaining = minOf(stopConfirmLimit, -end.elapsedNow())
    if (remaining <= Duration.ZERO) {
        errors += "no time left to send $name to ${process.pid}"
        return false
    }
    val launched = TimeSource.Monotonic.markNow()
    val helper = try {
        ProcessBuilder(signalHelper, "-$name", process.pid.toString()).redirectErrorStream(true).start()
    } catch (error: Exception) {
        errors += "sending $name to ${process.pid} failed: $error"
        return false
    }
    // Starting the helper may itself take time, which counts against the same allowance.
    val left = (remaining - launched.elapsedNow()).coerceAtLeast(Duration.ZERO)
    if (!helper.waitFor(left.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
        helper.destroyForcibly()
        errors += "sending $name to ${process.pid} did not finish"
        return false
    }
    if (helper.exitValue() != 0 && live(process) != null) {
        errors += "sending $name to ${process.pid} failed with exit ${helper.exitValue()}"
        return false
    }
    return true
}

fun waitUntil(limit: Duration, condition: () -> Boolean): Boolean {
    val end = TimeSource.Monotonic.markNow() + limit
    while (!condition()) {
        if (end.hasPassedNow()) return false
        Thread.sleep(pollInterval.inWholeMilliseconds)
    }
    return true
}

fun isStopped(process: Tracked): Boolean = live(process) == null || procState(process.pid).let { it == "T" || it == "t" }

/** Stops a process with SIGSTOP and waits until the kernel reports it stopped, at most until [end]. */
fun stop(process: Tracked, end: TimeSource.Monotonic.ValueTimeMark, errors: MutableList<String>) {
    if (!signal(process, "STOP", end, errors)) return
    if (!waitUntil(minOf(stopConfirmLimit, -end.elapsedNow())) { isStopped(process) }) errors += "process ${process.pid} did not report stopped"
}

/**
 * Stops every process below the roots until a scan finds nothing new. A process forked between a scan and its
 * parent's SIGSTOP appears in the next scan; once a scan adds nothing, nothing below the roots can fork any more.
 */
fun freeze(roots: List<Tracked>, end: TimeSource.Monotonic.ValueTimeMark, errors: MutableList<String>): List<Tracked> {
    val frozen = linkedMapOf<Pair<Long, Instant?>, Tracked>()
    // A failure here, such as a process table too full to start the signal helper, ends the freezing only; the
    // processes found so far are still killed.
    try {
        freezeInRounds(roots, frozen, end, errors)
    } catch (error: Exception) {
        errors += "freezing stopped: $error"
    }
    return frozen.values.toList()
}

fun freezeInRounds(roots: List<Tracked>, frozen: MutableMap<Pair<Long, Instant?>, Tracked>, end: TimeSource.Monotonic.ValueTimeMark, errors: MutableList<String>) {
    repeat(freezeRounds) {
        if (end.hasPassedNow()) {
            errors += "freezing the processes below ${roots.map { it.pid }} ran out of time"
            return
        }
        val fresh = roots.mapNotNull(::live).flatMap { it.descendants().toList() }.map(::track)
            .filter { (it.pid to it.start) !in frozen }
        if (fresh.isEmpty()) return
        fresh.forEach { frozen[it.pid to it.start] = it }
        fresh.forEach { stop(it, end, errors) }
    }
    errors += "the processes below ${roots.map { it.pid }} kept changing after $freezeRounds scans"
}

fun jcmd(): String {
    val home = System.getenv("JAVA_HOME") ?: return "jcmd"
    return File(home, if (isLinux) "bin/jcmd" else "bin/jcmd.exe").path
}

/** Writes a thread dump of one JVM, bounded by the attach limit and what is left of the shared budget. */
fun dump(process: Tracked, folder: File, budgetEnd: TimeSource.Monotonic.ValueTimeMark): Map<String, Any?> {
    val file = File(folder, "${process.pid}.txt")
    val result = mutableMapOf<String, Any?>("pid" to process.pid, "file" to file.name)
    val remaining = -budgetEnd.elapsedNow()
    result["result"] = when {
        remaining <= Duration.ZERO -> "skipped: dump budget used up"
        live(process) == null -> "skipped: process gone"
        else -> try {
            val attachEnd = TimeSource.Monotonic.markNow() + attachLimit
            val jcmd = ProcessBuilder(jcmd(), process.pid.toString(), "Thread.print", "-l")
                .redirectErrorStream(true)
                .redirectOutput(file)
                .start()
            // Starting jcmd may itself take time, which counts against both the attach limit and the shared budget.
            val wait = minOf(-attachEnd.elapsedNow(), -budgetEnd.elapsedNow()).coerceAtLeast(Duration.ZERO)
            if (jcmd.waitFor(wait.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
                "exit ${jcmd.exitValue()}"
            } else {
                jcmd.descendants().forEach { it.destroyForcibly() }
                // Reaping the killed jcmd is charged to the dump budget too.
                val reapTime = minOf(killConfirmLimit, -budgetEnd.elapsedNow()).coerceAtLeast(Duration.ZERO)
                val reaped = jcmd.destroyForcibly().waitFor(reapTime.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                if (reaped) "timed out" else "timed out, and jcmd did not exit when killed"
            }
        } catch (error: Exception) {
            "failed: $error"
        }
    }
    return result
}

fun collectEvidence(options: Options, command: Process, record: MutableMap<String, Any?>, recordFile: File, tracked: MutableList<Tracked>) {
    @Suppress("UNCHECKED_CAST")
    val errors = record["errors"] as MutableList<String>
    val dumps = mutableListOf<Map<String, Any?>>()
    record["dumps"] = dumps
    options.runDir?.takeIf(File::isDirectory)?.let { runDir ->
        attempt(errors, "deadline copy") {
            runDir.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.forEach { file ->
                attempt(errors, "deadline copy of $file") {
                    file.copyTo(File(options.evidence, "at-deadline/${file.relativeTo(runDir).path}"), overwrite = true)
                }
            }
        }
    }
    val folder = File(options.evidence, "dumps").apply { mkdirs() }
    val budgetEnd = TimeSource.Monotonic.markNow() + dumpBudget
    val root = command.toHandle()
    fun take(found: List<Tracked>) {
        val fresh = found.filter { candidate -> tracked.none { it.pid == candidate.pid && it.start == candidate.start } }
        tracked += fresh
        fresh.filter { it.daemon }.forEach { daemon ->
            attempt(errors, "dump of daemon ${daemon.pid}") { dumps += dump(daemon, folder, budgetEnd) }
            stop(daemon, budgetEnd, errors)
        }
    }
    take(findJvms(options, root))
    take(findJvms(options, root))
    tracked.filterNot { it.daemon }.forEach { jvm -> attempt(errors, "dump of ${jvm.pid}") { dumps += dump(jvm, folder, budgetEnd) } }
    record["jvms"] = tracked.map { it.toMap() }
    attempt(errors, "record after dumps") { writeAtomically(recordFile, toJson(record)) }
}

fun terminate(options: Options, command: Process, record: MutableMap<String, Any?>, tracked: List<Tracked>) {
    @Suppress("UNCHECKED_CAST")
    val errors = record["errors"] as MutableList<String>
    val root = command.toHandle()
    val commandTree = listOf(track(root)) + root.descendants().map(::track).toList()
    val daemons = tracked.filter { it.daemon }
    val others = (tracked.filterNot { it.daemon } + commandTree).distinctBy { it.pid to it.start }
    others.forEach { process -> live(process)?.destroy() }
    waitUntil(options.terminateGrace) { others.none { live(it) != null } }
    val survivors = others.filter { live(it) != null }.map { it.pid }
    val frozen = freeze(daemons + others, TimeSource.Monotonic.markNow() + freezeBudget, errors)
    val killed = (frozen + others + daemons).distinctBy { it.pid to it.start }
    killed.forEach { process -> live(process)?.destroyForcibly() }
    val leftovers = findJvms(options, root)
    leftovers.forEach { process -> live(process)?.destroyForcibly() }
    val all = killed + leftovers
    // The killed processes and the command share one confirmation deadline.
    val confirmEnd = TimeSource.Monotonic.markNow() + killConfirmLimit
    waitUntil(killConfirmLimit) { all.none { live(it) != null } }
    val notGone = all.filter { live(it) != null }.map { "${it.pid} (state ${procState(it.pid) ?: "unknown"}, ${it.command})" }
    if (notGone.isNotEmpty()) errors += "processes were still there after they were killed: ${notGone.joinToString()}"
    val commandWait = (-confirmEnd.elapsedNow()).coerceAtLeast(Duration.ZERO)
    if (!command.waitFor(commandWait.inWholeMilliseconds, TimeUnit.MILLISECONDS)) errors += "the command did not exit after it was killed"
    record["killedAfterGrace"] = survivors
    record["killedFrozen"] = frozen.map { it.pid }
    record["killedInFinalScan"] = leftovers.map { it.pid }
}

fun run(options: Options): Int {
    val recordFile = File(options.evidence, "supervisor.json")
    val record = mutableMapOf<String, Any?>(
        "outcome" to "running",
        "limitMinutes" to options.limit.inWholeMinutes,
        "runId" to options.runId,
        "command" to options.command,
    )
    fun save() = writeAtomically(recordFile, toJson(record))
    save()
    val started = TimeSource.Monotonic.markNow()
    val deadline = started + options.limit
    val builder = ProcessBuilder(options.command).inheritIO()
    // kotlin.bat on Windows leaves its own arguments in KOTLIN_OPTS; a nested Kotlin launch would read them.
    builder.environment().keys.removeAll(setOf("KOTLIN_OPTS", "_KOTLIN_RUNNER"))
    val command = builder.start()
    signalHelper = options.signalHelper
    if (options.firstCheckAfterExit) command.waitFor()
    while (true) {
        val exited = !command.isAlive
        // An exit first observed at or after the deadline still counts as reaching the limit.
        if (deadline.hasPassedNow() || options.latchFile?.exists() == true) break
        if (exited) {
            record += mapOf("outcome" to "exited", "exitCode" to command.exitValue(), "elapsedSeconds" to started.elapsedNow().inWholeSeconds)
            save()
            return command.exitValue()
        }
        Thread.sleep(pollInterval.inWholeMilliseconds)
    }
    val errors = mutableListOf<String>()
    record += mapOf("outcome" to "hang-limit", "elapsedSeconds" to started.elapsedNow().inWholeSeconds, "errors" to errors)
    println("::error::The command was not seen finished within ${options.limit.inWholeMinutes} minutes and is stopped as stuck.")
    attempt(errors, "hang record") { save() }
    val tracked = mutableListOf<Tracked>()
    try {
        collectEvidence(options, command, record, recordFile, tracked)
    } catch (error: Exception) {
        errors += "evidence: $error"
    } finally {
        attempt(errors, "stopping") { terminate(options, command, record, tracked) }
        attempt(errors, "final record") { save() }
    }
    println("::error::Thread dumps and the supervisor record are in ${options.evidence}.")
    return hangExitCode
}

exitProcess(run(parse(args)))
