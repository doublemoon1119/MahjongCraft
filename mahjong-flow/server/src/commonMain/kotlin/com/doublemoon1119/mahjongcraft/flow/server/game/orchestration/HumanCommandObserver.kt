package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

/**
 * 接收被對局採用的真人玩家命令，例如開發工具確認某位玩家的每一張打牌都來自自動操作。
 *
 * - 每次分派至多回報一次：命令的第一筆一般寫入生效時回報；後備命令是另一次分派，另外回報。命令沒有寫入生效時不回報，
 *   之後被取消或丟出例外也不撤回。
 * - AI 玩家的命令不回報。
 * - 在交易鎖內同步呼叫（與提交回執相同），之後的交易讀到的狀態一定晚於這次回報；實作須快、不可掛起、不得重入權威狀態。
 */
fun interface HumanCommandObserver {
    /**
     * 接收一次被採用的真人命令。
     *
     * @param command 被採用的命令。
     */
    fun onAdopted(command: AdoptedHumanCommand)

    /** 不接收的實作。 */
    companion object {
        /** 不做任何事。 */
        val NONE: HumanCommandObserver = HumanCommandObserver { }
    }
}
