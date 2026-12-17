package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

/** 加速的一輪中，一個步驟由誰取得刻速租約。原速的一輪都不取得。 */
internal enum class AutotestStepTickLease {
    /** 執行器在這一步開始前取得、結束後釋放，見 [AutotestClientRunner]。 */
    RUNNER,

    /** 步驟自己在需要的範圍取得，例如 [withMatchAcceleration]。 */
    SELF,

    /** 不加速：步驟會離開或換掉世界、自己改刻速，或本身在驗證刻速與畫面時機。 */
    NONE,
}
