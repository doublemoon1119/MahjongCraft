package com.doublemoon1119.mahjongcraft.buildlogic.verification

/**
 * 依保留清單分類的掃描結果。
 *
 * @property unexpected 沒有任何一項保留的重複。
 * @property allowed 每一項保留的重複，依清單順序。
 * @property stale 已經沒有重複可保留的項目。
 */
internal data class DuplicateCodeVerdict(
    val unexpected: List<DuplicateCodeGroup>,
    val allowed: Map<DuplicateCodeAllowList.Entry, List<DuplicateCodeGroup>>,
    val stale: List<DuplicateCodeAllowList.Entry>,
) {
    /** 沒有新的重複，清單也沒有過時的項目。 */
    val passed: Boolean
        get() = unexpected.isEmpty() && stale.isEmpty()
}
