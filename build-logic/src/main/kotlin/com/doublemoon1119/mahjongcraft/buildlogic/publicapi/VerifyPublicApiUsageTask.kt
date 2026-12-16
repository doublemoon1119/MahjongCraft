package com.doublemoon1119.mahjongcraft.buildlogic.publicapi

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.RecordComponentVisitor
import org.objectweb.asm.Type
import org.objectweb.asm.TypePath
import org.objectweb.asm.signature.SignatureReader
import org.objectweb.asm.signature.SignatureVisitor
import java.io.File

/**
 * 驗證扮演第三方擴充的模組（範例與內建規則）的正式程式只使用 MahjongCraft 承諾給擴充的型別。
 *
 * - 讀取 class 檔中所有用到的型別：父型別、成員簽章、程式中呼叫或建立的型別與常數，以及註解與註解裡的值。
 * - 名稱以 [referencePackagePrefix] 開頭的型別必須列在某個模組的 ABI 基準中，或屬於 [allowedPackagePrefixes]
 *   （例如範例或規則自己的套件）或本模組自己的 class 檔。
 * - 只檢查型別，不檢查呼叫的成員是否受保護。
 * - 編譯時展開的內容不留下擁有者型別，因此查不到，例如 `const val` 的值與內聯函式的本體。
 */
abstract class VerifyPublicApiUsageTask : DefaultTask() {
    /** 所有模組的 ABI 基準。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val allAbiDumps: ConfigurableFileCollection

    /** 要檢查的正式程式 class 檔目錄。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classesDirectories: ConfigurableFileCollection

    /** 要比對的型別名稱前綴，以 `/` 分隔。 */
    @get:Input
    abstract val referencePackagePrefix: Property<String>

    /** 不必受保護也可以使用的型別名稱前綴，以 `/` 分隔，例如範例或規則自己的套件。 */
    @get:Input
    abstract val allowedPackagePrefixes: ListProperty<String>

    /** 列出所有使用了公開 API 以外型別的類別。 */
    @TaskAction
    fun verifyPublicApiUsage() {
        val protectedTypes = allAbiDumps.files.filter(File::isFile).flatMapTo(mutableSetOf()) { parseAbiDump(it.readText()).keys }
        val classFiles = classesDirectories.files.filter(File::isDirectory).flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.relativeTo(dir).invariantSeparatorsPath to it }.toList()
        }
        val ownTypes = classFiles.mapTo(mutableSetOf()) { (path, _) -> path.removeSuffix(".class") }
        val allowed = allowedPackagePrefixes.get()
        val prefix = referencePackagePrefix.get()
        val violations = classFiles.flatMap { (path, file) ->
            referencedTypes(file.readBytes())
                .filter { it.startsWith(prefix) && it !in protectedTypes && it !in ownTypes && allowed.none(it::startsWith) }
                .sorted()
                .map { path.removeSuffix(".class").replace('/', '.') to it.replace('/', '.') }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Extension-side code uses MahjongCraft types outside the public API:\n" +
                    violations.joinToString("\n") { (owner, type) -> "  - $owner: $type" } +
                    "\nUse a protected API type instead, or protect the type if extensions need it.",
            )
        }
    }
}

/**
 * 取出 class 檔用到的所有類別型別，包含泛型參數、程式中呼叫的成員擁有者、類別常數，
 * 以及類別、成員、參數與型別上的註解和註解值中的列舉、類別與巢狀註解。
 *
 * @param bytes class 檔內容。
 * @return JVM 內部名稱，巢狀類別以 `$` 連接。
 */
