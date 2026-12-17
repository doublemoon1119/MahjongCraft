package com.doublemoon1119.mahjongcraft.format.persistence.state

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.core.persistenceJson
import com.doublemoon1119.mahjongcraft.format.persistence.game.TableStatePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.game.toPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.table.TableState

/**
 * 把一份桌況寫成保存格式的內容，例如平台記下「桌上最後呈現的是哪一份桌況」，讀檔後與權威桌況寫出的內容比較。
 *
 * - 與權威狀態使用同一份桌況 DTO 與轉換。同一份桌況每次寫出的內容相同，所以內容相同就表示桌況相同；
 *   不讀回物件比較，讀回的物件不一定與原本的物件相等。
 * - 不屬於權威狀態，沒有自己的版本與遷移；格式改變後舊內容只是比較不相同。
 *
 * @property registries 規則設定、牌河、流局原因、擴充動作與規則組件的保存轉換。
 */
class TableStateSnapshotPersistenceCodec(private val registries: PersistenceRegistries) {
    /**
     * 編碼一份桌況。
     *
     * @param state 桌況。
     * @return JSON 字串。
     */
    fun encode(state: TableState): String = persistenceJson.encodeToString(
        serializer = TableStatePersistenceDto.serializer(),
        value = state.toPersistenceDto(
            ruleConfigRegistry = registries.ruleConfigs,
            discardPileRegistry = registries.discardPiles,
            exhaustiveDrawReasonRegistry = registries.exhaustiveDrawReasons,
            extensionGameActionRegistry = registries.extensionGameActions,
            componentRegistry = registries.components,
        ),
    )
}
