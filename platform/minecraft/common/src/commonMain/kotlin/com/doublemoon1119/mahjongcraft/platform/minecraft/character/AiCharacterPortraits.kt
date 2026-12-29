package com.doublemoon1119.mahjongcraft.platform.minecraft.character

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.character.v0.AiCharacterFace
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0.PlayerPortraitSource

/** 以這個角色的臉作為頭像時的來源。 */
val AiCharacterFace.portraitSource: PlayerPortraitSource
    get() = when (this) {
        is AiCharacterFace.Tile -> PlayerPortraitSource.TileFace(assetKey)
        is AiCharacterFace.TextureRegion -> PlayerPortraitSource.TextureRegion(resourceId, u0, v0, u1, v1)
    }
