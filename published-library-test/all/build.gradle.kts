import groovy.json.JsonSlurper
import groovy.xml.XmlSlurper
import groovy.xml.slurpersupport.GPathResult
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

/**
 * 一個發布的函式庫。
 *
 * @property coordinates 不含平台的完整名稱，例如 `com.doublemoon1119.mahjongcraft:mahjong-logic:0.1.0`。
 * @property targets 發布的平台，以模組名稱的結尾表示，例如 `jvm`、`wasm-js`。
 */
class PublishedLibrary(val coordinates: String, val targets: Set<String>)

/**
 * 決定要發布的全部函式庫。
 *
 * 發布到 Maven Central 之後不能收回，所以多出或少了函式庫都要在這裡改過才會通過。
 */
val expectedNames = setOf(
    "mahjong-ai",
    "mahjong-extension-api",
    "mahjong-extension-testing",
    "mahjong-flow-client",
    "mahjong-flow-common",
    "mahjong-flow-server",
    "mahjong-flow-server-api",
    "mahjong-format-persistence",
    "mahjong-format-protocol",
    "mahjong-logic",
    "mahjong-storage-history-sqlite",
)

/** 存放發布結果的 Maven repository。 */
val libraryRepository: File = rootDir.resolve(providers.gradleProperty("mahjongcraft.libraryRepository").get())

/** 主專案設定成要發布的每個函式庫，由 `verifyPublishedLibraries` 傳入。 */
val libraries: List<PublishedLibrary> = providers.gradleProperty("mahjongcraft.expectedLibraries").orNull.orEmpty()
    .split(",")
    .filter { it.isNotEmpty() }
    .map { coordinates ->
        val (group, name, version) = coordinates.split(":")
        val file = libraryRepository.resolve("${group.replace('.', '/')}/$name/$version")
            .listFiles { file -> file.extension == "module" }
            ?.singleOrNull()
            ?: error("$coordinates was not published")
        val module = JsonSlurper().parse(file) as Map<*, *>
        val targets = (module["variants"] as List<*>)
            .mapNotNull { variant -> ((variant as Map<*, *>)["available-at"] as Map<*, *>?)?.get("module") as String? }
            .map { it.removePrefix("$name-") }
            .toSet()
        PublishedLibrary(coordinates, targets)
    }

/** 主專案這次要發布的內容，包括各平台的發布與這個建置不檢查的 Minecraft API。只在檢查即將上傳的檔案時有值。 */
val releasedPublications = providers.gradleProperty("mahjongcraft.bundlePublications").orNull.orEmpty().split(",").filter { it.isNotEmpty() }

/** 主專案設定成要發布的函式庫名稱。一次發布可以只有其中一部分。 */
val publishedNames = libraries.map { it.coordinates.split(":")[1] }.toSet()
check(libraries.isEmpty() || publishedNames == expectedNames || (releasedPublications.isNotEmpty() && expectedNames.containsAll(publishedNames))) {
    "The main build publishes a different set of libraries than expectedNames: " +
        "not expected ${(publishedNames - expectedNames).sorted()}, not published ${(expectedNames - publishedNames).sorted()}"
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            libraries.forEach { implementation(it.coordinates) }
        }
    }
}

/** 從依賴的解析結果找出每個多平台函式庫在一個平台上實際使用的發布。 */
object SelectedPublications {
    /**
     * 走過全部依賴，列出由另一份發布提供檔案的函式庫。
     *
     * @param root 解析結果的起點。
     * @return 以 `group:name` 索引，內容是該平台的發布，例如 `kotlinx-coroutines-core` 對應 `kotlinx-coroutines-core-jvm`。
     */
    fun of(root: ResolvedComponentResult): Map<String, String> {
        val visited = mutableSetOf<ResolvedComponentResult>()
        val waiting = ArrayDeque(listOf(root))
        val selected = sortedMapOf<String, String>()
        while (waiting.isNotEmpty()) {
            val component = waiting.removeFirst()
            if (!visited.add(component)) continue
            component.variants.forEach { variant ->
                val provider = variant.externalVariant.orElse(null)?.owner as? ModuleComponentIdentifier ?: return@forEach
                val requested = component.moduleVersion ?: return@forEach
                selected["${requested.group}:${requested.name}"] = "${provider.group}:${provider.module}"
            }
            component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { waiting += it.selected }
        }
        return selected
    }
}

