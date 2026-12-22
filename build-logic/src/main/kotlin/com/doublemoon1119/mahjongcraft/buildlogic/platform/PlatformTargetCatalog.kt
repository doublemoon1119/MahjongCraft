package com.doublemoon1119.mahjongcraft.buildlogic.platform

import com.akuleshov7.ktoml.Toml
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.gradle.api.GradleException
import java.io.File

/**
 * KToml 反序列化使用的 catalog 文件。
 *
 * @property schemaVersion Catalog schema 版本。
 * @property targets 正式平台 target 清單。
 */
@Serializable
private data class PlatformTargetCatalogDocument(
    @SerialName("schema-version")
    val schemaVersion: Int,
    val targets: List<PlatformTargetDefinition> = emptyList(),
)

/**
 * KToml 反序列化使用的平台中立 target 定義。
 *
 * @property id 穩定完整 ID。
 * @property platform 平台種類。
 * @property releaseTrain 產物所屬的發布線。必填；缺少時由解析回報。
 * @property javaToolchain JDK toolchain。
 * @property javaRelease JVM bytecode release。
 * @property runtimeEnvironments 產物執行的環境，以 Kotlin Multiplatform 的目標名稱表示。
 * @property additionalJavaToolchains 建置工具另外需要的 JDK 版本。
 * @property modules 應載入的 module paths。
 * @property exampleModules 啟用範例建置時額外載入的 module paths。
 * @property attributes 平台自行定義的附加欄位。
 * @property providedVersions 執行環境提供的函式庫版本。
 * @property upgradeFrom 存檔要能由這個 target 開啟的較舊 target ID。
 */
@Serializable
private data class PlatformTargetDefinition(
    val id: String,
    val platform: String,
    @SerialName("release-train")
    val releaseTrain: String? = null,
    @SerialName("java-toolchain")
    val javaToolchain: Int,
    @SerialName("java-release")
    val javaRelease: Int,
    @SerialName("runtime-environments")
    val runtimeEnvironments: List<String>,
    @SerialName("additional-java-toolchains")
    val additionalJavaToolchains: List<Int> = emptyList(),
    val modules: List<String>,
    @SerialName("example-modules")
    val exampleModules: List<String> = emptyList(),
    val attributes: Map<String, String> = emptyMap(),
    @SerialName("provided-versions")
    val providedVersions: Map<String, String> = emptyMap(),
    @SerialName("upgrade-from")
    val upgradeFrom: List<String> = emptyList(),
)

/** 解析並驗證受版控的平台 target TOML。 */
object PlatformTargetCatalog {
    /** 目前支援的 catalog schema。 */
    const val SUPPORTED_SCHEMA_VERSION: Int = 1

    /**
     * 找出 repository 中所有平台 target 檔案：`gradle/platform/<平台>/<版本>/targets.toml`。
     *
     * @param rootDirectory repository 根目錄。
     * @return 依相對路徑排序的檔案。沒有時為空。
     */
    fun targetFiles(rootDirectory: File): List<File> = rootDirectory.resolve(TARGET_FILE_DIRECTORY)
        .listFiles().orEmpty()
        .filter(File::isDirectory)
        .flatMap { platform -> platform.listFiles().orEmpty().filter(File::isDirectory) }
        .map { version -> version.resolve(TARGET_FILE_NAME) }
        .filter(File::isFile)
        .sortedBy { it.relativeTo(rootDirectory).invariantSeparatorsPath }

    /**
     * 載入並驗證 repository 中所有平台 target 檔案的 target。
     *
     * @param rootDirectory 用於找出 target 檔案與驗證 module 路徑的 repository 根目錄。
     * @return 依檔案路徑與檔案內順序排列的已驗證 target。沒有 target 檔案時為空。
     */
    fun loadAll(rootDirectory: File): List<PlatformTarget> {
        val targets = targetFiles(rootDirectory).flatMap(::parse)
        validateTargets(targets, rootDirectory)
        validateUpgradeSources(targets)
        return targets
    }

