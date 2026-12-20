package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup.fixture

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup.fixture.mixin.PreloadSkipped

/** 預先載入的起點：參照 [PreloadReached] 與應略過的 [PreloadSkipped]。 */
internal class PreloadRoot {
    /**
     * 建立下一層的類別。
     *
     * @return 下一層的類別。
     */
    fun next(): PreloadReached = PreloadReached()

    /**
     * 在方法內容中參照應略過的類別；方法簽章不提到它，讀取方法時 JVM 才不會載入它。
     *
     * @return 應略過的類別的物件。
     */
    fun skipped(): Any = PreloadSkipped()
}

/** 起點直接參照的類別，再參照 [PreloadNested]。 */
internal class PreloadReached {
    /** 下一層的類別。 */
    val nested: PreloadNested? = null
}

/** 起點間接參照的類別。 */
internal class PreloadNested

/** 沒有被任何類別參照的類別。 */
internal class PreloadUnreachable
