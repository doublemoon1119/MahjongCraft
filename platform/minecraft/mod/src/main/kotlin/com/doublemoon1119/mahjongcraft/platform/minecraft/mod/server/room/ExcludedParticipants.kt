package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.room

/** 指令玩家目前能否管理所在房間的排除名單，以及名單的內容。 */
sealed interface ExcludedParticipants {
    /** 玩家不在任何房間或對局。 */
    data object NotInRoom : ExcludedParticipants

    /** 所在房間已經開始對局，對局中不能修改名單。 */
    data object GameStarted : ExcludedParticipants

    /** 玩家不是房主。 */
    data object NotHost : ExcludedParticipants

    /**
     * 房主可以管理的名單。
     *
     * @property candidates 被排除的參與者，沒有時為空。
     */
    data class Listed(val candidates: List<ExcludedParticipantCandidate>) : ExcludedParticipants
}
