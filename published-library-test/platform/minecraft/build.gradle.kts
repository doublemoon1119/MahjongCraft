import groovy.json.JsonSlurper
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(mc.plugins.fabric.loom) apply false
    alias(mc.plugins.fabric.loom.unobfuscated) apply false
    alias(mc.plugins.moddev.legacyforge) apply false
    alias(mc.plugins.moddev) apply false
}

/** 存放發布結果的 Maven repository。 */
val libraryRepository: File = rootDir.resolve(providers.gradleProperty("mahjongcraft.libraryRepository").get()).canonicalFile

/** 主專案這次要發布的內容。只在檢查即將上傳的檔案時有值，其餘的函式庫這時從 Maven Central 取得已經發布的版本。 */
val bundlePublications: List<String> = providers.gradleProperty("mahjongcraft.bundlePublications").orNull.orEmpty().split(",").filter { it.isNotEmpty() }

/** 取得一個 Minecraft 版本使用的 Java 版本。與 Minecraft 無關的部分使用最舊的版本，每個 Minecraft 版本才都能使用。 */
fun minecraftJavaVersion(minecraftVersion: String): Int = when (minecraftVersion) {
    "v26.1.2" -> 25
    "v1.21.1" -> 21
    else -> 17
}

// 檢查即將上傳的檔案時，要發布的函式庫只能是那些檔案的版本。依賴要求同一個或更新的版本號碼、卻不是它時失敗，否則 Gradle 會改從
// Maven Central 取得較新的版本，實際測到的就不是要發布的檔案。
val releasedVersions: Map<String, String> = bundlePublications.associate { coordinates -> coordinates.split(":").let { "${it[0]}:${it[1]}" to it[2] } }
allprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            val released = releasedVersions["${requested.group}:${requested.name}"] ?: return@eachDependency
            fun numbers(version: String) = version.substringBefore('-').split('.').map(String::toInt)
            val newer = numbers(requested.version.orEmpty().ifEmpty { "0" }).zip(numbers(released)).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: true
            check(requested.version == released || !newer) { "$requested was requested, but this release holds $released" }
        }
    }
}

subprojects {
    // 專案自己的函式庫只從這次發布的位置或 Maven Central 取得，不使用載入器外掛加入的其他 repository。
    repositories.withType<MavenArtifactRepository>().configureEach {
        if (name != "publishedMinecraftApi" && url.host != "repo.maven.apache.org") content { excludeGroup("com.doublemoon1119.mahjongcraft") }
    }
    repositories {
        // 專案自己的函式庫只從這次發布的位置取得，不使用網路上或本機快取的其他版本。
        exclusiveContent {
            forRepository {
                maven(libraryRepository) {
                    name = "publishedMinecraftApi"
                    // 只用原版 Minecraft 編譯的專案不讀 Gradle 的中繼資料，和 Maven 一樣只靠 POM 取得依賴。
                    if (project.name == "mod") {
                        metadataSources {
                            mavenPom()
                            ignoreGradleMetadataRedirection()
                        }
                    }
                }
            }
            filter {
                if (bundlePublications.isEmpty()) includeGroup("com.doublemoon1119.mahjongcraft")
                bundlePublications.map { it.split(":") }.forEach { (group, name, version) -> includeVersion(group, name, version) }
            }
        }
        // Kotlin for Forge 只發布在作者自己的 Maven 倉庫。
        exclusiveContent {
            forRepository { maven("https://thedarkcolour.github.io/KotlinForForge/") { name = "KotlinForForge" } }
            filter { includeGroup("thedarkcolour") }
        }
        mavenCentral()
        maven("https://maven.fabricmc.net/")
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        extensions.configure<KotlinJvmProjectExtension> {
            jvmToolchain(minecraftJavaVersion(project.path.removePrefix(":").substringBefore(":")))
            compilerOptions.allWarningsAsErrors.set(true)
        }
    }
}

/**
 * 一個 Minecraft 版本要發布的 API。
 *
 * @property dump 這個版本的 ABI 基準；發布的類別必須和它列出的完全相同。
 * @property javaVersion 這個版本使用的 Java 版本。
 */
data class ExpectedVersion(
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) val dump: File,
    @get:Input val javaVersion: Int,
)

/**
 * 確認發布的 Minecraft API 只有這次選擇的 Minecraft 版本、檔案齊全，而且內容正好是基準列出的 API。
 *
 * 函式庫的名稱發布後不能更改，所以期望的名稱直接寫在這裡。
 */
abstract class CheckPublishedMinecraftApi : DefaultTask() {
    /** 這次檢查的 Minecraft 版本，例如 `v1.21.1`，與各自應有的內容。 */
    @get:Nested
    abstract val minecraftVersions: MapProperty<String, ExpectedVersion>

    /** 發布的版本號碼。 */
    @get:Input
    abstract val apiVersion: Property<String>

