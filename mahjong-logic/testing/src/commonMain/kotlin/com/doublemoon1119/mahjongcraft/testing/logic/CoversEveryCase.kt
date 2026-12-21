package com.doublemoon1119.mahjongcraft.testing.logic

/**
 * 這個平台上，涵蓋大量情況的測試是否跑完每一種情況。
 *
 * 各平台執行同一份共用程式碼，由執行最快的平台跑完全部情況，其他平台只跑一部分，確認那份程式碼在該平台的行為相同。
 * 不使用共用程式碼的功能不可依此縮小範圍。
 */
expect val coversEveryCase: Boolean
