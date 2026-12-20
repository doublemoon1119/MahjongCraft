package com.doublemoon1119.mahjongcraft.flow.server.id

import kotlin.uuid.Uuid

/**
 * 對局流程產生新識別碼的來源，例如加入的 AI 玩家、鳴牌與槓牌組成的副露、反應視窗。
 *
 * - 正式遊戲使用 [RANDOM]，每次都是隨機的識別碼。
 * - 測試可換成依順序產生的來源，同樣的操作得到同樣的識別碼。
 */
fun interface IdSource {
    /**
     * 產生下一個識別碼。
     *
     * @return 新的識別碼。
     */
    fun next(): Uuid

    /** 內建的來源。 */
    companion object {
        /** 每次產生隨機識別碼的來源。 */
        val RANDOM: IdSource = IdSource { Uuid.random() }
    }
}
