package com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal

/**
 * 建立可由多個執行緒同時讀寫的空 Map。
 *
 * 每次讀取、寫入與移除單一鍵都是原子操作，不需要呼叫端另外加鎖。不接受 null 鍵或 null 值。
 *
 * 走訪時可以修改內容，不會丟出並行修改例外：
 *
 * - 走訪開始之後的修改不一定看得到。
 * - 走訪順序沒有規定，各平台不同；需要固定順序時由呼叫端排序。
 *
 * @return 新的空 Map。
 */
expect fun <K : Any, V : Any> concurrentMutableMap(): MutableMap<K, V>
