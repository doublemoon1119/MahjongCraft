package com.doublemoon1119.mahjongcraft.flow.server.state.venue

/**
 * 標記直接寫入權威狀態或成員索引的入口：不經過流程的規則檢查、交易與效果交接，直接替換、移除或認領。
 *
 * - flow server 自己的流程、開發工具與測試可以使用；這些編譯由建置慣例加上 opt-in。
 * - 正式的平台程式碼改用流程提供的具名入口，例如拆桌清理、桌子重建與讀檔安裝；在原始碼中 opt-in 或壓掉 opt-in 錯誤
 *   會被靜態檢查擋下。
 */
@RequiresOptIn(
    message = "Raw authoritative writes bypass the flow; use a named flow entry instead.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class RawAuthoritativeWrite
