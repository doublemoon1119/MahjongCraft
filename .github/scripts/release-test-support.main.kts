// What the self-tests of the release scripts share, imported with @file:Import("release-test-support.main.kts"): running
// commands, a key made for the test, and a server on this machine that answers in place of the real ones. The scripts run
// with the `kotlinr` command, or with the one named by the KOTLIN environment variable.

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.system.exitProcess

/** Variables the Kotlin launcher leaves behind on Windows; a nested launcher would read them as its own. */
val launcherVariables = setOf("KOTLIN_OPTS", "JAVA_OPTS", "_KOTLIN_RUNNER")

val work: File = Files.createTempDirectory("mc-bundle").toFile()
val failures = mutableListOf<String>()

fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

class Outcome(val code: Int, val text: String)

/** Runs a command and returns its exit code and output. */
fun run(command: List<String>, environment: Map<String, String> = emptyMap(), input: String = ""): Outcome {
    val process = ProcessBuilder(command).redirectErrorStream(true)
    process.environment().apply {
        launcherVariables.forEach(::remove)
        listOf("GITHUB_ACTIONS", "GITHUB_OUTPUT", "GITHUB_STEP_SUMMARY").forEach(::remove)
        putAll(environment)
    }
    val started = process.start()
    started.outputStream.use { it.write(input.encodeToByteArray()) }
    val text = started.inputStream.readAllBytes().decodeToString()
    return Outcome(started.waitFor(), text)
}

/** Records a case: the exit code, and a text the output must contain. */
fun expect(name: String, outcome: Outcome, passes: Boolean, text: String) {
    val matches = (outcome.code == 0) == passes && text in outcome.text
    println((if (matches) "ok   " else "FAIL ") + name)
    if (!matches) {
        failures += name
        println(outcome.text.prependIndent("     "))
    }
}

/** Makes a key and returns its fingerprint, private key and public key. */
fun makeKey(password: String): Triple<String, String, File> {
    val home = Files.createTempDirectory("mc-key").toFile()
    fun gpg(vararg arguments: String): String {
        val outcome = run(listOf("gpg", "--homedir", home.invariantSeparatorsPath, "--batch", "--pinentry-mode", "loopback", "--passphrase", password, *arguments))
        check(outcome.code == 0) { "gpg failed: ${outcome.text}" }
        return outcome.text
    }
    try {
        gpg("--quick-generate-key", "Bundle Test <test@example.invalid>", "rsa2048", "sign", "1d")
        val fingerprint = gpg("--with-colons", "--list-keys").lines().first { it.startsWith("fpr:") }.split(":")[9]
        val privateKey = home.resolve("private.asc")
        gpg("--armor", "--output", privateKey.invariantSeparatorsPath, "--export-secret-keys", fingerprint)
        val publicKey = work.resolve("$fingerprint.asc")
        gpg("--armor", "--output", publicKey.invariantSeparatorsPath, "--export", fingerprint)
        return Triple(fingerprint, privateKey.readText(), publicKey)
    } finally {
        run(listOf("gpgconf", "--homedir", home.invariantSeparatorsPath, "--kill", "all"))
        home.deleteRecursively()
    }
}

/** Runs a script with the Kotlin command. */
fun runScript(script: String, vararg arguments: String, environment: Map<String, String> = emptyMap()): Outcome = run(listOf(System.getenv("KOTLIN") ?: "kotlinr", script, *arguments), environment)

/**
 * A server that gives prepared answers.
 *
 * @property requests Every request: its method, address and authorization.
 * @property bodies The content of every request.
 */
class FakeServer {
    private val answers = mutableMapOf<String, ArrayDeque<Pair<Int, String>>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val requests = CopyOnWriteArrayList<String>()
    val bodies = CopyOnWriteArrayList<ByteArray>()
    val address: String get() = "http://127.0.0.1:${server.address.port}"

    init {
        server.createContext("/") { exchange ->
            val path = exchange.requestURI.path
            val authorization = exchange.requestHeaders.getFirst("Authorization") ?: exchange.requestHeaders.getFirst("X-Api-Token")
            requests += "${exchange.requestMethod} ${exchange.requestURI} $authorization"
            bodies += exchange.requestBody.readAllBytes()
            // The last answer for a path is given again and again.
            val prepared = answers["${exchange.requestMethod} $path"] ?: answers[path]
            val (code, text) = prepared?.let { if (it.size > 1) it.removeFirst() else it.first() } ?: (404 to "no answer for $path")
            if (code == 302) exchange.responseHeaders["Location"] = listOf(text)
            val bytes = text.encodeToByteArray()
            exchange.sendResponseHeaders(code, if (code == 204) -1 else bytes.size.toLong())
            exchange.responseBody.use { if (code != 204) it.write(bytes) }
        }
        server.start()
    }

    /** Sets the answers for a path, or for `<method> <path>`. The text of a 302 is the address it leads to. */
    fun answer(path: String, vararg texts: Pair<Int, String>) = answers.set(path, ArrayDeque(texts.toList()))

    fun stop() = server.stop(0)
}

/** Ends the self-test: with an error when a case failed. */
fun finish() {
    if (failures.isNotEmpty()) {
        println("${failures.size} case(s) failed")
        exitProcess(1)
    }
    println("All cases passed")
}
