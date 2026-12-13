package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla;

/** 除錯模組的 mixin 加在用戶端上的計時器存取。 */
public interface DebugClientTickAccess {
    /** @return 用戶端的即時計時器。 */
    Object mahjongcraft$timer();
}
