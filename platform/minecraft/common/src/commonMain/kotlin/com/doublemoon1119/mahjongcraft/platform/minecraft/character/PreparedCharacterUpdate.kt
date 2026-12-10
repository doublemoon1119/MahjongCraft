package com.doublemoon1119.mahjongcraft.platform.minecraft.character

/**
 * [AiCharacterStateStore.prepareUpdate] 準備好、尚未寫入的更新。
 *
 * @property expected 準備時讀到的封套。
 * @property next 寫入的封套。
 */
class PreparedCharacterUpdate internal constructor(
    internal val expected: AiCharacterStateStore.Envelope,
    internal val next: AiCharacterStateStore.Envelope,
)
