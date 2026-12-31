#!/usr/bin/env kotlinr
@file:Import("json-support.main.kts", "release-support.main.kts", "player-release-support.main.kts")
@file:Import("platform/minecraft/player-files.main.kts")

// Prepares the files players install and publishes them to GitHub Releases. The stores of a platform have a script of their
// own, such as platform/minecraft/store-release.main.kts.
//
// Usage: kotlinr player-release.main.kts <command> --name value ...
//
// stage       Compares two builds of the files of every target that ships to players, checks the version inside each file,
//             and writes them next to the release notes: the changelog section of the released version and what the
//             platform adds to it.
//             --plan <file> --first <folder with <target>/players> --second <folder> --root <checkout> --commit <SHA>
//             --repository <owner/name> --to <folder>
// github      Creates one GitHub Release for each version line with all its files. The tag must exist.
//             --files <folder> --digest <SHA-256> --repository <owner/name>; GITHUB_TOKEN
//
// github can be repeated after a failure: what is already published is checked and left alone.
// stage writes the outputs digest and stores, the names of the stores any of the products uses. For tests, --api replaces the server's address.
//
// stores.json in the folder of the version line gives the product's name, the platform it runs on, and its project on each
// store it uses, which may be none. The platform defines the rest of it.

import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLEncoder
import java.net.http.HttpRequest
import java.util.zip.ZipInputStream

/** The platforms with files for players, by the name the release plan gives them. */
val platforms: Map<String, PlayerPlatform> = mapOf("minecraft" to MinecraftPlayerFiles())

/**
 * The text for players about one version.
 *
 * - Takes the section of the version from the changelog, without its heading and without empty subsections.
 * - Joins wrapped lines, because some sites show every line break. Chinese text is joined without a space.
 * - Points relative links to the files of the released commit.
 *
 * @param changelog The content of the changelog.
 * @param version The released version.
 * @param folder The folder of the changelog, relative to the repository.
 * @param address The address of a file in the released commit without its path, for links and for images.
 * @return The text as Markdown.
 */
fun releaseNotes(changelog: String, version: String, folder: String, address: (image: Boolean) -> String): String {
    val lines = changelog.lines()
    val start = lines.indexOfFirst { Regex("## ${Regex.escape(version)} - \\d{4}-\\d{2}-\\d{2}\\s*").matches(it) }
    check(start >= 0) { "$folder/CHANGELOG.md has no dated section for $version" }
    val section = lines.drop(start + 1).takeWhile { !it.startsWith("## ") }
    val subsections = mutableListOf<Pair<String, MutableList<String>>>()
    section.forEach { line -> if (line.startsWith("### ")) subsections += line.trim() to mutableListOf() else subsections.lastOrNull()?.second?.add(line) }
    val text = subsections.filter { (_, content) -> content.any { it.isNotBlank() } }.joinToString("\n\n") { (title, content) -> "$title\n\n${joinLines(content)}" }
    check(text.isNotEmpty()) { "The section $version of $folder/CHANGELOG.md is empty" }
    return text.replace(Regex("(!?)(\\[[^\\]]*])\\(([^)\\s]+)\\)")) { link ->
        val (image, label, target) = link.destructured
        if (target.startsWith("#") || Regex("[a-z]+:.*").matches(target)) return@replace link.value
        val path = File("/$folder/${target.substringBefore('#')}").normalize().invariantSeparatorsPath.substringAfter('/')
        val anchor = target.substringAfter('#', "").let { if (it.isEmpty()) "" else "#$it" }
        "$image$label(${address(image.isNotEmpty())}/$path$anchor)"
    } + "\n"
}

/** Joins the lines of each paragraph and list item. Code blocks stay as they are. */
fun joinLines(lines: List<String>): String {
    val joined = mutableListOf<String>()
    var code = false
    lines.forEach { line ->
        val fence = line.trimStart().startsWith("```")
        val previous = joined.lastOrNull()
        when {
            fence || code || line.isBlank() || previous.isNullOrBlank() || previous.trimStart().startsWith("```") || Regex("\\s*([-*+]|\\d+\\.|\\||>).*").matches(line) ->
                joined += line.trimEnd()
            else -> joined[joined.lastIndex] = previous + (if (needsSpace(previous.last(), line.trim().first())) " " else "") + line.trim()
        }
        if (fence) code = !code
    }
    return joined.joinToString("\n").trim('\n').replace(Regex("\n{3,}"), "\n\n")
}