/**
 * 確認每個函式庫都發布了這個建置測試的全部平台，而且在每個平台上，單獨依賴任何一個函式庫都能取得它與它的依賴。
 *
 * 發布的位置只能有這些函式庫與它們在各平台的發布，每一份的檔案都要齊全，也不能多出別的檔案；每個檔案的校驗檔要和內容相符。
 *
 * POM 列出的依賴與用途要和 Gradle 的發布資訊相同，各平台的 POM 要指向同一個平台的發布，而且不能有會改變依賴取得結果的其他設定。
 * 只讀 POM 的工具少拿到依賴時不會有錯誤，要到使用者編譯或執行時才發現。
 *
 * 主專案新增平台後，這個建置的平台清單沒有跟著增加時失敗。
 */
abstract class CheckPublishedLibraries : DefaultTask() {
    /** 這個建置測試的平台。 */
    @get:Input
    abstract val testedTargets: SetProperty<String>

    /** 各函式庫發布的平台，以完整名稱索引。 */
    @get:Input
    abstract val publishedTargets: MapProperty<String, Set<String>>

    /** 每個平台上，一起依賴全部函式庫，以及分別只依賴一個函式庫時，編譯與執行取得的檔案。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val resolved: ConfigurableFileCollection

    /** 各平台上，多平台函式庫實際使用的發布，見 [SelectedPublications]。 */
    @get:Input
    abstract val selectedPublications: MapProperty<String, Map<String, String>>

    /** 存放發布結果的資料夾。 */
    @get:Internal
    abstract val repository: DirectoryProperty

    /** 是否可以有 Maven repository 自己的索引檔。發布到資料夾時會產生，要上傳的檔案中不能有。 */
    @get:Input
    abstract val indexAllowed: Property<Boolean>

    /** 這次要發布的內容，包括各平台的發布；沒有時，發布的位置只能有 [publishedTargets]。 */
    @get:Input
    abstract val bundlePublications: SetProperty<String>

    /** 比對平台與 POM，並取得每個平台的檔案。 */
    @TaskAction
    fun check() {
        check(publishedTargets.get().isNotEmpty()) { "No library to check; run verifyPublishedLibraries in the main build" }
        val different = publishedTargets.get().filterValues { it != testedTargets.get() }
        check(different.isEmpty()) {
            "The libraries are tested on ${testedTargets.get().sorted()}, but these are published for other targets: $different"
        }
        val expected = publishedTargets.get().flatMap { (coordinates, targets) ->
            val (group, name, version) = coordinates.split(":")
            (listOf(name) + targets.map { "$name-$it" }).map { "$group:$it:$version" }
        }.toSortedSet()
        val bundle = bundlePublications.get().ifEmpty { expected }.toSortedSet()
        check(bundle.containsAll(expected)) { "The release leaves out publications of its libraries: ${expected - bundle}" }
        val published = publishedCoordinates()
        check(published == bundle) {
            "The repository holds other publications than expected: not expected ${published - bundle}, missing ${bundle - published}"
        }
        val fileProblems = fileProblems(others = bundle - expected)
        check(fileProblems.isEmpty()) { "The files do not match the published libraries:\n${fileProblems.joinToString("\n")}" }
        val problems = publishedTargets.get().flatMap { (coordinates, targets) -> pomProblems(coordinates, targets) }
        check(problems.isEmpty()) { "The POM files do not match the published libraries:\n${problems.joinToString("\n")}" }
        check(resolved.files.isNotEmpty()) { "No file was resolved for the published libraries" }
    }

    /** 列出發布位置中全部的發布，依 POM 所在的資料夾判斷。 */
    private fun publishedCoordinates(): Set<String> {
        val root = repository.get().asFile
        return root.walk().filter { it.extension == "pom" }.map { pom ->
            val version = pom.parentFile
            val module = version.parentFile
            "${module.parentFile.relativeTo(root).invariantSeparatorsPath.replace('/', '.')}:${module.name}:${version.name}"
        }.toSortedSet()
    }

