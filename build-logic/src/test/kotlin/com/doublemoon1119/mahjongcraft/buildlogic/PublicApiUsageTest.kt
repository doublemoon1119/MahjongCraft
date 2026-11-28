package com.doublemoon1119.mahjongcraft.buildlogic

import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes
import org.objectweb.asm.Type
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