/** Whether a line break between two characters stands for a space. Chinese text has none; next to a Latin word it does. */
fun needsSpace(before: Char, after: Char): Boolean {
    fun punctuation(char: Char) = char in '\u3000'..'\u303F' || char in '\uFF00'..'\uFFEF'
    fun chinese(char: Char) = char in '\u3400'..'\u9FFF'
    return !punctuation(before) && !punctuation(after) && !(chinese(before) && chinese(after))
}

/** The entries of a JAR by name, with the names of the JARs inside it. */
fun jarEntries(jar: ByteArray): Map<String, ByteArray> = ZipInputStream(ByteArrayInputStream(jar)).use { zip ->
    generateSequence { zip.nextEntry }.associate { it.name to if (it.name.endsWith(".jar")) ByteArray(0) else zip.readBytes() }
}

fun stage(options: Map<String, String>) {
    val target = File(options.required("to"))
    check(!target.exists()) { "$target already exists" }
    val repository = options.required("repository")
    val commit = options.required("commit")
    val summary = StringBuilder("## Files for players\n")
    val usedStores = sortedSetOf<String>()
    objects(readPlan(options)["releases"]).filter { objects(it["distributions"]).isNotEmpty() }.forEach { release ->
        val version = release["version"].toString()
        val directory = release["directory"].toString()
        val folder = target.resolve(release["id"].toString()).apply { mkdirs() }
        val checkout = File(options.required("root"))
        val root = checkout.resolve(directory)
        val product = parseJson(root.resolve("stores.json").readText()) as Map<*, *>
        listOf("name", "platform").forEach { check(!product[it]?.toString().isNullOrBlank()) { "$directory/stores.json does not give the $it of the product" } }
        val distributions = objects(release["distributions"])
        val platform = distributions.map { distribution ->
            checkNotNull(platforms[distribution["platform"].toString()]) { "${distribution["target"]} is on a platform this script does not know: ${distribution["platform"]}" }
        }.distinct().also { check(it.size == 1) { "The files of ${release["tag"]} are for several platforms" } }.single()
        val stores = (product["stores"] as Map<*, *>).keys.map { it.toString() }
        check(platform.stores.containsAll(stores)) { "$directory/stores.json names stores its platform does not know: ${stores - platform.stores}" }
        usedStores += stores
        val files = distributions.map { distribution ->
            val name = distribution["target"].toString()
            val (first, second) = listOf("first", "second").map { copy ->
                val jars = File(options.required(copy)).resolve("$name/players").listFiles().orEmpty()
                check(jars.size == 1 && jars.single().name.endsWith("-$version.jar")) { "The $copy build of $name should hold one JAR of $version: ${jars.map { it.name }}" }
                jars.single()
            }
            val jar = first.readBytes()
            check(first.name == second.name && jar.contentEquals(second.readBytes())) { "The two builds of $name differ" }
            val file = BuiltFile(first.name, version, jarEntries(jar), distribution["attributes"] as Map<*, *>, product, directory, checkout)
            val description = platform.describe(file)
            check(!folder.resolve(first.name).exists()) { "Two targets build ${first.name}" }
            folder.resolve(first.name).writeBytes(jar)
            val bundled = file.entries.keys.filter { it.endsWith(".jar") }.map { it.substringAfterLast('/').removeSuffix(".jar") }.sorted()
            summary.append("\n### ${first.name}\n\n- SHA-256: `${sha256(jar)}`\n- Contains: ${bundled.joinToString { "`$it`" }}\n")
            file to mapOf("name" to file.name) + description
        }
        val notes = releaseNotes(root.resolve("CHANGELOG.md").readText(), version, directory) { image -> "https://github.com/$repository/${if (image) "raw" else "blob"}/$commit" }
        val page = platform.pageNotes(notes, files.map { it.first })
        folder.resolve(notesName).writeText(page)
        files.forEach { (file) -> folder.resolve(fileNotesName(file.name)).writeText(platform.fileNotes(notes, file)) }
        folder.resolve(releaseName).writeText(
            toJson(mapOf("version" to version, "tag" to release["tag"], "channel" to channel(version), "files" to files.map { it.second }, "product" to product)) + "\n",
        )
        summary.append("\n## Release notes of ${release["tag"]} on GitHub\n\n$page")
        files.forEach { (file) -> summary.append("\n## Release notes of ${file.name} in the stores\n\n${folder.resolve(fileNotesName(file.name)).readText()}") }
    }
    check(target.isDirectory) { "The plan has no files for players" }
    val list = readFolder(target).toSortedMap().entries.joinToString("") { (path, bytes) -> "${sha256(bytes)}  $path\n" }.encodeToByteArray()
    target.resolve(listName).writeBytes(list)
    appendTo("GITHUB_STEP_SUMMARY", summary.toString())
    appendTo("GITHUB_OUTPUT", "digest=${sha256(list)}")
    appendTo("GITHUB_OUTPUT", "stores=${usedStores.joinToString(",")}")
}

