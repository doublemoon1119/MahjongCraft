#!/usr/bin/env kotlinr
@file:Import("json-support.main.kts")

// Self-test of hang-limit.main.kts. Needs JAVA_HOME; runs the supervisor with the `kotlinr` command, or with the one
// named by the KOTLIN environment variable.
//
// Every case waits on explicit conditions, never on elapsed time: a stuck JVM writes a ready file and then never
// exits, the test waits for that file and latches the hang outcome through --latch-file instead of the limit. The
// deadline rule uses a zero limit, and --first-check after-exit makes the first check see the exit and the expired
// deadline together. The case with a fake Gradle daemon that keeps launching processes needs POSIX signals and runs on
// Linux only. The JSON reading and writing the CI scripts share is checked first.

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

val supervisor = File(__FILE__.parentFile, "hang-limit.main.kts").absolutePath
val kotlinCommand = System.getenv("KOTLIN") ?: "kotlinr"
val java = File(System.getenv("JAVA_HOME"), if (File("/proc/self").isDirectory) "bin/java" else "bin/java.exe").path
val isLinux = File("/proc/self/stat").isFile

/** Upper bound for a wait on an explicit condition; reaching it fails the case instead of retrying. */
val conditionBound = 5.minutes

/** Variables the Kotlin launcher leaves behind on Windows; a nested launcher would read them as its own. */
val launcherVariables = setOf("KOTLIN_OPTS", "JAVA_OPTS", "_KOTLIN_RUNNER")

val failures = mutableListOf<String>()

fun check(case: String, passed: Boolean, detail: () -> String) {
    if (!passed) failures += "$case: ${detail()}"
}

fun supervise(
    folder: File,
    limitMinutes: Int,
    vararg command: String,
    latch: File? = null,
    runDir: File? = null,
    firstCheckAfterExit: Boolean = false,
    signalHelper: String? = null,
): Process {
    val arguments = mutableListOf(kotlinCommand, supervisor, "--limit-minutes", "$limitMinutes", "--evidence", File(folder, "evidence").path)
    latch?.let { arguments += listOf("--latch-file", it.path) }
    if (firstCheckAfterExit) arguments += listOf("--first-check", "after-exit")
    signalHelper?.let { arguments += listOf("--signal-helper", it) }
    // The fixtures that outlive SIGTERM ignore it on purpose, so a long grace period would only add waiting.
    arguments += listOf("--grace-seconds", "5")
    runDir?.let { arguments += listOf("--run-dir", it.path) }
    val builder = ProcessBuilder(arguments + "--" + command).inheritIO()
    // kotlin.bat on Windows leaves its own arguments in KOTLIN_OPTS, so a nested `kotlinr` would run this test again.
    builder.environment().keys.removeAll(launcherVariables)
    return builder.start()
}

@Suppress("UNCHECKED_CAST")
fun record(folder: File): Map<String, Any?> = parseJson(File(folder, "evidence/supervisor.json").readText()) as Map<String, Any?>

/** The objects of an array field; empty when the field is absent. */
@Suppress("UNCHECKED_CAST")
fun Map<String, Any?>.objects(key: String): List<Map<String, Any?>> = (this[key] as? List<Any?>).orEmpty().filterIsInstance<Map<String, Any?>>()

/** Kills a process left running by a failed case together with everything below it. */
fun stopTree(process: Process) {
    process.descendants().forEach { it.destroyForcibly() }
    if (!process.destroyForcibly().waitFor(conditionBound.inWholeSeconds, TimeUnit.SECONDS)) failures += "teardown: process ${process.pid()} did not exit"
}

fun awaitExit(process: Process): Int? = if (process.waitFor(conditionBound.inWholeSeconds, TimeUnit.SECONDS)) process.exitValue() else null

fun awaitReady(case: String, process: Process, ready: File): Long? {
    val end = TimeSource.Monotonic.markNow() + conditionBound
    while (ready.length() == 0L) {
        if (!process.isAlive || end.hasPassedNow()) {
            failures += "$case: the JVM did not become ready"
            return null
        }
        Thread.sleep(100)
    }
    return ready.readText().trim().toLong()
}