    /**
     * 解析單一 target 檔案並驗證其中的 target。
     *
     * @param file 要解析的 TOML target 檔案。
     * @param rootDirectory 用於解析及驗證 target module 路徑的 repository 根目錄。
     * @return 依檔案順序排列的已驗證 target。
     */
    fun load(file: File, rootDirectory: File): List<PlatformTarget> {
        val targets = parse(file)
        validateTargets(targets, rootDirectory)
        return targets
    }

    /**
     * 解析單一 target 檔案，不驗證 target 內容。
     *
     * @param file 要解析的 TOML target 檔案。
     * @return 依檔案順序排列的 target。
     */
    private fun parse(file: File): List<PlatformTarget> {
        if (!file.isFile) throw GradleException("Platform target catalog does not exist: $file")
        val document = try {
            Toml.decodeFromString(PlatformTargetCatalogDocument.serializer(), file.readText())
        } catch (error: Exception) {
            throw GradleException("Invalid platform target catalog $file: ${error.message}", error)
        }
        if (document.schemaVersion != SUPPORTED_SCHEMA_VERSION) {
            throw GradleException(
                "Unsupported platform target catalog schema ${document.schemaVersion}; " +
                    "expected $SUPPORTED_SCHEMA_VERSION",
            )
        }
        return document.targets.map { definition ->
            val id = definition.id.trim()
            val releaseTrain = definition.releaseTrain?.trim().orEmpty()
            if (!RELEASE_TRAIN_REGEX.matches(releaseTrain)) {
                throw GradleException(
                    "Platform target $id in $file " +
                        (if (releaseTrain.isEmpty()) "has no release-train" else "has invalid release-train '$releaseTrain'") +
                        "; declare the release train its artifacts ship in, such as release-train = \"minecraft-mod\", " +
                        "whose version is the minecraft-mod$RELEASE_TRAIN_VERSION_SUFFIX entry in gradle/libs.versions.toml",
                )
            }
            PlatformTarget(
                id = id,
                platform = definition.platform.trim(),
                releaseTrain = releaseTrain,
                javaToolchain = definition.javaToolchain,
                javaRelease = definition.javaRelease,
                runtimeEnvironments = definition.runtimeEnvironments.mapTo(linkedSetOf(), String::trim),
                additionalJavaToolchains = definition.additionalJavaToolchains,
                modules = definition.modules.map(::normalizeModulePath),
                exampleModules = definition.exampleModules.map(::normalizeModulePath),
                attributes = definition.attributes,
                providedVersions = definition.providedVersions.mapKeys { it.key.trim() }.mapValues { it.value.trim() },
                upgradeSources = definition.upgradeFrom.map(String::trim),
            )
        }
    }

    /**
     * 只讀取 local properties 中的 target fallback。
     *
     * @param file 含有 target property 的本機設定檔。
     * @return 去除空白後的 target ID。檔案不存在或 property 為空白時回傳 null。
     */
    fun readLocalTarget(file: File): String? {
        if (!file.isFile) return null
        return java.util.Properties().apply { file.inputStream().use(::load) }
            .getProperty(TARGET_PROPERTY_NAME)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
    }

    /**
     * 依固定優先序選出 target 的指定。空白輸入視為未指定。
     *
     * @param gradleProperty 命令列或 Gradle property 指定的 target。
     * @param environmentVariable 環境變數指定的 target。
     * @param localProperty 本機設定檔中的 fallback target。
     * @return 依 Gradle property、環境變數、本機設定檔順序選出的指定，可能是以逗號分隔的多個 ID。皆未指定時回傳 core ID。
     */
    fun resolveSelectedTargetId(
        gradleProperty: String?,
        environmentVariable: String?,
        localProperty: String?,
    ): String = sequenceOf(gradleProperty, environmentVariable, localProperty)
        .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
        .firstOrNull()
        ?: CORE_TARGET_ID

