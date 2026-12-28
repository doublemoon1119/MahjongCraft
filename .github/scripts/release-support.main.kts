@file:Import("json-support.main.kts")

// What the release scripts share, imported with @file:Import("release-support.main.kts"): options, hashes, lists of files,
// gpg and HTTP.

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Duration
import kotlin.system.exitProcess

/** Runs the command named by the first argument; a failed check ends the script with an error GitHub shows. */
fun runCommand(arguments: Array<String>, commands: Map<String, (Map<String, String>) -> Unit>) {
    try {
        require(arguments.isNotEmpty()) { "Name a command" }
        val command = requireNotNull(commands[arguments.first()]) { "Unknown command: ${arguments.first()}" }
        command(options(arguments.drop(1)))
    } catch (invalid: IllegalArgumentException) {
        fail(invalid)
    } catch (invalid: IllegalStateException) {
        fail(invalid)
    }
}

private fun fail(problem: Exception): Nothing {
    println("::error::${problem.message?.replace("\n", "%0A")}")
    exitProcess(1)
}

/** Reads `--name value` pairs. */
fun options(arguments: List<String>): Map<String, String> {
    require(arguments.size % 2 == 0) { "Expected --name value pairs: $arguments" }
    return arguments.chunked(2).associate { (name, value) ->
        require(name.startsWith("--")) { "Expected an option name: $name" }
        name.removePrefix("--") to value
    }
}

fun Map<String, String>.required(name: String): String = requireNotNull(this[name]?.takeIf { it.isNotBlank() }) { "--$name is missing" }

fun secret(name: String): String = System.getenv(name)?.takeIf { it.isNotBlank() } ?: error("$name is not set")

fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

/** Appends text to a file GitHub Actions names in the environment; prints it when run elsewhere. */
fun appendTo(variable: String, text: String) {
    val file = System.getenv(variable)
    if (file.isNullOrEmpty()) println(text) else File(file).appendText("$text\n")
}

/** Reads the lines of a manifest as path to SHA-256. */
fun parseManifest(bytes: ByteArray): Map<String, String> {
    val files = bytes.decodeToString().lines().filter { it.isNotEmpty() }.map { line ->
        val match = checkNotNull(Regex("([0-9a-f]{64}) {2}(\\S+)").matchEntire(line)) { "Unexpected line in the manifest: $line" }
        match.groupValues[2] to match.groupValues[1]
    }
    check(files.isNotEmpty() && files.map { it.first }.distinct().size == files.size) { "The manifest is empty or names a file twice" }
    return files.toMap()
}

/** Reads a folder as path to content. */
fun readFolder(folder: File): Map<String, ByteArray> = folder.walk().filter { it.isFile }.associate { it.relativeTo(folder).invariantSeparatorsPath to it.readBytes() }

/** Keeps the secrets of this script from a program it starts; what the program needs is passed to it directly. */
fun ProcessBuilder.withoutSecrets(): ProcessBuilder = apply {
    environment().keys.removeAll { name -> listOf("_KEY", "_PASSWORD", "_TOKEN", "_USERNAME").any(name::endsWith) }
}

/** Runs gpg with its own home folder and returns its output; fails when gpg does. */
fun gpg(home: File, vararg arguments: String, input: ByteArray = ByteArray(0)): String {
    val process = ProcessBuilder("gpg", "--homedir", home.invariantSeparatorsPath, "--batch", "--no-tty", *arguments).withoutSecrets().redirectErrorStream(true).start()
    process.outputStream.use { it.write(input) }
    val output = process.inputStream.readAllBytes().decodeToString()
    check(process.waitFor() == 0) { "gpg ${arguments.first()} failed:\n$output" }
    return output
}

/** Gives the block a gpg home folder that is deleted afterwards, together with the agent that serves it. */
fun <T> withGpgHome(block: (File) -> T): T {
    val home = Files.createTempDirectory("mc-gpg").toFile()
    home.setReadable(false, false)
    home.setReadable(true, true)
    home.setWritable(false, false)
    home.setWritable(true, true)
    home.setExecutable(false, false)
    home.setExecutable(true, true)
    try {
        return block(home)
    } finally {
        runCatching { ProcessBuilder("gpgconf", "--homedir", home.invariantSeparatorsPath, "--kill", "all").withoutSecrets().start().waitFor() }
        home.deleteRecursively()
    }
}

