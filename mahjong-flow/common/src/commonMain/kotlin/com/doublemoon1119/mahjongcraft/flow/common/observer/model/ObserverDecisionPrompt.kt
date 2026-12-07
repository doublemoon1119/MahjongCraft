package com.doublemoon1119.mahjongcraft.flow.common.observer.model

/**
 * 決策提示的內容，例如可選的動作與它們的牌。
 *
 * 由平台產生與送出。實作須以內容判斷相等：同一份對局對同一個決策重算時得到相等的值，接收端因此不會因重算而重設操作狀態。
 */
interface ObserverDecisionPrompt
