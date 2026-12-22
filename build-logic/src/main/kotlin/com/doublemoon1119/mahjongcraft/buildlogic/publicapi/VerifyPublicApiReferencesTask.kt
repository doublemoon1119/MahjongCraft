package com.doublemoon1119.mahjongcraft.buildlogic.publicapi

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.io.File

/**
 * 驗證此模組受簽章保護的公開 API 只引用同樣受保護的型別。
 *
 * - 受保護的型別是所有模組已提交的 ABI 基準（模組 `api` 資料夾中的 `.api` 檔）中列出的類別，引用其他模組受保護的型別不算缺口。
 * - 檢查基準中列出的每個類別與成員，型別取自 class 檔的泛型簽章，沒有泛型簽章時取自描述子，
 *   所以只出現在泛型參數或函式型別中的型別也會被找到。
 * - 只比對名稱以 [referencePackagePrefix] 開頭的型別；Kotlin、Java 與其他函式庫的型別不在範圍內。
 */
abstract class VerifyPublicApiReferencesTask : DefaultTask() {
    /** 此模組的 ABI 基準。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val ownAbiDumps: ConfigurableFileCollection

    /** 所有模組的 ABI 基準，包含此模組。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val allAbiDumps: ConfigurableFileCollection

    /** 此模組主要程式的 class 檔目錄。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesDirectories: ConfigurableFileCollection

    /** 要比對的型別名稱前綴，以 `/` 分隔，例如 `com/doublemoon1119/mahjongcraft/`。 */
    @get:Input
    abstract val referencePackagePrefix: Property<String>

    /** 列出所有引用了不受保護型別的公開簽章。 */
    @TaskAction
    fun verifyPublicApiReferences() {
        val protectedTypes = allAbiDumps.files.filter(File::isFile).flatMapTo(mutableSetOf()) { parseAbiDump(it.readText()).keys }
        val classFiles = ClassFileLookup(classesDirectories.files)
        val references = ownAbiDumps.files.filter(File::isFile).flatMap { dump ->
            unprotectedPublicApiReferences(
                dump = parseAbiDump(dump.readText()),
                protectedTypes = protectedTypes,
                referencePackagePrefix = referencePackagePrefix.get(),
                classBytes = classFiles::bytesOf,
            )
        }
        if (references.isNotEmpty()) {
            throw GradleException(
                "Protected public API signatures reference types that no module protects:\n" +
                    references.joinToString("\n") { "  - ${it.location}: ${it.type.toDisplayName()}" } +
                    "\nMove each referenced type into a protected api package, or remove it from the protected signature.",
            )
        }
    }
}

/**
 * ABI 基準中的一個成員。
 *
 * @property name JVM 成員名稱，例如 `getId` 或 `<init>`。
 * @property descriptor JVM 描述子。
 */
internal data class AbiMember(val name: String, val descriptor: String)

/**
 * 公開簽章引用了不受保護的型別。
 *
 * @property location 引用所在的類別與成員，例如 `com/example/Foo.getBar()`。
 * @property type 被引用型別的 JVM 內部名稱。
 */
internal data class UnprotectedPublicApiReference(val location: String, val type: String)

/**
 * 解析 Kotlin ABI 驗證產生的 JVM 基準。
 *
 * @param text 基準檔內容。
 * @return 以 JVM 內部名稱為 key 的類別與它列出的成員。
 */
internal fun parseAbiDump(text: String): Map<String, Set<AbiMember>> {
    val classes = linkedMapOf<String, MutableSet<AbiMember>>()
    var current: MutableSet<AbiMember>? = null
    text.lineSequence().forEach { line ->
        when {
            line.isBlank() || line.trim() == "}" -> Unit
            !line.startsWith("\t") && " class " in " $line" -> {
                val tokens = line.substringBefore(" : ").removeSuffix(" {").trim().split(' ')
                val name = tokens[tokens.indexOf("class") + 1]
                current = classes.getOrPut(name) { mutableSetOf() }
            }
            line.startsWith("\t") -> {
                val tokens = line.trim().split(' ')
                val keyword = tokens.indexOfFirst { it == "fun" || it == "field" }
                if (keyword >= 0 && keyword + 2 < tokens.size) {
                    checkNotNull(current) { "ABI dump member appears before any class: $line" } += AbiMember(tokens[keyword + 1], tokens[keyword + 2])
                }
            }
        }
    }
    return classes
}