/** Whether a process still runs; a zombie, or a process whose /proc entry is already gone, does not. */
fun running(pid: Long): Boolean {
    val handle = ProcessHandle.of(pid).orElse(null) ?: return false
    if (!handle.isAlive) return false
    if (!isLinux) return true
    val state = runCatching { File("/proc/$pid/stat").readText().let { it.substring(it.lastIndexOf(')') + 2).substringBefore(' ') } }.getOrNull()
    return state != null && state != "Z" && state != "X"
}

/** Waits until none of the processes runs; returns those still running at the bound. */
fun awaitGone(pids: () -> List<Long>): List<Long> {
    val end = TimeSource.Monotonic.markNow() + conditionBound
    while (true) {
        val left = pids().filter(::running)
        if (left.isEmpty() || end.hasPassedNow()) return left
        Thread.sleep(100)
    }
}

fun case(name: String, body: (File) -> Unit) {
    val folder = Files.createTempDirectory("hang-limit-test").toFile()
    try {
        body(folder)
    } catch (error: Exception) {
        failures += "$name: $error"
    } finally {
        folder.deleteRecursively()
    }
    println("${if (failures.none { it.startsWith("$name:") }) "PASS" else "FAIL"} $name")
}

val stuckSource = """
    public class Stuck {
        public static void main(String[] args) throws Exception {
            java.nio.file.Path ready = java.nio.file.Path.of(args[0]);
            java.nio.file.Path partial = java.nio.file.Path.of(args[0] + ".tmp");
            java.nio.file.Files.writeString(partial, Long.toString(ProcessHandle.current().pid()));
            java.nio.file.Files.move(partial, ready, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            Thread.sleep(Long.MAX_VALUE);
        }
    }
""".trimIndent()

val fakeDaemonSource = """
    public class FakeDaemon {
        public static void main(String[] args) throws Exception {
            java.nio.file.Path ready = java.nio.file.Path.of(args[0]);
            java.nio.file.Path partial = java.nio.file.Path.of(args[0] + ".tmp");
            // args[3] is the number of shells to launch before it reports ready and stops launching, or "endless".
            int limit = args[3].equals("endless") ? Integer.MAX_VALUE : Integer.parseInt(args[3]);
            for (int launched = 0; ; launched++) {
                // The marker is the shell's own name ($0), and the shell starts nothing itself: it ignores SIGTERM, so
                // only the supervisor's forced kill ends it, and waits for ever to open a FIFO nobody writes to.
                if (launched < limit) new ProcessBuilder("bash", "-c", "trap '' TERM; read -r _ < \"$1\"", args[1], args[2]).start();
                // An endless daemon is ready after its first launch, a limited one once it has launched them all.
                boolean done = limit == Integer.MAX_VALUE || launched + 1 >= limit;
                if (done && !java.nio.file.Files.exists(ready)) {
                    java.nio.file.Files.writeString(partial, Long.toString(ProcessHandle.current().pid()));
                    java.nio.file.Files.move(partial, ready, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                }
                Thread.sleep(50);
            }
        }
    }
""".trimIndent()

case("the shared JSON reading and writing") { _ ->
    val name = "the shared JSON reading and writing"
    val value = mapOf(
        "text" to "quote \" backslash \\ newline \n tab \t control \u0001 中文",
        "numbers" to listOf(0L, -12L, 3.5, 1.0E-3),
        "flags" to listOf(true, false, null),
        "nested" to mapOf("empty" to emptyMap<String, Any?>(), "list" to emptyList<Any?>()),
    )
    check(name, parseJson(toJson(value)) == value) { "round trip of $value gave ${parseJson(toJson(value))}" }
    check(name, parseJson(" { \"a\" : [ 1 , \"\\u4e2d\" ] } ") == mapOf("a" to listOf(1L, "中"))) { "whitespace and unicode escapes" }
    for (bad in listOf("", "{", "[1,]", "{\"a\" 1}", "tru", "01", "\"a", "1 2", "{\"a\":1}x", "\"\\u+001\"", "\"\\u12\"", "1e400")) {
        check(name, runCatching { parseJson(bad) }.exceptionOrNull() is JsonSyntaxException) { "'$bad' was accepted" }
    }
}

