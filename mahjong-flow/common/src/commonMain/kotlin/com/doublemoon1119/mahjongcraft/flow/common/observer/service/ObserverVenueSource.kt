package com.doublemoon1119.mahjongcraft.flow.common.observer.service

/**
 * 平台在某一刻捕捉的場地來源，例如物理桌子的位置。
 *
 * 由平台層提供，內容對 Flow 層不透明。送出前平台以它確認來源仍是同一個，並記下收件連線供場地移除通知使用。
 */
interface ObserverVenueSource
