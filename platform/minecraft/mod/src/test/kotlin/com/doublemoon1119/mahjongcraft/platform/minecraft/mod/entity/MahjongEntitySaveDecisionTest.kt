package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 驗證與 [MahjongEntity] 同一個編譯輸出資料夾、同一個套件中的子類別，都沒有宣告自己的 `shouldBeSaved`。
 *
 * 只檢查方法宣告；實際的存檔與回載結果由遊戲內自動測試確認。
 */
class MahjongEntitySaveDecisionTest {
    /** 實體套件中所有 [MahjongEntity] 的子類別都沒有改寫 `shouldBeSaved`；[MahjongEntity] 自己有改寫。 */
    @Test
    fun `no entity type replaces the save decision`() {
        MinecraftTestBootstrap.ensure()
        val subclasses = entityClasses().filter { MahjongEntity::class.java.isAssignableFrom(it) && it != MahjongEntity::class.java }

        assertTrue(MahjongEntity::class.java.declaredMethods.any { it.name == SAVE_DECISION }, "MahjongEntity no longer decides saving")
        assertTrue(subclasses.size >= MINIMUM_ENTITY_TYPES, "found only ${subclasses.map { it.simpleName }}")
        assertEquals(emptyList(), subclasses.filter { type -> type.declaredMethods.any { it.name == SAVE_DECISION } }.map { it.simpleName })
    }

    /** @return 與 [MahjongEntity] 同一個套件資料夾中的類別。 */
    private fun entityClasses(): List<Class<*>> {
        val packageName = MahjongEntity::class.java.packageName
        val folder = Path.of(MahjongEntity::class.java.protectionDomain.codeSource.location.toURI()).resolve(packageName.replace('.', '/'))
        return Files.list(folder).use { files ->
            files.map { it.fileName.toString() }
                .filter { it.endsWith(".class") }
                .map { Class.forName("$packageName.${it.removeSuffix(".class")}", false, MahjongEntity::class.java.classLoader) }
                .toList()
        }
    }

    /** 測試用的名稱與數量。 */
    private companion object {
        /** 原版的存檔判斷方法名稱。 */
        const val SAVE_DECISION = "shouldBeSaved"

        /** 實體套件中至少應有的子類別數，避免找錯資料夾而空洞通過。 */
        const val MINIMUM_ENTITY_TYPES = 15
    }
}
