package com.doublemoon1119.mahjongcraft.platform.minecraft.room

/**
 * 替指令輸入取簡短的文字：完整 ID 最後一段，例如 `mahjongcraft:hongkong/config/game_length` 取 `game_length`。
 * 最後一段與其他 ID 相同時使用完整 ID。
 *
 * @param ids 可以輸入的完整 ID，彼此不同。
 * @return 指令文字對應的完整 ID，順序與 [ids] 相同。
 */
fun shortIdTokens(ids: Collection<String>): Map<String, String> {
    fun shortToken(id: String): String = id.substringAfterLast(':').substringAfterLast('/')
    val counts = ids.groupingBy(::shortToken).eachCount()
    return ids.associateBy { id -> shortToken(id).takeIf { counts[it] == 1 } ?: id }
}
