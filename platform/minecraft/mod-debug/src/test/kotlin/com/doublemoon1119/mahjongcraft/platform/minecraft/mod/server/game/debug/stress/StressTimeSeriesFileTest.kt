package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestPace
import java.nio.file.Files
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證時間序列 CSV 只建立新檔，不覆寫既有檔案。 */
class StressTimeSeriesFileTest {
    /** 檔名已存在時改用加上尾碼的新檔，既有檔案的內容不變。 */
    @Test
    fun `an existing file is kept and the new one gets a suffix`() {
        val directory = createTempDirectory("mahjongcraft-stress-csv-")
        try {
            val path = directory.resolve("stress-test.csv")
            Files.writeString(path, "existing")

            val created = StressTimeSeriesFile.create(path, "scenario", StressTestPace.entries.first(), StressHistoryMode.entries.first())
            created.close()

            assertEquals("existing", Files.readString(path))
            assertEquals(directory.resolve("stress-test-2.csv"), created.path)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
