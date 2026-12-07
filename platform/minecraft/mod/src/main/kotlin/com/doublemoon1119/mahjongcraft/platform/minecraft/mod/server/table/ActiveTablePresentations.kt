package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table

import java.util.concurrent.ConcurrentHashMap
import kotlin.uuid.Uuid

/**
 * 各張桌子目前的表演識別碼：一次性的桌上表演實體只在它帶的識別碼仍是桌子目前的識別碼時顯示。
 *
 * - 一張桌子一個識別碼。表演在生成時（發布器的工作在加入佇列時）取得目前的識別碼。
 * - 清除桌子的暫時呈現時讓識別碼無效，之前生成的表演（包括所在區塊沒有載入、清不到的）之後一律移除。
 * - 一個伺服器 session 一份。新的 session 從空的開始，所以伺服器重開後舊的表演一律無效。
 * - 開發工具的預覽以合成的桌子識別碼取得識別碼，每次預覽留一筆到 session 結束。
 * - 加入佇列的準備在提交的執行緒，清除與實體 tick 在伺服器執行緒，各項操作都是單一的原子操作。
 */
class ActiveTablePresentations {
    /** 各張桌子目前的識別碼。 */
    private val current = ConcurrentHashMap<Uuid, Uuid>()

    /**
     * 取得桌子目前的識別碼，沒有時建立。
     *
     * @param tableId 桌子。
     * @return 目前的識別碼。
     */
    fun current(tableId: Uuid): Uuid = current.computeIfAbsent(tableId) { Uuid.random() }

    /**
     * 讓桌子目前的識別碼無效，之後的 [current] 建立新的識別碼。
     *
     * @param tableId 桌子。
     */
    fun invalidate(tableId: Uuid) {
        current.remove(tableId)
    }

    /**
     * 識別碼是否仍是桌子目前的識別碼。
     *
     * @param tableId 桌子。
     * @param key 表演帶的識別碼。
     * @return 仍是目前的識別碼時為 true。
     */
    fun isActive(tableId: Uuid, key: Uuid): Boolean = current[tableId] == key
}
