package com.doublemoon1119.mahjongcraft.platform.minecraft.table.space

import kotlin.uuid.Uuid

/**
 * 決定每次檢查後要把哪些擺牌層標示送給哪些收件者，並記住每個收件者最後一次成功排入的狀態。
 *
 * - 規劃（[plan]、[planClear]、[planReplaced]、[planRetain]）只比較目前結果與各收件者最後成功排入的狀態，不改變紀錄。
 * - 呼叫端實際排入成功後呼叫 [delivered] 才更新該收件者的紀錄；拒送或失敗時紀錄不變，下一次規劃照常重送，內容沒變也一樣。
 * - 收件者換成另一個位置條目的標示時，先送帶舊條目的清除，再送新標示；同一批中一個收件者的某張桌子失敗時，呼叫端略過它之後
 *   同一張桌子的標示，其他桌子照常送出。
 * - 沒有擋住、也從未成功排入過標示的收件者不送任何東西。
 *
 * 收件者以 `equals` 比較；用連線物件時即為物件身分，玩家重連後的新連線沒有紀錄，會重新收到標示。
 *
 * @param R 收件者，例如玩家當時的連線。
 */
class TableSpaceObstructionSync<R : Any> {
    /** 每張桌子、每個收件者最後一次成功排入的標示。清除成功後移除該筆。 */
    private val published = mutableMapOf<Uuid, MutableMap<R, Published>>()

    /**
     * 規劃一張等待開局桌子這次的檢查結果。
     *
     * @param tableId 桌子 UUID。
     * @param payload 這次檢查結果的標示。
     * @param recipients 目前應該看到標示的收件者。
     * @param source 這次檢查的桌子位置條目。
     * @return 這次要送出的標示，同一收件者的清除排在新標示之前。
     */
    fun plan(
        tableId: Uuid,
        payload: TableSpaceObstructionPayloadDto,
        recipients: Set<R>,
        source: TableLocationEntry,
    ): List<TableSpaceObstructionDelivery<R>> {
        val previous = published[tableId].orEmpty()
        return buildList {
            (previous.keys + recipients).forEach { recipient ->
                val sent = previous[recipient]
                val sameSource = sent?.source === source
                if (sent != null && (!sameSource || recipient !in recipients || payload.cells.isEmpty())) {
                    add(TableSpaceObstructionDelivery(tableId, recipient, sent.payload.copy(cells = emptyList()), sent.source))
                }
                if (recipient in recipients && payload.cells.isNotEmpty() && (!sameSource || sent.payload != payload)) {
                    add(TableSpaceObstructionDelivery(tableId, recipient, payload, source))
                }
            }
        }
    }

    /**
     * 桌子的位置條目已換成 [source] 時，規劃清除舊條目的標示。新條目還無法檢查時使用。
     *
     * @param tableId 桌子 UUID。
     * @param source 桌子目前的位置條目。
     * @return 這次要送出的清除。
     */
    fun planReplaced(tableId: Uuid, source: TableLocationEntry): List<TableSpaceObstructionDelivery<R>> = published[tableId].orEmpty()
        .filterValues { it.source !== source }
        .map { (recipient, sent) -> TableSpaceObstructionDelivery(tableId, recipient, sent.payload.copy(cells = emptyList()), sent.source) }

    /**
     * 規劃清除一張桌子已送出的所有標示。
     *
     * @param tableId 桌子 UUID。
     * @return 這次要送出的清除。從未成功排入過標示時為空。
     */
    fun planClear(tableId: Uuid): List<TableSpaceObstructionDelivery<R>> = published[tableId].orEmpty()
        .map { (recipient, sent) -> TableSpaceObstructionDelivery(tableId, recipient, sent.payload.copy(cells = emptyList()), sent.source) }

    /**
     * 規劃清除已不再等待開局的桌子。
     *
     * @param waitingTableIds 目前仍在等待開局的桌子。
     * @param skip 這次不處理的桌子，例如有已確定移除的桌子。
     * @return 這次要送出的清除。
     */
    fun planRetain(waitingTableIds: Set<Uuid>, skip: (Uuid) -> Boolean): List<TableSpaceObstructionDelivery<R>> = (published.keys - waitingTableIds)
        .filterNot(skip)
        .flatMap(::planClear)

    /**
     * 記下一份標示已成功排入。設定時更新該收件者的紀錄；清除只在紀錄仍是同一個位置條目時移除。
     *
     * @param delivery 已成功排入的標示。
     */
    fun delivered(delivery: TableSpaceObstructionDelivery<R>) {
        val table = published.getOrPut(delivery.tableId) { mutableMapOf() }
        if (delivery.isClear) {
            if (table[delivery.recipient]?.source === delivery.source) table.remove(delivery.recipient)
        } else {
            table[delivery.recipient] = Published(delivery.payload, delivery.source)
        }
        if (table.isEmpty()) published.remove(delivery.tableId)
    }

    /**
     * 忘記不再有效的收件者，例如玩家已換成新連線或已離線。
     *
     * @param isCurrent 收件者是否仍有效。
     */
    fun retainRecipients(isCurrent: (R) -> Boolean) {
        published.values.forEach { table -> table.keys.removeAll { !isCurrent(it) } }
        published.values.removeAll { it.isEmpty() }
    }

    /**
     * 不送清除、直接忘記一張桌子的所有紀錄，例如客戶端已因桌子移除清掉標示。
     *
     * @param tableId 桌子 UUID。
     */
    fun forgetTable(tableId: Uuid) {
        published.remove(tableId)
    }

    /** 忘記所有已送出的標示，例如伺服器 session 結束時。客戶端斷線時自行清除。 */
    fun reset() {
        published.clear()
    }

    /**
     * 一個收件者最後一次成功排入的標示。
     *
     * @property payload 送出的內容。
     * @property source 產生這份內容的桌子位置條目。
     */
    private class Published(
        val payload: TableSpaceObstructionPayloadDto,
        val source: TableLocationEntry,
    )
}