/** The fingerprints of the primary keys in a gpg home folder. */
fun primaryKeys(home: File): List<String> = gpg(home, "--with-colons", "--list-keys").lines()
    .zipWithNext()
    .filter { (key, _) -> key.startsWith("pub:") }
    .map { (_, fingerprint) -> fingerprint.split(":")[9] }

val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).followRedirects(HttpClient.Redirect.NORMAL).build()

fun requestTo(address: String): HttpRequest.Builder = HttpRequest.newBuilder(URI(address)).timeout(Duration.ofMinutes(10)).header("User-Agent", "mahjongcraft-release")

/**
 * Sends a request. A GET is repeated while the service is busy, answers with a server error or cannot be reached: up to six
 * attempts, which wait about a minute in all. Every other request is sent once, because it may have taken effect.
 */
fun send(request: HttpRequest, client: HttpClient = http): HttpResponse<String> {
    var pause = Duration.ofSeconds(2)
    repeat(if (request.method() == "GET") 5 else 0) {
        val problem = try {
            val answer = client.send(request, HttpResponse.BodyHandlers.ofString())
            if (answer.statusCode() != 429 && answer.statusCode() < 500) return answer
            answer.statusCode().toString()
        } catch (failure: IOException) {
            failure.toString()
        }
        println("No answer from ${request.uri().host} yet ($problem), asking again in ${pause.toSeconds()} seconds")
        Thread.sleep(pause.toMillis())
        pause = pause.multipliedBy(2)
    }
    return client.send(request, HttpResponse.BodyHandlers.ofString())
}

/** Calls the GitHub API and returns the JSON value it answers with, or null when the answer is empty. */
fun github(options: Map<String, String>, path: String, method: String = "GET", body: Any? = null): Any? {
    val content = if (body == null) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofString(toJson(body))
    val request = requestTo("${options["api"] ?: "https://api.github.com"}/repos/${options.required("repository")}/$path").method(method, content)
    return githubAnswer(send(request.header("Authorization", "Bearer ${secret("GITHUB_TOKEN")}").header("Accept", "application/vnd.github+json").build()))
}

/** Reads an answer of the GitHub API; fails when the call did. */
fun githubAnswer(response: HttpResponse<String>): Any? {
    check(response.statusCode() in 200..299) { "GitHub answered ${response.statusCode()} to ${response.request().method()} ${response.uri().path}: ${response.body()}" }
    return response.body().takeIf { it.isNotBlank() }?.let(::parseJson)
}

/** The objects in a JSON array. */
fun objects(value: Any?): List<Map<*, *>> = (value as List<*>).map { it as Map<*, *> }

/** Reads a release plan. */
fun readPlan(options: Map<String, String>): Map<*, *> {
    val plan = parseJson(File(options.required("plan")).readText()) as Map<*, *>
    check(plan["schemaVersion"] == 1L) { "Unknown version of the release plan: ${plan["schemaVersion"]}" }
    return plan
}

/**
 * One part of a multipart form.
 *
 * @property name The field's name.
 * @property content The field's value.
 * @property type The media type of the value.
 * @property file The file name, or null for a plain field.
 */
class FormPart(val name: String, val content: ByteArray, val type: String, val file: String? = null)

/** Fills a request with a multipart form. */
fun HttpRequest.Builder.postForm(parts: List<FormPart>): HttpRequest.Builder {
    val boundary = "mahjongcraft-${sha256(parts.last().content).take(32)}"
    val body = ByteArrayOutputStream()
    parts.forEach { part ->
        val file = part.file?.let { "; filename=\"$it\"" }.orEmpty()
        body.write("--$boundary\r\nContent-Disposition: form-data; name=\"${part.name}\"$file\r\nContent-Type: ${part.type}\r\n\r\n".encodeToByteArray())
        body.write(part.content)
        body.write("\r\n".encodeToByteArray())
    }
    body.write("--$boundary--\r\n".encodeToByteArray())
    return header("Content-Type", "multipart/form-data; boundary=$boundary").POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
}
