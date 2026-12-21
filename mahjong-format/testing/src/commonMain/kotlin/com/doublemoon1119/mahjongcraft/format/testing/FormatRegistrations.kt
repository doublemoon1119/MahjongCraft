package com.doublemoon1119.mahjongcraft.format.testing

import kotlinx.serialization.descriptors.SerialDescriptor

/**
 * 一個模組登記的可擴充格式：每個登記的鍵與它的 DTO 型別。
 *
 * 由 [RecordingPersistenceRegistrars] 與 [RecordingNetworkDtoRegistrars] 在登記時記下，再寫進 [FormatSnapshot]。
 */
class FormatRegistrations {
    /** 以「登記表/鍵」索引的 DTO 描述與附註。 */
    private val entries = mutableMapOf<String, Pair<SerialDescriptor, String>>()

    /**
     * 記下一筆登記。
     *
     * @param registry 登記表名稱。
     * @param key 登記的鍵，例如 type key 或序列化名稱。
     * @param descriptor DTO 的序列化描述。
     * @param note 會影響寫出資料的附註，例如是否在精簡牌譜中壓縮。
     * @throws IllegalArgumentException 同一個登記表登記了兩次同一個鍵時拋出。
     */
    internal fun record(registry: String, key: String, descriptor: SerialDescriptor, note: String = "") {
        val previous = entries.put("$registry/$key", descriptor to note)
        require(previous == null) { "Registry $registry has $key registered twice" }
    }

    /**
     * 某個登記表已記下的鍵。
     *
     * @param registry 登記表名稱。
     * @return 鍵的集合。
     */
    internal fun keys(registry: String): Set<String> = entries.keys.filter { it.startsWith("$registry/") }.mapTo(linkedSetOf()) { it.substringAfter('/') }

    /**
     * 寫進快照：登記對照表與每個 DTO 的結構。
     *
     * @param snapshot 要寫入的快照。
     * @param section 段落名稱的字首。
     */
    fun addTo(snapshot: FormatSnapshot, section: String) {
        snapshot.table(
            section = "$section registrations",
            rows = entries.mapValues { (_, value) -> value.first.serialName + value.second },
        )
        snapshot.serialRoots(section = "$section types", roots = entries.values.map { it.first })
    }
}
