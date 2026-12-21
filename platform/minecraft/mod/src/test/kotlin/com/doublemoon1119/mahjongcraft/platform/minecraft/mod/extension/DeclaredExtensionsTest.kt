package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension

import com.doublemoon1119.mahjongcraft.extension.MahjongExtensionRegistrationException
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.MinecraftMahjongExtensionRegistrationException
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.DeclaredExtension
import org.slf4j.helpers.NOPLogger
import java.lang.reflect.InvocationTargetException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** 載入 mod 宣告的擴充時，失敗的擴充只跳過自己。 */
class DeclaredExtensionsTest {
    /** 類別找不到、無法連結、初始化失敗或建構時丟出例外的擴充都跳過，其餘依宣告順序保留，並記下宣告的 mod。 */
    @Test
    fun `extensions that fail to load are skipped and the rest keep their order`() {
        val loaded = DeclaredExtensions.loadEach(
            declared = listOf(
                DeclaredExtension("first", "com.example.First") { "first" },
                DeclaredExtension("missing", "com.example.Missing") { throw IllegalStateException("missing class") },
                DeclaredExtension("linkage", "com.example.Linkage") { throw NoClassDefFoundError("com/example/Api") },
                DeclaredExtension("init", "com.example.Init") { throw ExceptionInInitializerError(IllegalStateException("static")) },
                DeclaredExtension("last", "com.example.Last") { "last" },
            ),
            failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
            logger = NOPLogger.NOP_LOGGER,
        )

        assertEquals(listOf("first" to "first", "last" to "last"), loaded.map { it.modId to it.instance })
    }

    /** 無法隔離的失敗不跳過，原樣往外傳。 */
    @Test
    fun `failures that cannot be isolated are rethrown`() {
        val failure = OutOfMemoryError("out of memory")

        val thrown = assertFailsWith<OutOfMemoryError> {
            DeclaredExtensions.loadEach(
                declared = listOf(DeclaredExtension<String>("broken", "com.example.Broken") { throw failure }),
                failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
                logger = NOPLogger.NOP_LOGGER,
            )
        }
        assertSame(failure, thrown)
    }

    /** 包在載入器或反射例外中的無法隔離錯誤也不跳過，丟出的是原本的錯誤；只有可隔離的原因時照常跳過。 */
    @Test
    fun `wrapped failures that cannot be isolated are rethrown`() {
        val fatal = OutOfMemoryError("constructor")

        val thrown = assertFailsWith<OutOfMemoryError> {
            DeclaredExtensions.loadEach(
                declared = listOf(DeclaredExtension<String>("broken", "com.example.Broken") { throw InvocationTargetException(fatal) }),
                failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
                logger = NOPLogger.NOP_LOGGER,
            )
        }
        assertSame(fatal, thrown)

        val skipped = DeclaredExtensions.loadEach(
            declared = listOf(DeclaredExtension<String>("broken", "com.example.Broken") { throw InvocationTargetException(IllegalStateException("bad")) }),
            failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
            logger = NOPLogger.NOP_LOGGER,
        )
        assertEquals(emptyList(), skipped)
    }

    /** 各層的登記失敗都能對到宣告擴充的 mod；內建或其他失敗沒有說明。 */
    @Test
    fun `a registration failure names the mod that declared the extension`() {
        val extensions = listOf(LoadedExtension("examplemod", "example:rules"), LoadedExtension("othermod", "other:rules"))
        val cause = IllegalStateException("broken")

        listOf(
            MahjongExtensionRegistrationException("example:rules", cause),
            MinecraftMahjongExtensionRegistrationException("example:rules", cause),
            NativeMahjongExtensionRegistrationException("example:rules", cause),
        ).forEach { failure ->
            assertEquals(
                expected = ": extension example:rules declared by mod examplemod failed to register. Update or remove that mod.",
                actual = DeclaredExtensions.failedExtensionSource(failure, extensions) { it },
            )
        }
        assertEquals("", DeclaredExtensions.failedExtensionSource(MahjongExtensionRegistrationException("mahjongcraft:riichi", cause), extensions) { it })
        assertEquals("", DeclaredExtensions.failedExtensionSource(cause, extensions) { it })
    }

    /** 多個 mod 宣告相同識別碼時列出所有這些 mod；讀取識別碼失敗的擴充略過，不取代原本的失敗。 */
    @Test
    fun `duplicate extension IDs name every declaring mod`() {
        val extensions = listOf(LoadedExtension("first", "example:rules"), LoadedExtension("broken", "throws"), LoadedExtension("second", "example:rules"))
        val failure = MahjongExtensionRegistrationException("example:rules", IllegalStateException("broken"))

        val source = DeclaredExtensions.failedExtensionSource(failure, extensions) { id -> if (id == "throws") error("no id") else id }

        assertEquals(": extension example:rules, declared by mods first, second, failed to register. Update or remove those mods.", source)
    }
}
