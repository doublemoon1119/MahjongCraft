package com.doublemoon1119.mahjongcraft.platform.minecraft.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationLayout

/**
 * 找出整個版面最外層的容器，也就是背景鋪滿面板的那一個。
 *
 * @param root 整個版面。
 * @return 略過動畫、尺寸限制等包裝後的第一個容器。版面不是由容器組成時為 null。
 */
tailrec fun outermostContainer(root: PresentationLayout): PresentationLayout? = when (root) {
    is PresentationLayout.Row, is PresentationLayout.Column, is PresentationLayout.Grid, is PresentationLayout.Box -> root
    is PresentationLayout.Weighted -> outermostContainer(root.child)
    is PresentationLayout.SizeConstraint -> outermostContainer(root.child)
    is PresentationLayout.Positioned -> outermostContainer(root.child)
    is PresentationLayout.Animated -> outermostContainer(root.child)
    is PresentationLayout.IfPresent -> outermostContainer(root.child)
    is PresentationLayout.Text,
    is PresentationLayout.PlayerIdentity,
    is PresentationLayout.Tile,
    is PresentationLayout.TileList,
    is PresentationLayout.TileGroups,
    is PresentationLayout.RepeatEntries,
    is PresentationLayout.Spacer,
    is PresentationLayout.Arrow,
    -> null
}
