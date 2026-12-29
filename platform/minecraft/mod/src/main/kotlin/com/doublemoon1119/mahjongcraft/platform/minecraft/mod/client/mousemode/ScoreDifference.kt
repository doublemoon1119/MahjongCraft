package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

/**
 * 一家比自己多或少幾分。
 *
 * @param score 這一家的分數。
 * @param ownScore 自己的分數。
 * @return 比自己多時為正。
 */
internal fun scoreDifference(score: Int, ownScore: Int): Long = score.toLong() - ownScore
