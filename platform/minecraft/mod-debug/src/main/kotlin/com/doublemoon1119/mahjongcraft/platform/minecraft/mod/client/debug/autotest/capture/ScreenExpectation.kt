package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

/** 擷取請求預期這一幀畫的畫面。 */
internal sealed interface ScreenExpectation {
    /** 不看畫的是什麼畫面。 */
    data object Unspecified : ScreenExpectation

    /**
     * 這一幀最後畫的（最上面的）畫面就是 [screen]。
     *
     * @property screen 畫面物件，以同一個物件比對。
     */
    class Exactly(val screen: Any) : ScreenExpectation
}
