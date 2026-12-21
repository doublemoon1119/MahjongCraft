package com.doublemoon1119.mahjongcraft.format.testing

internal actual fun environmentVariable(name: String): String? = System.getenv(name)