    /** 這次一起發布的 Minecraft API 的名稱，包括這次沒有選擇的 Minecraft 版本；沒有發布計畫時為空。 */
    @get:Input
    abstract val releasedNames: SetProperty<String>

    /** 存放發布結果的資料夾。 */
    @get:Internal
    abstract val repository: DirectoryProperty

    /** 比對名稱、檔案與 JAR 的內容。 */
    @TaskAction
    fun check() {
        val group = repository.get().asFile.resolve("com/doublemoon1119/mahjongcraft")
        val versions = minecraftVersions.get().mapKeys { (version, _) -> "mahjong-minecraft-$version-api" }
        val expected = (setOf("mahjong-minecraft-api", "mahjong-minecraft-api-jvm") + versions.keys).toSortedSet()
        val published = group.list().orEmpty().filter { "minecraft" in it }.toSortedSet()
        val released = releasedNames.get().ifEmpty { expected }.toSortedSet()
        check(released.containsAll(expected)) { "The release leaves out the Minecraft libraries ${expected - released}" }
        check(published == released) { "Expected the Minecraft libraries $released, but found $published" }
        released.forEach { name ->
            val endings = listOf(".pom", ".module", ".jar", "-sources.jar", "-javadoc.jar") + listOf("-kotlin-tooling-metadata.json").filter { name == "mahjong-minecraft-api" }
            checkFiles(group.resolve(name), endings.map { group.publishedFile(name, it) }, bundled = releasedNames.get().isNotEmpty())
        }
        versions.forEach { (name, version) ->
            checkMetadata(name, group.publishedFile(name, ".pom").readText(), group.publishedFile(name, ".module").readText(), version.javaVersion)
            checkContents(name, group.publishedFile(name, ".jar"), group.publishedFile(name, "-sources.jar"), version)
        }
    }

    /**
     * 確認一份發布的資料夾只有應有的檔案，而且每個檔案都有相符的校驗檔。
     *
     * 即將上傳的檔案不能有其他任何檔案。平常檢查用的 repository 由 Gradle 直接寫入，另外允許它自己的索引檔與較長的校驗檔。
     */
    private fun checkFiles(folder: File, files: List<File>, bundled: Boolean) {
        val required = mapOf("md5" to "MD5", "sha1" to "SHA-1")
        val optional = if (bundled) emptyMap() else mapOf("sha256" to "SHA-256", "sha512" to "SHA-512")
        val known = files.toMutableSet()
        files.forEach { file ->
            (required + optional).forEach { (ending, algorithm) ->
                val checksum = file.resolveSibling("${file.name}.$ending")
                if (ending in optional && !checksum.exists()) return@forEach
                check(checksum.isFile) { "${checksum.name} is missing" }
                val actual = MessageDigest.getInstance(algorithm).digest(file.readBytes()).joinToString("") { "%02x".format(it) }
                check(checksum.readText().trim() == actual) { "${checksum.name} does not match its file" }
                known += checksum
            }
        }
        val index = Regex("maven-metadata\\.xml(\\.(md5|sha1|sha256|sha512))?")
        val unexpected = folder.walk().filter { it.isFile && it !in known && (bundled || !index.matches(it.name)) }.map { it.relativeTo(folder).invariantSeparatorsPath }.toList()
        check(unexpected.isEmpty()) { "${folder.name} holds unexpected files: ${unexpected.sorted()}" }
    }

    /** 確認依賴的完整名稱與需要的 Java 版本。 */
    private fun checkMetadata(name: String, pom: String, module: String, javaVersion: Int) {
        val dependencies = Regex("<dependency>(.*?)</dependency>", RegexOption.DOT_MATCHES_ALL).findAll(pom).map { dependency ->
            listOf("groupId", "artifactId", "version", "scope").joinToString(":") { tag ->
                dependency.groupValues[1].substringAfter("<$tag>").substringBefore("</$tag>")
            }
        }.toList()
        val expected = listOf("com.doublemoon1119.mahjongcraft:mahjong-minecraft-api-jvm:${apiVersion.get()}:compile")
        check(dependencies == expected) { "$name: unexpected dependencies in the POM: $dependencies" }
        val javaVersions = (JsonSlurper().parseText(module) as Map<*, *>).entriesOf("variants")
            .map { it["attributes"] as Map<*, *> }
            .filter { it["org.gradle.usage"] == "java-api" && it["org.gradle.category"] == "library" }
            .map { (it["org.gradle.jvm.version"] as Number).toInt() }
        check(javaVersions == listOf(javaVersion)) { "$name must have one compile variant for Java $javaVersion, but has $javaVersions" }
    }

    /** 取得 JSON 物件中一個欄位的物件清單。 */
    private fun Map<*, *>.entriesOf(key: String): List<Map<*, *>> = (get(key) as List<*>).map { it as Map<*, *> }

