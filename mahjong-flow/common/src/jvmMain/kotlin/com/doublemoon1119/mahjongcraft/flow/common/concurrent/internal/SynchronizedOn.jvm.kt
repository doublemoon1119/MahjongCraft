package com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal

actual fun <T> synchronizedOn(lock: Any, block: () -> T): T = synchronized(lock, block)