internal fun referencedTypes(bytes: ByteArray): Set<String> {
    val types = mutableSetOf<String>()
    fun addSignature(value: String?) {
        value?.let { collectSignatureTypes(it, types) }
    }
    fun addName(name: String?) {
        if (name == null) return
        if (name.startsWith("[")) addSignature(name) else types += name
    }
    val annotationVisitor = object : AnnotationVisitor(Opcodes.ASM9) {
        override fun visit(name: String?, value: Any?) {
            if (value is Type) addSignature(value.descriptor)
        }

        override fun visitEnum(name: String?, descriptor: String, value: String) = addSignature(descriptor)

        override fun visitAnnotation(name: String?, descriptor: String): AnnotationVisitor {
            addSignature(descriptor)
            return this
        }

        override fun visitArray(name: String?): AnnotationVisitor = this
    }
    fun annotation(descriptor: String): AnnotationVisitor {
        addSignature(descriptor)
        return annotationVisitor
    }
    val fieldVisitor = object : FieldVisitor(Opcodes.ASM9) {
        override fun visitAnnotation(descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitTypeAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)
    }
    val recordComponentVisitor = object : RecordComponentVisitor(Opcodes.ASM9) {
        override fun visitAnnotation(descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitTypeAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)
    }
    val methodVisitor = object : MethodVisitor(Opcodes.ASM9) {
        override fun visitAnnotation(descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitAnnotationDefault(): AnnotationVisitor = annotationVisitor

        override fun visitParameterAnnotation(parameter: Int, descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitTypeAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitInsnAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitTryCatchAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitLocalVariableAnnotation(
            typeRef: Int,
            typePath: TypePath?,
            start: Array<out Label>?,
            end: Array<out Label>?,
            index: IntArray?,
            descriptor: String,
            visible: Boolean,
        ) = annotation(descriptor)

        override fun visitTypeInsn(opcode: Int, type: String) = addName(type)

        override fun visitFieldInsn(opcode: Int, owner: String, name: String, descriptor: String) {
            addName(owner)
            addSignature(descriptor)
        }

        override fun visitMethodInsn(opcode: Int, owner: String, name: String, descriptor: String, isInterface: Boolean) {
            addName(owner)
            addSignature(descriptor)
        }

        override fun visitLdcInsn(value: Any?) {
            if (value is Type) addSignature(value.descriptor)
        }

        override fun visitInvokeDynamicInsn(name: String, descriptor: String, bootstrapMethodHandle: Handle, vararg bootstrapMethodArguments: Any?) {
            addSignature(descriptor)
            bootstrapMethodArguments.forEach { argument ->
                when (argument) {
                    is Type -> addSignature(argument.descriptor)
                    is Handle -> {
                        addName(argument.owner)
                        addSignature(argument.desc)
                    }
                }
            }
        }

        override fun visitLocalVariable(name: String, descriptor: String, signature: String?, start: Label, end: Label, index: Int) {
            addSignature(signature ?: descriptor)
        }

        override fun visitTryCatchBlock(start: Label, end: Label, handler: Label, type: String?) = addName(type)

        override fun visitMultiANewArrayInsn(descriptor: String, numDimensions: Int) = addSignature(descriptor)
    }
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visit(version: Int, access: Int, name: String, signature: String?, superName: String?, interfaces: Array<out String>?) {
                if (signature != null) addSignature(signature) else (listOfNotNull(superName) + interfaces.orEmpty()).forEach(::addName)
            }

            override fun visitAnnotation(descriptor: String, visible: Boolean) = annotation(descriptor)

            override fun visitTypeAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)

            override fun visitRecordComponent(name: String, descriptor: String, signature: String?): RecordComponentVisitor {
                addSignature(signature ?: descriptor)
                return recordComponentVisitor
            }

            override fun visitField(access: Int, name: String, descriptor: String, signature: String?, value: Any?): FieldVisitor {
                addSignature(signature ?: descriptor)
                return fieldVisitor
            }

            override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor {
                addSignature(signature ?: descriptor)
                exceptions?.forEach(::addName)
                return methodVisitor
            }
        },
        ClassReader.SKIP_FRAMES,
    )
    return types
}

/**
 * 取出 JVM 簽章或描述子中出現的所有類別型別。
 *
 * @param signature 類別、欄位或方法的泛型簽章，或描述子。
 * @param into 收集結果的集合。
 */
internal fun collectSignatureTypes(signature: String, into: MutableSet<String>) {
    SignatureReader(signature).accept(
        object : SignatureVisitor(Opcodes.ASM9) {
            /** 正在讀取的類別型別；泛型參數裡的類別型別會在外層之上，讀完時移除。 */
            private val open = ArrayDeque<String>()

            override fun visitClassType(name: String) {
                open.addLast(name)
                into += name
            }

            override fun visitInnerClassType(name: String) {
                val inner = "${open.removeLast()}$$name"
                open.addLast(inner)
                into += inner
            }

            override fun visitEnd() {
                open.removeLast()
            }
        },
    )
}