    /**
     * 找出多出、缺少或校驗檔不符的檔案。
     *
     * @param others 由其他建置檢查的發布，不檢查它們的檔案。
     * @return 每個問題的說明；沒有問題時為空。
     */
    private fun fileProblems(others: Set<String>): List<String> {
        val root = repository.get().asFile
        val otherFolders = others.map { it.split(":") }.map { (group, name, version) -> root.resolve("${group.replace('.', '/')}/$name/$version") }.toSet()
        val remaining = root.walk().filter { it.isFile && it.parentFile !in otherFolders }.toMutableSet()
        val problems = publishedTargets.get().flatMap { (coordinates, targets) ->
            val (group, name, version) = coordinates.split(":")
            (listOf(null) + targets).flatMap { target ->
                val module = if (target == null) name else "$name-$target"
                val folder = root.resolve("${group.replace('.', '/')}/$module/$version")
                if (indexAllowed.get()) {
                    listOf(folder.parentFile, folder).forEach { location ->
                        remaining -= location.resolve(REPOSITORY_INDEX)
                        CHECKSUMS.keys.forEach { ending -> remaining -= location.resolve("$REPOSITORY_INDEX.$ending") }
                    }
                }
                val fileVersion = folder.listFiles { file -> file.extension == "pom" }.orEmpty().singleOrNull()?.name?.removePrefix("$module-")?.removeSuffix(".pom")
                    ?: return@flatMap listOf("$module does not have exactly one POM")
                val endings = PUBLISHED_FILES[target] ?: return@flatMap listOf("$module: the files of the target $target are not listed in PUBLISHED_FILES")
                endings.flatMap { ending ->
                    val file = folder.resolve("$module-$fileVersion$ending")
                    val signature = folder.resolve("${file.name}.asc")
                    remaining -= setOf(file, signature)
                    val payloadProblems = if (file.isFile) checksumProblems(file, REQUIRED_CHECKSUMS, remaining) else listOf("$module lacks ${file.name}")
                    payloadProblems + if (signature.isFile) checksumProblems(signature, emptySet(), remaining) else emptyList()
                }
            }
        }
        return problems + remaining.map { "not expected: ${it.relativeTo(root).invariantSeparatorsPath}" }.sorted()
    }

    /**
     * 比對一個檔案與它的校驗檔。不要求的種類有附上時也要相符。
     *
     * @param file 發布的檔案或它的簽章。
     * @param required 一定要有的校驗檔。
     * @param remaining 還沒有對應到的檔案，會移除找到的校驗檔。
     * @return 每個問題的說明；沒有問題時為空。
     */
    private fun checksumProblems(file: File, required: Set<String>, remaining: MutableSet<File>): List<String> = CHECKSUMS.mapNotNull { (ending, algorithm) ->
        val checksum = file.resolveSibling("${file.name}.$ending")
        if (!checksum.isFile) return@mapNotNull "${file.name} lacks its $algorithm checksum".takeIf { ending in required }
        remaining -= checksum
        val actual = MessageDigest.getInstance(algorithm).digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        "${checksum.name} does not match its file".takeIf { checksum.readText().trim() != actual }
    }

    /**
     * 找出一個函式庫的 POM 缺少或與 Gradle 發布資訊不同的地方。
     *
     * @param coordinates 不含平台的完整名稱。
     * @param targets 發布的平台。
     * @return 每個問題的說明；沒有問題時為空。
     */
    private fun pomProblems(coordinates: String, targets: Set<String>): List<String> {
        val (group, name, version) = coordinates.split(":")
        fun published(module: String, extension: String): File? = repository.get().asFile
            .resolve("${group.replace('.', '/')}/$module/$version")
            .listFiles { file -> file.extension == extension }
            ?.singleOrNull()
        val rootPom = published(name, "pom") ?: return listOf("$name has no POM")
        val rootMetadata = published(name, "module") ?: return listOf("$name has no Gradle module file")
        // 不分平台的發布供 Gradle 選擇平台，POM 以 runtime 列出各平台共用程式碼的依賴，同樣不含平台。
        val rootExpected = mapOf("runtime" to moduleDependencies(rootMetadata, "metadata", emptyMap()))
        val rootProblems = pomSettingProblems(name, rootPom, coordinates, target = null) +
            listOfNotNull("$name: POM ${pomDependencies(rootPom)}, Gradle $rootExpected".takeIf { pomDependencies(rootPom) != rootExpected })
        return rootProblems + targets.flatMap { target ->
            val module = "$name-$target"
            val pom = published(module, "pom") ?: return@flatMap listOf("$module has no POM")
            val metadata = published(module, "module") ?: return@flatMap listOf("$module has no Gradle module file")
            val pomScopes = pomDependencies(pom)
            val selected = selectedPublications.get().getValue(target)
            val api = moduleDependencies(metadata, "api", selected)
            // POM 的 runtime 只列編譯時用不到的依賴，Gradle 的則是執行時的全部依賴。
            val runtimeOnly = moduleDependencies(metadata, "runtime", selected) - api
            val expectedScopes = mapOf("compile" to api, "runtime" to runtimeOnly).filterValues { it.isNotEmpty() }
            pomSettingProblems(module, pom, "$group:$module:$version", target) + listOfNotNull("$module: POM $pomScopes, Gradle $expectedScopes".takeIf { pomScopes != expectedScopes })
        }
    }