    /**
     * 解析選擇的 target 清單。
     *
     * @param selection 以逗號分隔的 target ID，例如同一個 Minecraft 版本的兩個載入器。`core` 只能單獨出現。
     * @param targets catalog 中的 target。
     * @return 依指定順序排列的 target。選擇 `core` 時為空。
     * @throws GradleException 清單有空白項目、重複的 ID、與其他 target 並列的 `core` 或不存在的 ID。
     */
    fun selectTargets(selection: String, targets: List<PlatformTarget>): List<PlatformTarget> {
        val ids = selection.split(',').map(String::trim)
        if (ids.any(String::isEmpty)) {
            throw GradleException("Invalid MahjongCraft target list '$selection'; separate target IDs with single commas")
        }
        val duplicates = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicates.isNotEmpty()) throw GradleException("MahjongCraft target list '$selection' repeats ${duplicates.sorted()}")
        if (CORE_TARGET_ID in ids) {
            if (ids.size > 1) throw GradleException("'$CORE_TARGET_ID' selects no platform target and cannot be combined: $selection")
            return emptyList()
        }
        return ids.map { id ->
            targets.singleOrNull { it.id == id } ?: throw GradleException(
                "Unknown MahjongCraft target '$id'. Available targets: " +
                    (listOf(CORE_TARGET_ID) + targets.map(PlatformTarget::id)).joinToString(),
            )
        }
    }

    /**
     * 驗證 target ID、平台設定、Java 版本與 repository 內的 module 目錄。
     *
     * @param targets 待驗證的平台 target 清單。
     * @param rootDirectory repository 根目錄，用於檢查 target 對應的 module 目錄。
     */
    private fun validateTargets(targets: List<PlatformTarget>, rootDirectory: File) {
        val duplicateIds = targets.groupingBy(PlatformTarget::id).eachCount().filterValues { it > 1 }.keys
        if (duplicateIds.isNotEmpty()) throw GradleException("Duplicate platform target IDs: ${duplicateIds.sorted()}")
        targets.forEach { target ->
            if (target.id == CORE_TARGET_ID) throw GradleException("'$CORE_TARGET_ID' is reserved and cannot appear in the catalog")
            if (!TARGET_ID_REGEX.matches(target.id)) throw GradleException("Invalid platform target ID: ${target.id}")
            if (!TARGET_ID_REGEX.matches(target.platform)) throw GradleException("Invalid platform ID: ${target.platform}")
            if (target.javaToolchain !in JAVA_VERSION_RANGE) {
                throw GradleException("Platform target ${target.id} has invalid java-toolchain: ${target.javaToolchain}")
            }
            if (target.javaRelease !in JAVA_VERSION_RANGE) {
                throw GradleException("Platform target ${target.id} has invalid java-release: ${target.javaRelease}")
            }
            target.additionalJavaToolchains.firstOrNull { it !in JAVA_VERSION_RANGE }?.let { version ->
                throw GradleException("Platform target ${target.id} has invalid additional-java-toolchains entry: $version")
            }
            if (target.runtimeEnvironments.isEmpty()) throw GradleException("Platform target ${target.id} has no runtime-environments")
            val unknownEnvironments = target.runtimeEnvironments - RUNTIME_ENVIRONMENTS
            if (unknownEnvironments.isNotEmpty()) {
                throw GradleException(
                    "Platform target ${target.id} has unknown runtime-environments: ${unknownEnvironments.sorted()}; " +
                        "expected some of ${RUNTIME_ENVIRONMENTS.sorted()}",
                )
            }
            val missingAttributes = REQUIRED_ATTRIBUTES_BY_PLATFORM[target.platform].orEmpty() - target.attributes.keys
            if (missingAttributes.isNotEmpty()) {
                throw GradleException(
                    "Platform target ${target.id} is missing ${target.platform} attributes: " +
                        missingAttributes.sorted(),
                )
            }
            if (target.modules.isEmpty()) throw GradleException("Platform target ${target.id} has no modules")
            validateModulePaths(target, rootDirectory)
        }
    }

    /**
     * 驗證升級來源：每個來源都是同一個平台的另一個 target，同一個 target 不重複列出。來源可能在別的 target 檔案，所以只在載入
     * 全部 target 時驗證。
     *
     * @param targets catalog 中全部的 target。
     * @throws GradleException 來源重複、指向自己、不存在或屬於別的平台時拋出。
     */
    internal fun validateUpgradeSources(targets: List<PlatformTarget>) {
        val byId = targets.associateBy(PlatformTarget::id)
        targets.forEach { target ->
            val repeated = target.upgradeSources.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
            if (repeated.isNotEmpty()) throw GradleException("Platform target ${target.id} repeats upgrade sources: ${repeated.sorted()}")
            target.upgradeSources.forEach { sourceId ->
                val source = byId[sourceId] ?: throw GradleException("Platform target ${target.id} upgrades from unknown target $sourceId")
                if (source.id == target.id) throw GradleException("Platform target ${target.id} cannot upgrade from itself")
                if (source.platform != target.platform) {
                    throw GradleException("Platform target ${target.id} upgrades from $sourceId of platform ${source.platform}")
                }
            }
        }
    }

    /**
     * 找出每個平台模組所屬的發布線。結果只依整份 catalog 決定，不受這次選擇哪些 target 或是否啟用範例影響。
     *
     * - 只有 `platform/` 與 `example/platform/` 底下的模組沿用所屬 target 的發布線；這兩個前綴決定哪些模組沿用，不決定版本。
     * - 其他模組，例如內建規則的平台呈現與 `example/rule`，即使列在 target 中也保留自己的版本線。
     *
     * @param targets catalog 中全部的 target。
     * @return 以 Gradle project path 為 key 的發布線 ID。
     * @throws GradleException 一個模組屬於多條發布線，或不同的模組路徑對應到同一個 Gradle project。
     */
    fun releaseTrains(targets: List<PlatformTarget>): Map<String, String> {
        val declarations = targets.flatMap { target ->
            (target.modules + target.exampleModules)
                .filter { path -> RELEASE_TRAIN_MODULE_PREFIXES.any(path::startsWith) }
                .map { path -> Triple(modulePathToProjectPath(path), path, target) }
        }
        return declarations.groupBy { it.first.lowercase() }.values.associate { owners ->
            val modulePaths = owners.map { it.second }.distinct()
            if (modulePaths.size > 1) {
                val declaredBy = owners.joinToString { "${it.third.id} (${it.second})" }
                throw GradleException("Platform modules $modulePaths map to the same Gradle project ${owners.first().first}: $declaredBy")
            }
            val trains = owners.map { it.third.releaseTrain }.distinct()
            if (trains.size > 1) {
                val declaredBy = owners.joinToString { "${it.third.id} (${it.third.releaseTrain})" }
                throw GradleException(
                    "Platform module ${modulePaths.single()} belongs to several release trains: $declaredBy. " +
                        "Move code that both need into a module of its own",
                )
            }
            owners.first().first to trains.single()
        }
    }

    /**
     * 取得發布線在 `libs` version catalog 中的版本名稱。
     *
     * @param releaseTrain 發布線 ID，例如 `minecraft-mod`。
     * @return 版本名稱，例如 `minecraft-mod-version`。
     */
    fun releaseTrainVersionAlias(releaseTrain: String): String = releaseTrain + RELEASE_TRAIN_VERSION_SUFFIX

    /** 驗證正式與範例模組的路徑、存在性及分類。 */
    private fun validateModulePaths(target: PlatformTarget, rootDirectory: File) {
        val formal = target.modules.map(::normalizeModulePath)
        val examples = target.exampleModules.map(::normalizeModulePath)
        val duplicateFormal = formal.groupingBy(String::lowercase).eachCount().filterValues { it > 1 }.keys
        if (duplicateFormal.isNotEmpty()) {
            throw GradleException("Platform target ${target.id} repeats modules: $duplicateFormal")
        }
        val duplicateExamples = examples.groupingBy(String::lowercase).eachCount().filterValues { it > 1 }.keys
        if (duplicateExamples.isNotEmpty()) {
            throw GradleException("Platform target ${target.id} repeats example modules: $duplicateExamples")
        }
        val overlap = formal.map(String::lowercase).toSet().intersect(examples.map(String::lowercase).toSet())
        if (overlap.isNotEmpty()) {
            throw GradleException("Platform target ${target.id} declares modules as both formal and example: $overlap")
        }
        formal.forEach { module ->
            if (isExampleModulePath(module)) {
                throw GradleException("Platform target ${target.id} has an example path in formal modules: $module")
            }
        }
        examples.forEach { module ->
            if (!isExampleModulePath(module)) {
                throw GradleException("Platform target ${target.id} has non-example path in example-modules: $module")
            }
            if (module.startsWith("example/platform/")) {
                val platformParts = module.removePrefix("example/platform/").split('/')
                if (platformParts.size < 2 || platformParts.any(String::isEmpty)) {
                    throw GradleException("Platform example module must specify a platform and module: $module")
                }
            } else if (module.startsWith("example/") && module.removePrefix("example/").contains('/')) {
                throw GradleException("Root example module must be an immediate child of example/: $module")
            }
        }
        val canonicalPaths = mutableMapOf<String, String>()
        (formal + examples).forEach { module ->
            val directory = rootDirectory.resolve(module).canonicalFile
            if (!directory.toPath().startsWith(rootDirectory.canonicalFile.toPath()) || !directory.isDirectory) {
                throw GradleException("Platform target ${target.id} references missing module: $module")
            }
            val canonicalKey = directory.path.lowercase()
            val previous = canonicalPaths.putIfAbsent(canonicalKey, module)
            if (previous != null && previous != module) {
                throw GradleException(
                    "Platform target ${target.id} maps modules to the same directory: $previous and $module",
                )
            }
        }
    }

    /** 正規化並拒絕會離開 repository 的 module 路徑。 */
    private fun normalizeModulePath(path: String): String {
        val normalized = path.trim().replace('\\', '/')
        if (normalized.isEmpty() || normalized.startsWith('/') || normalized.split('/').any { it == ".." }) {
            throw GradleException("Invalid platform module path: $path")
        }
        return normalized.removeSuffix("/")
    }

    /** 判斷路徑是否屬於範例區域，避免正式模組誤載入範例。 */
    private fun isExampleModulePath(path: String): Boolean =
        path.startsWith("example/") || path.contains("/example/")

    /** 平台 target 檔案所在的資料夾，相對於 repository 根目錄。 */
    const val TARGET_FILE_DIRECTORY: String = "gradle/platform"

    /** 每個平台版本資料夾中的 target 檔名。 */
    const val TARGET_FILE_NAME: String = "targets.toml"

    /** Core-only 的保留 target ID。 */
    const val CORE_TARGET_ID: String = "core"

    /** 統一 target property 名稱。 */
    const val TARGET_PROPERTY_NAME: String = "mahjongcraftTarget"

    /** 簡短 target 環境變數名稱。 */
    const val TARGET_ENVIRONMENT_NAME: String = "MAHJONGCRAFT_TARGET"

    /** 啟用範例模組的 Gradle property 名稱。 */
    const val EXAMPLE_PROPERTY_NAME: String = "mahjongcraftExample"

    /** 支援的 Java toolchain 與 release 數值範圍。 */
    private val JAVA_VERSION_RANGE = 8..99

    /** 核心模組可以建置的執行環境，以 Kotlin Multiplatform 的目標名稱表示。核心模組新增目標時一併加入。 */
    private val RUNTIME_ENVIRONMENTS = setOf("jvm", "wasmJs")

    /** 各已知平台必須提供的 attribute 名稱。 */
    private val REQUIRED_ATTRIBUTES_BY_PLATFORM = mapOf(
        "minecraft" to setOf("minecraft-version", "loader"),
    )

    /** 發布線 ID 的格式：小寫英數字，以單一連字號分隔。 */
    private val RELEASE_TRAIN_REGEX = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")

    /** 發布線版本名稱的後綴，加在發布線 ID 之後。 */
    private const val RELEASE_TRAIN_VERSION_SUFFIX = "-version"

    /** 沿用所屬 target 發布線的模組路徑前綴。 */
    private val RELEASE_TRAIN_MODULE_PREFIXES = listOf("platform/", "example/platform/")

    /** Target 與平台 ID 共用的格式限制。 */
    private val TARGET_ID_REGEX = Regex("[a-z0-9]+(?:[._-][a-z0-9]+)*")
}