/**
 * 找出基準列出的類別與成員中，引用了不受保護型別的公開簽章。
 *
 * @param dump 此模組的基準。
 * @param protectedTypes 所有模組受保護的型別。
 * @param referencePackagePrefix 要比對的型別名稱前綴。
 * @param classBytes 依 JVM 內部名稱取得 class 檔內容。找不到時為 null。
 * @return 依基準順序排列的引用。沒有缺口時為空。
 * @throws GradleException 基準列出的類別沒有對應的 class 檔，表示基準與程式碼不一致。
 */
internal fun unprotectedPublicApiReferences(
    dump: Map<String, Set<AbiMember>>,
    protectedTypes: Set<String>,
    referencePackagePrefix: String,
    classBytes: (String) -> ByteArray?,
): List<UnprotectedPublicApiReference> = dump.flatMap { (className, members) ->
    val bytes = classBytes(className)
        ?: throw GradleException("No class file for $className listed in the ABI dump; run updateKotlinAbi after reviewing the change")
    publicSignatureTypes(bytes, members)
        .flatMap { (location, types) ->
            types.filter { it.startsWith(referencePackagePrefix) && it !in protectedTypes }.map { UnprotectedPublicApiReference(location, it) }
        }
        .distinct()
}

/**
 * 讀出類別宣告與基準列出的成員所引用的型別。
 *
 * @param bytes class 檔內容。
 * @param members 基準列出的成員。
 * @return 每個位置引用的 JVM 內部名稱，位置依 class 檔中的宣告順序。
 */
private fun publicSignatureTypes(bytes: ByteArray, members: Set<AbiMember>): List<Pair<String, Set<String>>> {
    val result = mutableListOf<Pair<String, Set<String>>>()
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            private lateinit var className: String

            override fun visit(
                version: Int,
                access: Int,
                name: String,
                signature: String?,
                superName: String?,
                interfaces: Array<out String>?,
            ) {
                className = name
                val types = signature?.let(::signatureTypes) ?: (listOfNotNull(superName) + interfaces.orEmpty()).toSet()
                result += name to types
            }

            override fun visitField(access: Int, name: String, descriptor: String, signature: String?, value: Any?): FieldVisitor? {
                if (AbiMember(name, descriptor) in members) result += "$className.$name" to signatureTypes(signature ?: descriptor)
                return null
            }

            override fun visitMethod(
                access: Int,
                name: String,
                descriptor: String,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                if (AbiMember(name, descriptor) in members) result += "$className.$name()" to signatureTypes(signature ?: descriptor)
                return null
            }
        },
        ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES,
    )
    return result
}

/**
 * 取出 JVM 簽章或描述子中出現的所有類別型別，包含泛型參數與巢狀類別。
 *
 * @param signature 類別、欄位或方法的泛型簽章，或描述子。
 * @return JVM 內部名稱，巢狀類別以 `$` 連接。
 */
private fun signatureTypes(signature: String): Set<String> = mutableSetOf<String>().also { collectSignatureTypes(signature, it) }

/** 把 JVM 內部名稱轉成以 `.` 分隔的名稱，巢狀類別保留 `$`。 */
private fun String.toDisplayName(): String = replace('/', '.')

/**
 * 依 JVM 內部名稱在多個 class 檔目錄中找 class 檔。
 *
 * @param directories 要搜尋的目錄，依序比對。
 */
internal class ClassFileLookup(private val directories: Collection<File>) {
    /**
     * 取得 class 檔內容。
     *
     * @param internalName JVM 內部名稱。
     * @return class 檔內容。所有目錄都沒有時為 null。
     */
    fun bytesOf(internalName: String): ByteArray? =
        directories.asSequence().map { it.resolve("$internalName.class") }.firstOrNull(File::isFile)?.readBytes()
}