    /**
     * 找出 POM 中不符的名稱、版本與檔案種類，以及不該有的設定，例如上層 POM、依賴管理，或依賴的 optional、排除、種類與分類。這些設定會
     * 改變取得的依賴，但不會改變依賴的名稱與用途。
     *
     * @param module 發布的名稱。
     * @param pom POM 檔。
     * @param coordinates 這份發布的完整名稱。
     * @param target 發布的平台；不分平台的發布為 null。
     * @return 每個問題的說明；沒有問題時為空。
     */
    private fun pomSettingProblems(module: String, pom: File, coordinates: String, target: String?): List<String> {
        val project = XmlSlurper().parse(pom)
        val declared = listOf("groupId", "artifactId", "version").joinToString(":") { "${project.getProperty(it)}" }
        val packaging = "${project.getProperty("packaging")}".ifEmpty { "jar" }
        val settings = project.children().map { (it as GPathResult).name() }.toSet() - POM_SETTINGS
        val dependencySettings = (project.getProperty("dependencies") as GPathResult).children()
            .flatMap { dependency -> (dependency as GPathResult).children().map { (it as GPathResult).name() } }
            .toSet() - DEPENDENCY_SETTINGS
        return listOfNotNull(
            "$module: the POM names $declared".takeIf { declared != coordinates },
            "$module: the POM has the packaging $packaging, expected ${PACKAGING[target]}".takeIf { packaging != PACKAGING[target] },
            "$module: the POM has unexpected settings $settings".takeIf { settings.isNotEmpty() },
            "$module: dependencies in the POM have unexpected settings $dependencySettings".takeIf { dependencySettings.isNotEmpty() },
        )
    }

    /**
     * 讀出 POM 的依賴。
     *
     * @param pom POM 檔。
     * @return 依 scope 分組、排序的依賴。沒有寫 scope 的是 compile。
     */
    private fun pomDependencies(pom: File): Map<String, Set<String>> {
        val dependencies = (XmlSlurper().parse(pom).getProperty("dependencies") as GPathResult).children()
        return dependencies.map { it as GPathResult }
            .groupBy(
                keySelector = { "${it.getProperty("scope")}".ifEmpty { "compile" } },
                valueTransform = { "${it.getProperty("groupId")}:${it.getProperty("artifactId")}:${it.getProperty("version")}" },
            )
            .mapValues { it.value.toSortedSet() }
    }

    /**
     * 讀出 Gradle 發布資訊中一種用途的依賴。
     *
     * @param metadata 副檔名為 module 的檔案。
     * @param usage 用途的結尾，`api` 用於編譯，`runtime` 用於執行，`metadata` 用於各平台共用的程式碼。
     * @param selected 多平台函式庫在這個平台實際使用的發布。發布資訊只寫不含平台的名稱，POM 則直接寫出平台的發布。
     * @return 排序的依賴。
     */
    private fun moduleDependencies(metadata: File, usage: String, selected: Map<String, String>): Set<String> {
        val variants = ((JsonSlurper().parse(metadata) as Map<*, *>)["variants"] as List<*>).map { it as Map<*, *> }
        val variant = variants.single { candidate ->
            val attributes = candidate["attributes"] as Map<*, *>
            attributes["org.gradle.category"] == "library" && "${attributes["org.gradle.usage"]}".endsWith("-$usage")
        }
        return (variant["dependencies"] as List<*>?).orEmpty().map { it as Map<*, *> }
            .map { dependency ->
                val requested = "${dependency["group"]}:${dependency["module"]}"
                "${selected[requested] ?: requested}:${(dependency["version"] as Map<*, *>)["requires"]}"
            }
            .toSortedSet()
    }

