@file:Import("json-support.main.kts", "release-support.main.kts")

// What the scripts that publish files for players share, imported with @file:Import("player-release-support.main.kts"): the
// folder player-release.main.kts stage writes, reading it back, and what a platform adds to it.
//
// The list players.sha256 names every file with its hash. Its own SHA-256 identifies the approved files; every step after
// stage takes it and refuses anything else.

import java.io.File

/** The list of the files with their hashes. */
val listName = "players.sha256"

/** The description of a release that stage writes for the later steps. */
val releaseName = "release.json"

/** The release notes for the page with all files. The notes of one file are named after it, see [fileNotesName]. */
val notesName = "notes.md"

/** The name of the release notes of one file. */
fun fileNotesName(file: String): String = "$file.md"

/**
 * A file for players that two builds agree on.
 *
 * @property name The file name.
 * @property version The released version.
 * @property entries The entries of the JAR by name. The JARs inside it are empty.
 * @property attributes What the target says about itself, such as its loader.
 * @property product What stores.json says about the product.
 * @property directory The folder of the version line, relative to the repository.
 * @property root The checkout of the released commit.
 */
class BuiltFile(
    val name: String,
    val version: String,
    val entries: Map<String, ByteArray>,
    val attributes: Map<*, *>,
    val product: Map<*, *>,
    val directory: String,
    val root: File,
)

/** What a platform knows about its files for players. */
interface PlayerPlatform {
    /** The stores its own script can publish to. */
    val stores: Set<String>

    /** Checks the version inside a file and returns what release.json says about the file besides its name. */
    fun describe(file: BuiltFile): Map<String, Any?>

    /** The release notes for the page with all [files]: the changelog in [notes] and what the platform adds. */
    fun pageNotes(notes: String, files: List<BuiltFile>): String

    /** The release notes of one [file] in a store: the changelog in [notes] and what the platform adds. */
    fun fileNotes(notes: String, file: BuiltFile): String
}

/**
 * One approved release for players.
 *
 * @property folder The folder with the files and their release notes.
 * @property content What release.json says.
 */
class PlayerRelease(val folder: File, private val content: Map<*, *>) {
    val tag = content["tag"].toString()
    val channel = content["channel"].toString()
    val notes = folder.resolve(notesName).readText()
    val product = content["product"] as Map<*, *>
    val title = "${product["name"]} ${content["version"]}"

    /** The title of the GitHub Release; it names the platform, because the repository has more than one product. */
    val githubTitle = "$title for ${product["platform"]}"
    val files = objects(content["files"]).map { PlayerFile(this, it) }
}

/**
 * One file of a release.
 *
 * @property release The release it belongs to.
 * @property content What release.json says about it, which depends on the platform.
 */
class PlayerFile(val release: PlayerRelease, val content: Map<*, *>) {
    val name = content["name"].toString()
    val bytes = release.folder.resolve(name).readBytes()
    val notes = release.folder.resolve(fileNotesName(name)).readText()
}

/** Reads the approved files; fails when anything is not what stage wrote. */
fun approvedReleases(options: Map<String, String>): List<PlayerRelease> {
    val folder = File(options.required("files"))
    val list = folder.resolve(listName).readBytes()
    val expected = options.required("digest")
    check(sha256(list) == expected) { "The list of files is not the approved one: its SHA-256 is ${sha256(list)}, expected $expected" }
    val approved = parseManifest(list)
    val actual = (readFolder(folder) - listName).mapValues { sha256(it.value) }
    val different = (approved.keys + actual.keys).filter { approved[it] != actual[it] }.sorted()
    check(different.isEmpty()) { "The files are not the approved ones: $different" }
    return approved.keys.filter { it.endsWith("/$releaseName") }.sorted().map { path ->
        PlayerRelease(folder.resolve(path).parentFile, parseJson(folder.resolve(path).readText()) as Map<*, *>)
    }
}

/** Puts what was published into the log and the summary. */
fun report(text: String) {
    println(text)
    if (!System.getenv("GITHUB_STEP_SUMMARY").isNullOrEmpty()) appendTo("GITHUB_STEP_SUMMARY", "- $text")
}
