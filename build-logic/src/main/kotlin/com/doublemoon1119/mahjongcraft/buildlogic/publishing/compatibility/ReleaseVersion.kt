package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

import com.doublemoon1119.mahjongcraft.buildlogic.publishing.SNAPSHOT_SUFFIX

/**
 * 版本線的一個版本，依語意化版本排序。
 *
 * @property text 版本的完整文字。
 */
internal class ReleaseVersion(val text: String) : Comparable<ReleaseVersion> {
    /** 主要、次要與修正版本號碼。 */
    private val numbers: List<Int> = text.substringBefore('-').split('.').map(String::toInt)

    /** 預覽版本的識別，例如 `beta.1`；正式版本為空。 */
    private val preRelease: String = text.substringAfter('-', "")

    /** 是否為開發中的版本。 */
    val inDevelopment: Boolean get() = text.endsWith(SNAPSHOT_SUFFIX)

    /** 是否為正式版本，不是預覽或開發中的版本。 */
    val isStable: Boolean get() = preRelease.isEmpty()

    /** 是否承諾與 [other] 相容：主要版本相同；主要版本為 0 時，次要版本也相同。 */
    fun isCompatibleWith(other: ReleaseVersion): Boolean = numbers[0] == other.numbers[0] && (numbers[0] > 0 || numbers[1] == other.numbers[1])

    /** 正式版本大於開發中的版本，開發中的版本大於預覽版本。 */
    override fun compareTo(other: ReleaseVersion): Int {
        numbers.zip(other.numbers).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> return a.compareTo(b) }
        if (preRelease == other.preRelease) return 0
        fun rank(version: ReleaseVersion) = if (version.isStable) 2 else if (version.inDevelopment) 1 else 0
        if (rank(this) != rank(other)) return rank(this).compareTo(rank(other))
        val (own, others) = preRelease.split('.') to other.preRelease.split('.')
        own.zip(others).firstOrNull { (a, b) -> a != b }?.let { (a, b) ->
            val (ownNumber, otherNumber) = a.toIntOrNull() to b.toIntOrNull()
            return if (ownNumber != null && otherNumber != null) ownNumber.compareTo(otherNumber) else a.compareTo(b)
        }
        return own.size.compareTo(others.size)
    }

    /** 版本的完整文字。 */
    override fun toString(): String = text
}

/**
 * 找出一個版本必須保持相容的上一個版本。
 *
 * @param current 目前的版本。
 * @param released 已經發布的版本。
 * @return 比 [current] 早、承諾相容的最新正式版本；沒有時為 null，例如第一次發布，或提高了承諾範圍的版本號碼。
 */
internal fun compatibleBaseline(current: ReleaseVersion, released: List<ReleaseVersion>): ReleaseVersion? =
    released.filter { it.isStable && it < current && current.isCompatibleWith(it) }.maxOrNull()
