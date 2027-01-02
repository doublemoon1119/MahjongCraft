package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 讓聊天畫面中的 HUD 點擊得知指令補全清單是否展開。 */
@Mixin(ChatScreen.class)
public interface ChatScreenAccessor {
    /**
     * 聊天畫面的指令補全。
     *
     * @return 指令補全。
     */
    @Accessor("commandSuggestions")
    CommandSuggestions mahjongcraft$commandSuggestions();
}
