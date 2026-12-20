package com.doublemoon1119.mahjongcraft.format.testing

/**
 * 讀取測試行程的環境變數。建置設定以環境變數把格式檔資料夾與更新模式交給測試。
 *
 * @param name 變數名稱。
 * @return 變數的值；沒有設定時為 null。
 */
internal expect fun environmentVariable(name: String): String?