case("a command's exit status passes through") { folder ->
    val name = "a command's exit status passes through"
    val passing = supervise(folder, 60, java, "-version")
    try {
        val code = awaitExit(passing)
        check(name, code == 0 && record(folder)["outcome"] == "exited") { "exit $code, ${record(folder)}" }
    } finally {
        stopTree(passing)
    }
    val failing = supervise(folder, 60, java, "-no-such-option")
    try {
        val code = awaitExit(failing)
        check(name, code != null && code != 0 && record(folder)["exitCode"] == code.toLong()) { "exit $code, ${record(folder)}" }
    } finally {
        stopTree(failing)
    }
    val waited = supervise(folder, 60, java, "-version", firstCheckAfterExit = true)
    try {
        val code = awaitExit(waited)
        check(name, code == 0 && record(folder)["outcome"] == "exited") { "after-exit check: exit $code, ${record(folder)}" }
    } finally {
        stopTree(waited)
    }
}

case("an exit observed at the deadline counts as the limit") { folder ->
    val name = "an exit observed at the deadline counts as the limit"
    // The command may still run at the first check here, so this checks immediate expiry.
    val immediate = supervise(folder, 0, java, "-version")
    try {
        val code = awaitExit(immediate)
        check(name, code == 124 && record(folder)["outcome"] == "hang-limit") { "exit $code, ${record(folder)}" }
    } finally {
        stopTree(immediate)
    }
    // Here the first check sees both the exit and the expired deadline, and the deadline wins.
    val both = supervise(folder, 0, java, "-version", firstCheckAfterExit = true)
    try {
        val code = awaitExit(both)
        check(name, code == 124 && record(folder)["outcome"] == "hang-limit") { "exit and deadline together: exit $code, ${record(folder)}" }
    } finally {
        stopTree(both)
    }
}

case("a stuck JVM is dumped and stopped") { folder ->
    File(folder, "Stuck.java").writeText(stuckSource)
    val ready = File(folder, "ready.txt")
    val latch = File(folder, "latch")
    val runDir = File(folder, "run").apply { mkdirs() }
    File(runDir, "manifest.json").writeText("""{"runId": "self-test"}""")
    val process = supervise(folder, 60, java, File(folder, "Stuck.java").path, ready.path, latch = latch, runDir = runDir)
    try {
        val jvm = awaitReady("a stuck JVM is dumped and stopped", process, ready) ?: return@case
        latch.createNewFile()
        val code = awaitExit(process)
        val result = record(folder)
        val dump = result.objects("dumps").firstOrNull { it["pid"] == jvm }
        check("a stuck JVM is dumped and stopped", code == 124 && result["outcome"] == "hang-limit") { "exit $code, $result" }
        check("a stuck JVM is dumped and stopped", dump?.get("result") == "exit 0") { "$result" }
        check("a stuck JVM is dumped and stopped", File(folder, "evidence/dumps/$jvm.txt").readText().contains("Stuck.main")) { "no Stuck.main in the dump" }
        check("a stuck JVM is dumped and stopped", File(folder, "evidence/at-deadline/manifest.json").isFile) { "no deadline copy of the run records" }
        check("a stuck JVM is dumped and stopped", awaitGone { listOf(jvm) }.isEmpty()) { "the stuck JVM is still running" }
        check("a stuck JVM is dumped and stopped", (result["errors"] as? List<*>)?.isEmpty() == true) { "$result" }
    } finally {
        stopTree(process)
    }
}