    /** 確認 JAR 的類別與基準相同、使用正確的 Java 版本，而且沒有其他檔案。 */
    private fun checkContents(name: String, jar: File, sources: File, version: ExpectedVersion) {
        val expected = Regex("^public .*?(?:class|interface) (?:class )?(com/\\S+)", RegexOption.MULTILINE)
            .findAll(version.dump.readText())
            .mapTo(sortedSetOf()) { "${it.groupValues[1]}.class" }
        val (classes, others) = ZipFile(jar).use { zip ->
            val files = zip.entries().asSequence().filterNot { it.isDirectory }.toList()
            files.filter { it.name.endsWith(".class") }.forEach { entry ->
                val major = zip.getInputStream(entry).use { it.readNBytes(8)[7].toInt() }
                check(major == version.javaVersion + 44) { "$name: ${entry.name} is not compiled for Java ${version.javaVersion}" }
            }
            files.map { it.name }.partition { it.endsWith(".class") }
        }
        check(expected.isNotEmpty() && classes.toSortedSet() == expected) { "$name must hold exactly the classes $expected, but holds $classes" }
        val sourceFiles = ZipFile(sources).use { zip -> zip.entries().asSequence().filterNot { it.isDirectory }.map { it.name }.toList() }
        val unexpected = others.filterNot { it == "META-INF/MANIFEST.MF" || it.endsWith(".kotlin_module") } +
            sourceFiles.filterNot { it == "META-INF/MANIFEST.MF" || it.endsWith(".kt") }
        check(unexpected.isEmpty()) { "$name holds files that are not part of the API: $unexpected" }
        // 每個類別的原始碼都在同一個套件中；檔名不一定與類別相同。
        val missingSources = expected.map { it.substringBeforeLast('/') }.toSet() - sourceFiles.map { it.substringBeforeLast('/', "") }.toSet()
        check(missingSources.isEmpty()) { "$name has no sources for the packages $missingSources" }
    }

    /** 找出一個發布的檔案。SNAPSHOT 的檔名中，版本後面是發布時間。 */
    private fun File.publishedFile(name: String, ending: String): File {
        val version = apiVersion.get()
        val pattern = Regex(Regex.escape("$name-${version.removeSuffix("SNAPSHOT")}") + "(\\d{8}\\.\\d{6}-\\d+)?" + Regex.escape(ending))
        val files = resolve("$name/$version").listFiles { file -> pattern.matches(file.name) }.orEmpty()
        return files.singleOrNull() ?: error("$name must have exactly one $ending file: ${files.toList()}")
    }
}

val checkPublishedMinecraftApi = tasks.register<CheckPublishedMinecraftApi>("checkPublishedMinecraftApi") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Checks the names, files and contents of the published Minecraft API."
    subprojects.map { it.path.removePrefix(":").substringBefore(":") }.filter { it.startsWith("v") }.distinct().forEach { version ->
        val dump = rootDir.resolve("../../../platform/minecraft/$version/mod/api/minecraft_${version}_mod.api")
        minecraftVersions.put(version, ExpectedVersion(dump, javaVersion = minecraftJavaVersion(version)))
    }
    apiVersion.set(libs.versions.minecraft.mod.version)
    releasedNames.set(bundlePublications.map { it.split(":")[1] }.filter { "minecraft" in it })
    repository.set(libraryRepository)
}

/** 確認打包的範例只含範例自己的類別，沒有把 MahjongCraft 的 API 一起包進去。 */
abstract class CheckPackagedExample : DefaultTask() {
    /** 載入器專案打包的 JAR 所在的資料夾。 */
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val libraries: DirectoryProperty

    /** 比對每個 JAR 中的類別。 */
    @TaskAction
    fun check() {
        val jars = libraries.get().asFile.listFiles { file -> file.extension == "jar" }.orEmpty()
        check(jars.isNotEmpty()) { "No packaged example in ${libraries.get()}" }
        jars.forEach { jar ->
            val files = ZipFile(jar).use { zip -> zip.entries().asSequence().map { it.name }.toList() }
            val classes = files.filter { it.endsWith(".class") }
            val unexpected = classes.filterNot { it.startsWith("com/doublemoon1119/mahjongcraft/example/") } + files.filter { it.endsWith(".jar") }
            check(classes.isNotEmpty() && unexpected.isEmpty()) { "${jar.name} must hold only the example's classes: $unexpected" }
        }
    }
}

val check = tasks.register("check") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Checks the published files and builds the example against them."
    dependsOn(checkPublishedMinecraftApi)
}
subprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        check.configure { dependsOn(tasks.named("classes")) }
        // 載入器專案連同改寫 Minecraft 名稱後的 JAR 一起檢查。
        if (parent != rootProject && project.name != "mod") {
            val packaged = tasks.register<CheckPackagedExample>("checkPackagedExample") {
                group = LifecycleBasePlugin.VERIFICATION_GROUP
                description = "Checks that the packaged example holds none of MahjongCraft's classes."
                dependsOn(tasks.named("assemble"))
                libraries.set(layout.buildDirectory.dir("libs"))
            }
            check.configure { dependsOn(packaged) }
        }
    }
}
