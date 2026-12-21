package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.version

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import io.netty.buffer.Unpooled
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.contents.TranslatableContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 連線版本的比對、拒絕訊息與傳送格式。 */
class ConnectionVersionsTest {
    /** 只差在 `+` 之後的建置資訊時可以連線。 */
    @Test
    fun `versions that differ only in build metadata match`() {
        assertNull(ConnectionVersions.refusal("0.4.0+1.21.1-fabric", "0.4.0+abc1234"))
        assertNull(ConnectionVersions.refusal("0.4.0", "0.4.0"))
    }

    /** 版本不同時拒絕，訊息依序帶伺服器與用戶端的完整版本。 */
    @Test
    fun `different versions are refused with both full versions`() {
        val refusal = assertNotNull(ConnectionVersions.refusal("0.4.2+1.21.1-fabric", "0.4.1+1.21.1-fabric"))

        val contents = assertIs<TranslatableContents>(refusal.contents)
        assertEquals(MinecraftMessageKeys.VERSION_MISMATCH, contents.key)
        assertEquals(listOf("0.4.2+1.21.1-fabric", "0.4.1+1.21.1-fabric"), contents.args.toList())
        assertEquals("This server needs MahjongCraft %s. You have %s.", contents.fallback)
    }

    /** 預發布版本與正式版不同。 */
    @Test
    fun `a pre-release differs from the release`() {
        assertNotNull(ConnectionVersions.refusal("0.4.0", "0.4.0-beta.1"))
    }

    /** 讀不出用戶端版本時拒絕，訊息以問號代替用戶端版本。 */
    @Test
    fun `an unreadable client version is refused`() {
        val refusal = assertNotNull(ConnectionVersions.refusal("0.4.0", null))

        assertEquals(listOf("0.4.0", ConnectionVersions.UNREADABLE_VERSION), (refusal.contents as TranslatableContents).args.toList())
    }

    /** 寫入的版本可以原樣讀回，包含多位元組字元。 */
    @Test
    fun `a written version reads back`() {
        listOf("0.4.0+1.21.1-neoforge", "0.4.0-測試").forEach { version ->
            val buf = FriendlyByteBuf(Unpooled.buffer())
            ConnectionVersions.write(buf, version)

            assertEquals(version, ConnectionVersions.read(buf))
        }
    }

    /** 編碼後超過位元組上限的版本寫不出去，也讀不進來；多位元組字元依位元組計算，不依字元數。 */
    @Test
    fun `versions over the byte limit are rejected on both sides`() {
        val asciiTooLong = "0".repeat(ConnectionVersions.MAX_VERSION_BYTES + 1)
        val multibyteTooLong = "測".repeat(ConnectionVersions.MAX_VERSION_BYTES / 3 + 1)
        val multibyteAtLimit = "測".repeat(ConnectionVersions.MAX_VERSION_BYTES / 3)

        listOf(asciiTooLong, multibyteTooLong).forEach { tooLong ->
            assertFailsWith<IllegalArgumentException> { ConnectionVersions.write(FriendlyByteBuf(Unpooled.buffer()), tooLong) }
            assertNull(ConnectionVersions.read(FriendlyByteBuf(Unpooled.buffer()).apply { writeUtf(tooLong) }))
        }
        val buf = FriendlyByteBuf(Unpooled.buffer())
        ConnectionVersions.write(buf, multibyteAtLimit)
        assertEquals(multibyteAtLimit, ConnectionVersions.read(buf))
    }

    /** 內容不完整、空的或後面還有多餘資料的回覆讀不出版本。 */
    @Test
    fun `malformed replies read as no version`() {
        val truncated = FriendlyByteBuf(Unpooled.buffer()).apply { writeUtf("0.4.0") }.let { full ->
            FriendlyByteBuf(full.copy(0, full.writerIndex() - 1))
        }
        val trailing = FriendlyByteBuf(Unpooled.buffer()).apply {
            writeUtf("0.4.0")
            writeByte(1)
        }

        assertNull(ConnectionVersions.read(truncated))
        assertNull(ConnectionVersions.read(FriendlyByteBuf(Unpooled.buffer())))
        assertNull(ConnectionVersions.read(trailing))
    }

    /** 不是有效 UTF-8 的位元組不以替代字元讀成版本。 */
    @Test
    fun `invalid UTF-8 is not read as a version`() {
        val buf = FriendlyByteBuf(Unpooled.buffer()).apply {
            writeVarInt(3)
            writeBytes(byteArrayOf('0'.code.toByte(), 0xC3.toByte(), '4'.code.toByte()))
        }

        assertNull(ConnectionVersions.read(buf))
    }
}
