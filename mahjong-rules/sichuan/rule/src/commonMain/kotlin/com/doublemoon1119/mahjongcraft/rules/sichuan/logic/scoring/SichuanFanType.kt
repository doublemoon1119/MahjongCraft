package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

/**
 * 四川麻將計番的項目。
 *
 * - 牌型項目一手牌只取番數最高的一項。
 * - 加番項目可以同時成立，各加 [fan] 番。根每有一組加一次。
 * - 天胡、地胡成立時直接以封頂計，[fan] 不使用。
 *
 * @property fan 這一項的番數。
 * @property isPattern 是否為牌型項目。
 */
enum class SichuanFanType(val fan: Int, val isPattern: Boolean) {
    /** 平胡：四組面子加一對將，沒有其他牌型。 */
    PLAIN(fan = 0, isPattern = true),

    /** 對對胡：面子全是刻子或槓。 */
    ALL_PUNGS(fan = 1, isPattern = true),

    /** 清一色：整手牌只有一種花色。 */
    FULL_FLUSH(fan = 2, isPattern = true),

    /** 七對：七組對子，四張相同的牌算兩對。 */
    SEVEN_PAIRS(fan = 2, isPattern = true),

    /** 帶么九：每組面子與將都有 1 或 9。 */
    TERMINALS_IN_ALL_SETS(fan = 2, isPattern = true),

    /** 將對：對對胡，而且每張牌都是 2、5、8。 */
    TWO_FIVE_EIGHT_ALL_PUNGS(fan = 3, isPattern = true),

    /** 清對：清一色的對對胡。 */
    FULL_FLUSH_ALL_PUNGS(fan = 3, isPattern = true),

    /** 清七對：清一色的七對。 */
    FULL_FLUSH_SEVEN_PAIRS(fan = 4, isPattern = true),

    /** 根：整手牌（含副露與和牌張）中四張相同的一組牌。 */
    ROOT(fan = 1, isPattern = false),

    /** 槓上開花：槓後補摸的牌自摸。 */
    WIN_AFTER_KAN(fan = 1, isPattern = false),

    /** 槓上炮：別人槓後打出的牌被和。 */
    WIN_ON_KAN_DISCARD(fan = 1, isPattern = false),

    /** 搶槓：和別人加槓的那張牌。 */
    ROBBING_KAN(fan = 1, isPattern = false),

    /** 海底：牌牆摸完後的最後一張牌和牌，包括自摸最後一張與和最後一張打出的牌。 */
    LAST_TILE(fan = 1, isPattern = false),

    /** 海底單吊：海底和牌，而且那張牌只能當將。 */
    SINGLE_WAIT_ON_LAST_TILE(fan = 1, isPattern = false),

    /** 自摸加番：自摸時多算的一番，只在設定為加番時成立。 */
    SELF_DRAW(fan = 1, isPattern = false),

    /** 天胡：莊家開局起手就和牌，以封頂計。 */
    HEAVENLY_WIN(fan = 0, isPattern = false),

    /** 地胡：閒家第一次摸牌就自摸，以封頂計。 */
    EARTHLY_WIN(fan = 0, isPattern = false),
}