/**
 * Runs a fake Gradle daemon under the supervisor and checks that the daemon and every process it launched are gone at
 * the end. With kill(1) the daemon keeps launching processes and freezing has to stop it. [signalHelper] replaces
 * kill(1) for SIGSTOP; with one that fails, nothing can be frozen, so the daemon launches a fixed number of processes
 * before it reports ready and then stops launching: the supervisor records the signal failures and its forced kills
 * still end the daemon and every process it launched.
 */
fun daemonCase(name: String, signalHelper: String?, expectSignalErrors: Boolean) = case(name) { folder ->
    File(folder, "FakeDaemon.java").writeText(fakeDaemonSource)
    val ready = File(folder, "ready.txt")
    val latch = File(folder, "latch")
    val fifo = File(folder, "never-written")
    check(name, ProcessBuilder("mkfifo", fifo.path).inheritIO().start().waitFor() == 0) { "mkfifo failed" }
    val marker = "hang-limit-test-${ProcessHandle.current().pid()}-${folder.name}"
    // setsid puts the fake daemon in its own session, as a real Gradle daemon is, while it stays below the command so
    // the descendants scope finds it; the "GradleDaemon" argument makes the supervisor treat it as one. A daemon the
    // command only connects to is reached through the "all" scope, which this test cannot use without touching other
    // JVMs of the machine.
    val process = supervise(
        folder,
        60,
        "bash",
        "-c",
        "setsid \"$java\" \"${File(folder, "FakeDaemon.java").path}\" \"${ready.path}\" $marker \"${fifo.path}\" ${if (signalHelper == null) "endless" else "5"} GradleDaemon & wait",
        latch = latch,
        signalHelper = signalHelper,
    )
    fun marked() = ProcessHandle.allProcesses().filter { handle -> handle.info().commandLine().orElse("").contains(marker) }.toList()
    try {
        val daemon = awaitReady(name, process, ready) ?: return@case
        val shells = marked().map { it.pid() }.toSet()
        latch.createNewFile()
        val code = awaitExit(process)
        val result = record(folder)
        val daemons = result.objects("jvms").filter { it["daemon"] == true }.map { it["pid"] }
        val errors = (result["errors"] as? List<*>).orEmpty()
        check(name, code == 124) { "exit $code" }
        check(name, daemon in daemons) { "$result" }
        check(name, awaitGone { listOf(daemon) }.isEmpty()) { "the daemon is still running" }
        check(name, awaitGone { marked().map { it.pid() } }.isEmpty()) { "a process launched by the daemon is still running" }
        // The launched shells ignore SIGTERM, so they outlive the grace period and only the forced kills end them.
        val forced = (result["killedAfterGrace"] as? List<*>).orEmpty() + (result["killedFrozen"] as? List<*>).orEmpty()
        check(name, forced.any { it in shells }) { "no launched shell reached the forced kills: $result" }
        if (expectSignalErrors) {
            check(name, errors.any { "sending STOP" in it.toString() }) { "no signal failure recorded: $result" }
        } else {
            check(name, errors.isEmpty()) { "$result" }
        }
    } finally {
        stopTree(process)
        marked().forEach { it.destroyForcibly() }
    }
}

if (isLinux) {
    daemonCase("a daemon that keeps launching processes is frozen and stopped", signalHelper = null, expectSignalErrors = false)
    daemonCase("a signal helper that cannot start does not prevent the kills", signalHelper = "/nonexistent/signal-helper", expectSignalErrors = true)
    val hangingHelper = Files.createTempFile("hang-limit-test-helper", ".sh").toFile().apply {
        writeText("#!/bin/sh\nexec sleep 100000\n")
        setExecutable(true)
        deleteOnExit()
    }
    daemonCase("a signal helper that hangs does not prevent the kills", signalHelper = hangingHelper.path, expectSignalErrors = true)
}

if (failures.isNotEmpty()) {
    failures.forEach { System.err.println("FAILED $it") }
    exitProcess(1)
}
println("All hang-limit cases passed")
