package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.publicapi.ClassFileLookup
import com.doublemoon1119.mahjongcraft.buildlogic.publicapi.parseAbiDump
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.zip.ZipFile
import javax.inject.Inject
import kotlin.metadata.jvm.KotlinModuleMetadata
import kotlin.metadata.jvm.UnstableMetadataApi

/**
 * 從模組編譯好的內容中挑出 ABI 基準列出的類別與它們的原始碼，並確認其他專案只靠這些類別與宣告的函式庫就能編譯。
 *
 * 以下情形會失敗：
 *
 * - 基準列出的類別不存在。
 * - 父型別、Java 看得到的成員的簽章、擲出的例外或註解用到的 MahjongCraft 型別，既不在挑出的類別中，也不在宣告的函式庫中。Kotlin 的
 *   `internal` 成員對 Java 仍是公開的，因此也包含在內。
 * - 有公開的內聯函式或內聯屬性：它們的內容會複製到使用者的程式中，因而可能用到沒有發布的類別。
 *
 * 不支援以 `@JvmMultifileClass` 合併多個檔案的類別。
 *
 * @param files Gradle 的檔案操作。
 */
@CacheableTask
abstract class CollectPublicApiClassesTask @Inject constructor(
    private val files: FileSystemOperations,
) : DefaultTask() {
    /** 模組的 JVM ABI 基準。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val abiDumps: ConfigurableFileCollection

    /** 模組主要程式的 class 檔目錄。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesDirectories: ConfigurableFileCollection

    /** 模組主要程式的原始碼目錄。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceDirectories: ConfigurableFileCollection

    /** 發布的 API 宣告的函式庫與它們傳遞的函式庫。 */
    @get:Classpath
    abstract val dependencyClasspath: ConfigurableFileCollection

    /** 要確認取得到的型別名稱前綴，以 `/` 分隔。 */
    @get:Input
    abstract val referencePackagePrefix: Property<String>

    /** 存放挑出的類別的目錄。 */
    @get:OutputDirectory
    abstract val classesDestination: DirectoryProperty

    /** 存放對應原始碼的目錄。 */
    @get:OutputDirectory
    abstract val sourcesDestination: DirectoryProperty

    /** 挑出類別、寫入 Kotlin 模組資訊並檢查。 */
    @TaskAction
    fun collect() {
        files.delete { delete(classesDestination, sourcesDestination) }
        val lookup = ClassFileLookup(classesDirectories.files)
        val protectedClasses = abiDumps.files.filter(File::isFile).flatMapTo(sortedSetOf()) { parseAbiDump(it.readText()).keys }
        if (protectedClasses.isEmpty()) throw GradleException("The ABI dump lists no class to publish")
        val classes = protectedClasses.associateWith { name ->
            lookup.bytesOf(name) ?: throw GradleException("No class file for $name listed in the ABI dump; run updateKotlinAbi after reviewing the change")
        }
        val available = classes.keys + dependencyClasspath.files.filter(File::isFile).flatMap(::classNames)
        val prefix = referencePackagePrefix.get()
        val problems = classes.flatMap { (name, bytes) ->
            javaVisibleTypes(bytes).filter { it.startsWith(prefix) && it !in available }.sorted().map { "$name uses $it, which is not published" } +
                publicInlineDeclarations(bytes).map { "$name declares the public inline declaration $it" }
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "The published Minecraft API cannot be compiled against on its own:\n" + problems.joinToString("\n") { "  - ${it.replace('/', '.')}" },
            )
        }
        classes.forEach { (name, bytes) -> classesDestination.file("$name.class").get().asFile.writeCreatingParents(bytes) }
        writeModuleMetadata(classes.keys)
        copySources(classes)
    }

    /**
     * 寫入只列出挑出類別的 Kotlin 模組資訊。編譯器靠它找到套件層級的函式與屬性，例如放在 `...Kt` 類別中的擴充函式。
     *
     * @param retained 挑出的類別。
     */
    @OptIn(UnstableMetadataApi::class)
    private fun writeModuleMetadata(retained: Set<String>) {
        val file = classesDirectories.files.flatMap { it.resolve("META-INF").listFiles().orEmpty().asIterable() }.singleOrNull { it.extension == "kotlin_module" }
            ?: throw GradleException("Expected exactly one Kotlin module file")
        val metadata = KotlinModuleMetadata.read(file.readBytes())
        val packages = metadata.kmModule.packageParts
        val multiFile = packages.values.flatMap { it.multiFileClassParts.entries }.filter { (part, facade) -> part in retained || facade in retained }
        if (multiFile.isNotEmpty()) throw GradleException("Published classes cannot use @JvmMultifileClass: ${multiFile.map { it.value }.distinct()}")
        packages.values.forEach { parts ->
            parts.fileFacades.retainAll(retained)
            parts.multiFileClassParts.clear()
        }
        packages.values.removeIf { it.fileFacades.isEmpty() }
        classesDestination.file("META-INF/${file.name}").get().asFile.writeCreatingParents(metadata.write())
    }

    /**
     * 複製挑出的類別所在的原始碼檔。
     *
     * @param classes 挑出的類別與內容。
     */
    private fun copySources(classes: Map<String, ByteArray>) {
        classes.mapTo(sortedSetOf()) { (name, bytes) -> "${name.substringBeforeLast('/')}/${sourceFileName(bytes)}" }.forEach { path ->
            val source = sourceDirectories.files.map { it.resolve(path) }.singleOrNull(File::isFile)
                ?: throw GradleException("Expected exactly one source file for $path")
            sourcesDestination.file(path).get().asFile.writeCreatingParents(source.readBytes())
        }
    }
}

/** 建立上層目錄後寫入內容。 */
private fun File.writeCreatingParents(content: ByteArray) {
    parentFile.mkdirs()
    writeBytes(content)
}

/**
 * 列出 JAR 中的類別。
 *
 * @param jar JAR 檔。
 * @return JVM 內部名稱。
 */
private fun classNames(jar: File): List<String> = ZipFile(jar).use { zip ->
    zip.entries().asSequence().map { it.name }.filter { it.endsWith(".class") }.map { it.removeSuffix(".class") }.toList()
}
