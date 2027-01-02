package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.CommandSuggestionListState;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** 以原版的 {@code isVisible} 回報指令補全清單是否展開。 */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin implements CommandSuggestionListState {
    @Shadow
    public abstract boolean isVisible();

    @Override
    public boolean mahjongcraftSuggestionListVisible() {
        return isVisible();
    }
}
