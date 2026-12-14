package com.doublemoon1119.mahjongcraft.buildlogic.publicapi

import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
import org.objectweb.asm.TypeReference
import kotlin.test.Test
import kotlin.test.assertTrue

/** 驗證範例的公開 API 使用檢查能讀出 class 檔用到的所有型別。 */
class PublicApiUsageTest {
    /** 父型別、泛型欄位、方法呼叫、建立物件、型別檢查與類別常數裡的型別都會被讀出。 */
    @Test
    fun `referenced types include signatures calls and constants`() {
        val types = referencedTypes(sampleClass())

        listOf(
            "com/example/Base",
            "com/example/Generic",
            "com/example/Called",
            "com/example/Created",
            "com/example/Checked",
            "com/example/Constant",
            "com/example/Outer\$Inner",
        ).forEach { assertTrue(it in types, "$it should be referenced: $types") }
    }

    /** 類別、欄位、方法、參數與型別上的註解，以及註解值裡的列舉、類別與巢狀註解都會被讀出。 */
    @Test
    fun `referenced types include annotations and their values`() {
        val types = referencedTypes(annotatedClass())

        listOf(
            "com/example/ClassAnnotation",
            "com/example/Level",
            "com/example/ClassValue",
            "com/example/Nested",
            "com/example/ArrayValue",
            "com/example/FieldAnnotation",
            "com/example/TypeAnnotation",
            "com/example/MethodAnnotation",
            "com/example/ParameterAnnotation",
            "com/example/DefaultValue",
        ).forEach { assertTrue(it in types, "$it should be referenced: $types") }
    }

    /**
     * 產生一個只透過註解用到型別的 class 檔。
     *
     * @return class 檔內容。
     */
    private fun annotatedClass(): ByteArray {
        val writer = ClassWriter(0)
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC or Opcodes.ACC_ANNOTATION or Opcodes.ACC_INTERFACE or Opcodes.ACC_ABSTRACT, "com/example/Annotated", null, "java/lang/Object", arrayOf("java/lang/annotation/Annotation"))
        writer.visitAnnotation("Lcom/example/ClassAnnotation;", true).apply {
            visitEnum("level", "Lcom/example/Level;", "HIGH")
            visit("type", Type.getObjectType("com/example/ClassValue"))
            visitAnnotation("nested", "Lcom/example/Nested;").visitEnd()
            visitArray("values").apply {
                visit(null, Type.getObjectType("com/example/ArrayValue"))
                visitEnd()
            }
            visitEnd()
        }
        writer.visitField(Opcodes.ACC_PUBLIC or Opcodes.ACC_STATIC or Opcodes.ACC_FINAL, "value", "I", null, null).apply {
            visitAnnotation("Lcom/example/FieldAnnotation;", false).visitEnd()
            visitTypeAnnotation(TypeReference.newTypeReference(TypeReference.FIELD).value, null, "Lcom/example/TypeAnnotation;", true).visitEnd()
            visitEnd()
        }
        writer.visitMethod(Opcodes.ACC_PUBLIC or Opcodes.ACC_ABSTRACT, "run", "(I)Ljava/lang/Class;", null, null).apply {
            visitAnnotation("Lcom/example/MethodAnnotation;", true).visitEnd()
            visitParameterAnnotation(0, "Lcom/example/ParameterAnnotation;", true).visitEnd()
            visitAnnotationDefault().apply {
                visit(null, Type.getObjectType("com/example/DefaultValue"))
                visitEnd()
            }
            visitEnd()
        }
        writer.visitEnd()
        return writer.toByteArray()
    }

    /**
     * 產生一個用到各種型別的 class 檔。
     *
     * @return class 檔內容。
     */
    private fun sampleClass(): ByteArray {
        val writer = ClassWriter(ClassWriter.COMPUTE_MAXS)
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/Sample", null, "com/example/Base", null)
        writer.visitField(Opcodes.ACC_PUBLIC, "items", "Ljava/util/List;", "Ljava/util/List<Lcom/example/Generic;>;", null).visitEnd()
        writer.visitField(Opcodes.ACC_PUBLIC, "inner", "Lcom/example/Outer\$Inner;", null, null).visitEnd()
        writer.visitMethod(Opcodes.ACC_PUBLIC, "run", "()V", null, null).apply {
            visitCode()
            visitMethodInsn(Opcodes.INVOKESTATIC, "com/example/Called", "call", "()V", false)
            visitTypeInsn(Opcodes.NEW, "com/example/Created")
            visitInsn(Opcodes.POP)
            visitInsn(Opcodes.ACONST_NULL)
            visitTypeInsn(Opcodes.INSTANCEOF, "com/example/Checked")
            visitInsn(Opcodes.POP)
            visitLdcInsn(Type.getObjectType("com/example/Constant"))
            visitInsn(Opcodes.POP)
            visitInsn(Opcodes.RETURN)
            visitMaxs(0, 0)
            visitEnd()
        }
        writer.visitEnd()
        return writer.toByteArray()
    }
}
