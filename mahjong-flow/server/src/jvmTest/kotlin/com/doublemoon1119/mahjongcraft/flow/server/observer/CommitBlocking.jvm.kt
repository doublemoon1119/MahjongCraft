package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.runBlocking

internal actual fun AuthoritativeStateStore.commitBlocking(action: suspend AuthoritativeStateStore.() -> Unit) = runBlocking { action() }
