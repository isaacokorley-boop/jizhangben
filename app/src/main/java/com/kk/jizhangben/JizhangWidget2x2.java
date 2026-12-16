package com.kk.jizhangben;

/** 2x2 小组件变体：净资产 + 总欠款精简版。
 *  澎湃负一屏支持 2x2/4x2/4x4；4x6 桌面布局下 4x2 拖负一屏仍被拒时用这个。
 *  逻辑全在 JizhangWidget，靠 isSmall() 区分布局。 */
public class JizhangWidget2x2 extends JizhangWidget {
    @Override boolean isSmall() { return true; }
}