/** The release channel the stores know, from the version. */
fun channel(version: String): String = when {
    '-' !in version -> "release"
    "-alpha" in version -> "alpha"
    else -> "beta"
}

/** Whether a release becomes the one GitHub calls the latest: not when a newer version of the same line is published. */
fun isLatest(release: PlayerRelease, releases: List<Map<*, *>>): Boolean {
    fun numbers(tag: String) = tag.substringAfter("/v").split('.').map(String::toInt)
    val line = "${release.tag.substringBefore('/')}/v"
    val newest = releases.filter { it["draft"] == false && it["prerelease"] == false }.map { it["tag_name"].toString() }
        .filter { Regex("${Regex.escape(line)}\\d+\\.\\d+\\.\\d+").matches(it) }
        .maxWithOrNull(compareBy({ numbers(it)[0] }, { numbers(it)[1] }, { numbers(it)[2] }))
    if (release.channel != "release") return false
    return newest == null || numbers(newest).zip(numbers(release.tag)).firstOrNull { (other, own) -> other != own }?.let { (other, own) -> own > other } ?: true
}

fun publishToGitHub(options: Map<String, String>) = approvedReleases(options).forEach { release ->
    val texts = mapOf("name" to release.githubTitle, "body" to release.notes, "prerelease" to (release.channel != "release"))
    val releases = generateSequence(1) { it + 1 }.map { objects(github(options, "releases?per_page=100&page=$it")) }.takeWhile { it.isNotEmpty() }.flatten().toList()
    val existing = releases.firstOrNull { it["tag_name"] == release.tag }
    // Players see nothing until every file is there: the release stays a draft until the last step.
    val draft = existing ?: github(options, "releases", "POST", texts + mapOf("tag_name" to release.tag, "draft" to true)) as Map<*, *>
    val published = draft["draft"] == false
    val assets = objects(draft["assets"]).associateBy { it["name"].toString() }
    check((assets.keys - release.files.map { it.name }.toSet()).isEmpty()) { "The GitHub Release ${release.tag} has other files: ${assets.keys}" }
    release.files.forEach { file ->
        val asset = assets[file.name]
        if (asset != null && asset["state"] == "uploaded" && asset["digest"] == "sha256:${sha256(file.bytes)}") return@forEach
        check(!published) { "The published GitHub Release ${release.tag} does not hold the approved ${file.name}" }
        if (asset != null) github(options, "releases/assets/${asset["id"]}", "DELETE")
        val address = "${draft["upload_url"].toString().substringBefore('{')}?name=${URLEncoder.encode(file.name, Charsets.UTF_8)}"
        val upload = requestTo(address).header("Authorization", "Bearer ${secret("GITHUB_TOKEN")}").header("Content-Type", "application/java-archive")
        val answer = githubAnswer(send(upload.POST(HttpRequest.BodyPublishers.ofByteArray(file.bytes)).build())) as Map<*, *>
        check(answer["state"] == "uploaded") { "GitHub did not store ${file.name}: ${answer["state"]}" }
    }
    val result = if (published) {
        draft
    } else {
        github(options, "releases/${draft["id"]}", "PATCH", texts + mapOf("draft" to false, "make_latest" to isLatest(release, releases).toString())) as Map<*, *>
    }
    report("GitHub: [${release.githubTitle}](${result["html_url"]})")
}

runCommand(
    args,
    mapOf(
        "stage" to ::stage,
        "github" to ::publishToGitHub,
    ),
)
