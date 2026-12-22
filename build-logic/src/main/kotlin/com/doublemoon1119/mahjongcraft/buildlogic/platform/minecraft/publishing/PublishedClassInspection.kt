package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.publishing

import com.doublemoon1119.mahjongcraft.buildlogic.publicapi.collectSignatureTypes
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.TypePath
import kotlin.metadata.KmDeclarationContainer
import kotlin.metadata.Visibility
import kotlin.metadata.isInline
import kotlin.metadata.jvm.KotlinClassMetadata
import kotlin.metadata.jvm.Metadata
import kotlin.metadata.visibility

/** 只讀宣告，不讀方法內容。 */
private const val DECLARATIONS_ONLY: Int = ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES

/**
 * 讀出 class 檔記錄的原始碼檔名。
 *
 * @param bytes class 檔內容。
 * @return 不含資料夾的檔名。
 */
internal fun sourceFileName(bytes: ByteArray): String {
    var result: String? = null
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visitSource(source: String?, debug: String?) {
                result = source
            }
        },
        ClassReader.SKIP_CODE,
    )
    return checkNotNull(result) { "${ClassReader(bytes).className} does not record its source file" }
}

/**
 * 取出 Java 編譯器看得到的型別：父型別，以及公開或給子類別使用的成員的簽章、擲出的例外與註解。編譯器產生的成員（synthetic）除外。
 *
 * @param bytes class 檔內容。
 * @return JVM 內部名稱。
 */
internal fun javaVisibleTypes(bytes: ByteArray): Set<String> {
    val types = mutableSetOf<String>()
    val values = object : AnnotationVisitor(Opcodes.ASM9) {
        override fun visit(name: String?, value: Any?) {
            if (value is Type) collectSignatureTypes(value.descriptor, types)
        }

        override fun visitEnum(name: String?, descriptor: String, value: String) = collectSignatureTypes(descriptor, types)

        override fun visitAnnotation(name: String?, descriptor: String): AnnotationVisitor {
            collectSignatureTypes(descriptor, types)
            return this
        }

        override fun visitArray(name: String?): AnnotationVisitor = this
    }
    fun annotation(descriptor: String): AnnotationVisitor {
        collectSignatureTypes(descriptor, types)
        return values
    }
    fun isVisible(access: Int) = access and (Opcodes.ACC_PUBLIC or Opcodes.ACC_PROTECTED) != 0 && access and Opcodes.ACC_SYNTHETIC == 0
    val fields = object : FieldVisitor(Opcodes.ASM9) {
        override fun visitAnnotation(descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitTypeAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)
    }
    val methods = object : MethodVisitor(Opcodes.ASM9) {
        override fun visitAnnotation(descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitTypeAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitParameterAnnotation(parameter: Int, descriptor: String, visible: Boolean) = annotation(descriptor)

        override fun visitAnnotationDefault(): AnnotationVisitor = values
    }
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visit(
                version: Int,
                access: Int,
                name: String,
                signature: String?,
                superName: String?,
                interfaces: Array<out String>?,
            ) {
                types += listOfNotNull(superName) + interfaces.orEmpty()
                signature?.let { collectSignatureTypes(it, types) }
            }

            override fun visitAnnotation(descriptor: String, visible: Boolean) = annotation(descriptor)

            override fun visitTypeAnnotation(typeRef: Int, typePath: TypePath?, descriptor: String, visible: Boolean) = annotation(descriptor)

            override fun visitField(access: Int, name: String, descriptor: String, signature: String?, value: Any?): FieldVisitor? {
                if (!isVisible(access)) return null
                listOfNotNull(descriptor, signature).forEach { collectSignatureTypes(it, types) }
                return fields
            }

            override fun visitMethod(
                access: Int,
                name: String,
                descriptor: String,
                signature: String?,
                exceptions: Array<out String>?,
            ): MethodVisitor? {
                if (!isVisible(access)) return null
                listOfNotNull(descriptor, signature).forEach { collectSignatureTypes(it, types) }
                types += exceptions.orEmpty()
                return methods
            }
        },
        DECLARATIONS_ONLY,
    )
    return types
}

/**
 * 列出 Kotlin 類別或檔案中，公開或給子類別使用的內聯函式與內聯屬性。
 *
 * @param bytes class 檔內容。
 * @return 宣告的名稱。Java 類別沒有 Kotlin 資訊，結果為空。
 */
internal fun publicInlineDeclarations(bytes: ByteArray): List<String> {
    val container: KmDeclarationContainer = when (val metadata = readKotlinMetadata(bytes)) {
        is KotlinClassMetadata.Class -> metadata.kmClass
        is KotlinClassMetadata.FileFacade -> metadata.kmPackage
        is KotlinClassMetadata.MultiFileClassPart -> metadata.kmPackage
        else -> return emptyList()
    }
    fun Visibility.isVisibleOutside() = this == Visibility.PUBLIC || this == Visibility.PROTECTED
    return container.functions.filter { it.isInline && it.visibility.isVisibleOutside() }.map { it.name } +
        container.properties
            .filter { it.visibility.isVisibleOutside() && (it.getter.isInline || it.setter?.isInline == true) }
            .map { it.name }
}

/**
 * 讀出 class 檔的 Kotlin 資訊。
 *
 * @param bytes class 檔內容。
 * @return Kotlin 資訊。不是 Kotlin 編譯的類別時為 null。
 */
private fun readKotlinMetadata(bytes: ByteArray): KotlinClassMetadata? {
    var values: MutableMap<String, Any>? = null
    ClassReader(bytes).accept(
        object : ClassVisitor(Opcodes.ASM9) {
            override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
                if (descriptor != "Lkotlin/Metadata;") return null
                val found = mutableMapOf<String, Any>().also { values = it }
                return object : AnnotationVisitor(Opcodes.ASM9) {
                    override fun visit(name: String, value: Any) {
                        found[name] = value
                    }

                    override fun visitArray(name: String): AnnotationVisitor = object : AnnotationVisitor(Opcodes.ASM9) {
                        private val items = mutableListOf<String>()

                        override fun visit(ignored: String?, value: Any) {
                            items += value as String
                        }

                        override fun visitEnd() {
                            found[name] = items
                        }
                    }
                }
            }
        },
        DECLARATIONS_ONLY,
    )
    val found = values ?: return null
    fun strings(name: String): Array<String> = (found[name] as List<*>?).orEmpty().map { it as String }.toTypedArray()
    return KotlinClassMetadata.readStrict(
        Metadata(
            kind = found["k"] as Int?,
            metadataVersion = found["mv"] as IntArray?,
            data1 = strings("d1"),
            data2 = strings("d2"),
            extraString = found["xs"] as String?,
            packageName = found["pn"] as String?,
            extraInt = found["xi"] as Int?,
        ),
    )
}
