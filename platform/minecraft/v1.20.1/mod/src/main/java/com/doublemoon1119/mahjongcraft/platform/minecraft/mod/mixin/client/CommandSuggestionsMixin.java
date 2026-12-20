package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.mixin.client;

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader.CommandSuggestionListState;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * 回報指令補全清單是否展開。這個版本沒有公開的查詢方法，改讀原版記著目前清單的欄位：清單展開時才有值，與畫面是否已重繪無關。
 */
@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin implements CommandSuggestionListState {
    /** 目前展開的補全清單。沒有展開時為 null。 */
    @Shadow
    @Nullable
    private CommandSuggestions.SuggestionsList suggestions;

    @Override
    public boolean mahjongcraftSuggestionListVisible() {
        return suggestions != null;
    }
}