    private companion object {
        /** Maven repository 自己的索引檔，不屬於任何一份發布。 */
        const val REPOSITORY_INDEX: String = "maven-metadata.xml"

        /** 每份發布應有的檔案，以平台索引，內容是檔名在版本之後的部分。null 是不分平台的發布。 */
        val PUBLISHED_FILES: Map<String?, List<String>> = mapOf(
            null to listOf(".pom", ".module", ".jar", "-sources.jar", "-javadoc.jar", "-kotlin-tooling-metadata.json"),
            "jvm" to listOf(".pom", ".module", ".jar", "-sources.jar", "-javadoc.jar"),
            "wasm-js" to listOf(".pom", ".module", ".klib", "-sources.jar", "-javadoc.jar"),
        )

        /** 每份發布的 POM 應寫的檔案種類，以平台索引。null 是不分平台的發布。沒有寫的是 jar。 */
        val PACKAGING: Map<String?, String> = mapOf(null to "jar", "jvm" to "jar", "wasm-js" to "klib")

        /** 校驗檔的副檔名與演算法。 */
        val CHECKSUMS: Map<String, String> = mapOf("md5" to "MD5", "sha1" to "SHA-1", "sha256" to "SHA-256", "sha512" to "SHA-512")

        /** Maven Central 要求發布的檔案都有的校驗檔。簽章檔可以沒有。 */
        val REQUIRED_CHECKSUMS: Set<String> = setOf("md5", "sha1")

        /** POM 可以有的設定。 */
        val POM_SETTINGS: Set<String> = setOf(
            "modelVersion", "groupId", "artifactId", "version", "packaging", "name", "description", "url", "licenses", "developers", "scm", "dependencies",
        )

        /** POM 的一項依賴可以有的設定。 */
        val DEPENDENCY_SETTINGS: Set<String> = setOf("groupId", "artifactId", "version", "scope")
    }
}

val testedTargets = kotlin.targets.matching { it.platformType != KotlinPlatformType.common }
val checkPublishedLibraries = tasks.register<CheckPublishedLibraries>("checkPublishedLibraries") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Resolves every published library for every target and compares the targets."
    publishedTargets.set(libraries.associate { it.coordinates to it.targets })
    bundlePublications.set(releasedPublications)
    repository.set(libraryRepository)
    indexAllowed.set(providers.gradleProperty("mahjongcraft.repositoryIndexAllowed").map(String::toBooleanStrict))
}
testedTargets.all {
    val target = this
    val main = compilations.getByName("main")
    val targetName = target.name.replace(Regex("[A-Z]")) { "-${it.value.lowercase()}" }
    checkPublishedLibraries.configure {
        testedTargets.add(targetName)
        selectedPublications.put(
            targetName,
            configurations.getByName(checkNotNull(main.runtimeDependencyConfigurationName)).incoming.resolutionResult.rootComponent.map(SelectedPublications::of),
        )
        resolved.from(main.compileDependencyFiles, main.runtimeDependencyFiles)
    }
    // 每個函式庫各用一個只有它的設定取得，別的函式庫才不會剛好補上它漏掉的依賴。
    listOfNotNull(main.compileDependencyConfigurationName, main.runtimeDependencyConfigurationName).forEach { classpath ->
        val classpathAttributes = configurations.getByName(classpath).attributes
        libraries.forEach { library ->
            val alone = configurations.create("$classpath-${library.coordinates.split(":")[1]}") {
                isCanBeConsumed = false
                attributes.addAllLater(classpathAttributes)
            }
            dependencies.add(alone.name, library.coordinates)
            checkPublishedLibraries.configure { resolved.from(alone) }
        }
    }
}
tasks.named("check") { dependsOn(checkPublishedLibraries) }
