package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

/**
 * 光影模組是否正在畫陰影圖：開了光影包時，光影模組每一幀會先從光源方向把世界畫一次，得出哪裡被擋住。
 *
 * 由用戶端的 Koin 定義提供；目前以 Iris 的 API 判斷（見 [IrisShadowPassProbe]）。沒有安裝光影模組時一律為否。
 */
fun interface ShadowPassProbe {
    /**
     * 目前是否在畫陰影圖。
     *
     * @return 正在畫陰影圖時為 true。
     */
    fun active(): Boolean
}
