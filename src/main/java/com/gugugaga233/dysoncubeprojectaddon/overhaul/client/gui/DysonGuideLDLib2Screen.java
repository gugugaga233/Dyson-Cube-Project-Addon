package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ScrollerView;
import dev.vfyjxf.taffy.style.FlexDirection;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** LDLib2 guide screen with a scrollable chapter navigation rail. */
public final class DysonGuideLDLib2Screen extends DCPModularUIScreen {
    private static final int GUI_WIDTH = 600;
    private static final int GUI_HEIGHT = 340;
    private static final int SIDEBAR_WIDTH = 158;

    public DysonGuideLDLib2Screen() {
        this(0);
    }

    private DysonGuideLDLib2Screen(int page) {
        super(createUi(DysonGuidePages.clampPage(page)),
                Component.translatable("guide.dysoncubeproject.title"), DCPUiTheme.PURPLE);
    }

    private static ModularUI createUi(int page) {
        UIElement canvas = new UIElement();
        canvas.layout(layout -> layout.width(GUI_WIDTH).height(GUI_HEIGHT)
                .paddingAll(8).flexDirection(FlexDirection.COLUMN));
        canvas.style(style -> style.backgroundTexture(
                DCPUiComponents.borderedTexture(DCPUiTheme.SURFACE, DCPUiTheme.PURPLE)));

        UIElement header = new UIElement();
        header.layout(layout -> layout.widthPercent(100).height(30)
                .paddingHorizontal(8).flexDirection(FlexDirection.ROW));
        header.style(style -> style.backgroundTexture(
                DCPUiComponents.borderedTexture(DCPUiTheme.SURFACE_RAISED, DCPUiTheme.PURPLE)));
        Label title = DCPUiComponents.label(
                Component.translatable("guide.dysoncubeproject.title"), DCPUiTheme.TEXT, 12);
        title.layout(layout -> layout.flexGrow(1).heightPercent(100));
        Label hint = DCPUiComponents.label(
                Component.translatable("guide.dysoncubeproject.scroll_hint"),
                DCPUiTheme.TEXT_MUTED, 7);
        hint.layout(layout -> layout.width(164).heightPercent(100));
        Button close = DCPUiComponents.button(
                Component.translatable("guide.dysoncubeproject.close"), DCPUiTheme.PURPLE,
                () -> Minecraft.getInstance().setScreen(null));
        close.layout(layout -> layout.width(68).height(20));
        header.addChildren(title, hint, close);

        UIElement body = new UIElement();
        body.layout(layout -> layout.widthPercent(100).height(0).flexGrow(1)
                .flexShrink(1).minHeight(0)
                .paddingTop(6).flexDirection(FlexDirection.ROW));

        UIElement navigation = DCPUiComponents.card(DCPUiTheme.PURPLE);
        navigation.layout(layout -> layout.width(SIDEBAR_WIDTH).heightPercent(100)
                .minWidth(SIDEBAR_WIDTH).minHeight(0).flexShrink(0)
                .paddingAll(6).flexDirection(FlexDirection.COLUMN));
        Label navigationTitle = DCPUiComponents.label(
                Component.translatable("guide.dysoncubeproject.navigation"),
                DCPUiTheme.TEXT, 9);
        navigationTitle.layout(layout -> layout.widthPercent(100).height(18));
        Button unitToggle = DCPUiComponents.button(
                NumberUtils.getDisplayModeLabel(), DCPUiTheme.GOLD,
                () -> {
                    NumberUtils.toggleDisplayMode();
                    Minecraft.getInstance().setScreen(new DysonGuideLDLib2Screen(page));
                });
        unitToggle.layout(layout -> layout.widthPercent(100).height(18));
        ScrollerView chapterScroller = new ScrollerView();
        chapterScroller.layout(layout -> layout.widthPercent(100).height(0)
                .flexGrow(1).flexShrink(1).minWidth(0).minHeight(0).marginTop(4));
        chapterScroller.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.ALWAYS)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .adaptiveWidth(false)
                .adaptiveHeight(false));
        chapterScroller.verticalScroller(scroller -> {
            scroller.layout(layout -> layout.width(10).heightPercent(100)
                    .flexShrink(0));
            scroller.scrollerStyle(style -> style.scrollBarSize(18));
            scroller.scrollBar(button -> button.buttonStyle(style -> style
                    .baseTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.CYAN, DCPUiTheme.CYAN))
                    .hoverTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.BLUE, DCPUiTheme.TEXT))
                    .pressedTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.PURPLE, DCPUiTheme.TEXT))));
        });
        installScrollbarDragFix(chapterScroller);
        chapterScroller.viewContainer(container -> container.layout(layout -> layout
                .widthPercent(100).heightAuto().flexDirection(FlexDirection.COLUMN).gapRow(3)
                .paddingRight(2)));
        for (int index = 0; index < DysonGuidePages.PAGE_COUNT; index++) {
            int targetPage = index;
            Button chapter = DCPUiComponents.button(Component.translatable(
                    DysonGuidePages.titleKey(index)), DCPUiTheme.PURPLE,
                    () -> Minecraft.getInstance().setScreen(
                            new DysonGuideLDLib2Screen(targetPage)));
            chapter.layout(layout -> layout.widthPercent(100).height(18).flexShrink(0));
            DCPUiComponents.setNavigationState(chapter, DCPUiTheme.PURPLE, index == page);
            chapterScroller.addScrollViewChild(chapter);
        }
        navigation.addChildren(navigationTitle, unitToggle, chapterScroller);

        UIElement content = DCPUiComponents.card(DCPUiTheme.CYAN);
        content.layout(layout -> layout.width(0).flexGrow(1).flexShrink(1)
                .heightPercent(100).minWidth(0).minHeight(0)
                .paddingAll(9).flexDirection(FlexDirection.COLUMN));
        Label pageTitle = DCPUiComponents.label(Component.translatable(
                DysonGuidePages.titleKey(page)), DCPUiTheme.CYAN, 11);
        pageTitle.layout(layout -> layout.widthPercent(100).height(22));

        ScrollerView pageScroller = new ScrollerView();
        pageScroller.layout(layout -> layout.widthPercent(100).height(0).flexGrow(1)
                .flexShrink(1).minWidth(0).minHeight(0));
        pageScroller.scrollerStyle(style -> style
                .mode(ScrollerMode.VERTICAL)
                .verticalScrollDisplay(ScrollDisplay.ALWAYS)
                .horizontalScrollDisplay(ScrollDisplay.NEVER)
                .adaptiveWidth(false)
                .adaptiveHeight(false));
        pageScroller.verticalScroller(scroller -> {
            scroller.layout(layout -> layout.width(10).heightPercent(100)
                    .flexShrink(0));
            scroller.scrollerStyle(style -> style.scrollBarSize(18));
            scroller.scrollBar(button -> button.buttonStyle(style -> style
                    .baseTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.CYAN, DCPUiTheme.CYAN))
                    .hoverTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.BLUE, DCPUiTheme.TEXT))
                    .pressedTexture(DCPUiComponents.borderedTexture(
                            DCPUiTheme.PURPLE, DCPUiTheme.TEXT))));
        });
        installScrollbarDragFix(pageScroller);
        pageScroller.viewContainer(container -> container.layout(layout -> layout
                .widthPercent(100).heightAuto().flexDirection(FlexDirection.COLUMN)));
        Label pageBody = DCPUiComponents.wrappedLabel(Component.translatable(
                DysonGuidePages.bodyKey(page)), DCPUiTheme.TEXT, 9);
        pageBody.layout(layout -> layout.widthPercent(100).paddingAll(3));
        pageBody.textStyle(style -> style.textWrap(TextWrap.WRAP)
                .adaptiveHeight(true).lineSpacing(3)
                .textAlignVertical(Vertical.TOP));
        UIElement pageContent = new UIElement();
        pageContent.layout(layout -> layout.widthPercent(100).heightAuto()
                .flexDirection(FlexDirection.COLUMN).gapRow(5));
        pageContent.addChild(pageBody);
        if (DysonGuidePages.showsFluxSuffixTable(page)) {
            pageContent.addChild(createFluxSuffixTable());
        }
        pageScroller.addScrollViewChild(pageContent);

        UIElement footer = new UIElement();
        footer.layout(layout -> layout.widthPercent(100).height(24)
                .paddingTop(4).flexDirection(FlexDirection.ROW));
        Button previous = DCPUiComponents.button(
                Component.translatable("guide.dysoncubeproject.previous"), DCPUiTheme.CYAN,
                () -> Minecraft.getInstance().setScreen(new DysonGuideLDLib2Screen(
                        DysonGuidePages.clampPage(page - 1))));
        previous.layout(layout -> layout.width(94).height(20));
        previous.setActive(page > 0);
        Label pageNumber = DCPUiComponents.label(
                Component.translatable("guide.dysoncubeproject.page_number",
                        page + 1, DysonGuidePages.PAGE_COUNT), DCPUiTheme.TEXT_MUTED, 8);
        pageNumber.layout(layout -> layout.flexGrow(1).height(20));
        pageNumber.textStyle(style -> style.textAlignHorizontal(Horizontal.CENTER));
        Button next = DCPUiComponents.button(
                Component.translatable("guide.dysoncubeproject.next"), DCPUiTheme.CYAN,
                () -> Minecraft.getInstance().setScreen(new DysonGuideLDLib2Screen(
                        DysonGuidePages.clampPage(page + 1))));
        next.layout(layout -> layout.width(94).height(20));
        next.setActive(page < DysonGuidePages.PAGE_COUNT - 1);
        footer.addChildren(previous, pageNumber, next);

        content.addChildren(pageTitle, pageScroller, footer);
        body.addChildren(navigation, content);
        canvas.addChildren(header, body);
        return DCPModularUIScreen.responsiveUi(canvas, GUI_WIDTH, GUI_HEIGHT, true);
    }

    private static UIElement createFluxSuffixTable() {
        UIElement table = new UIElement();
        table.layout(layout -> layout.widthPercent(100).heightAuto()
                .flexDirection(FlexDirection.COLUMN).gapRow(2)
                .paddingAll(3));
        table.style(style -> style.backgroundTexture(
                DCPUiComponents.borderedTexture(DCPUiTheme.SURFACE, DCPUiTheme.PURPLE)));
        table.addChild(createSuffixTableRow(
                Component.translatable("guide.dysoncubeproject.suffix_table.suffix"),
                Component.translatable("guide.dysoncubeproject.suffix_table.exponent"),
                Component.translatable("guide.dysoncubeproject.suffix_table.example"), true));
        for (String[] row : DysonGuidePages.fluxSuffixTableRows()) {
            String suffix = row[0];
            String exponent = row[1];
            table.addChild(createSuffixTableRow(
                    Component.literal(suffix),
                    Component.literal("10^" + exponent),
                    Component.translatable("guide.dysoncubeproject.suffix_table.value",
                            "1" + suffix, exponent), false));
        }
        return table;
    }

    private static UIElement createSuffixTableRow(Component suffix, Component exponent,
                                                   Component example, boolean header) {
        UIElement row = new UIElement();
        row.layout(layout -> layout.widthPercent(100).height(18)
                .flexDirection(FlexDirection.ROW).flexShrink(0));
        int fill = header ? DCPUiTheme.SURFACE_SELECTED : DCPUiTheme.SURFACE_RAISED;
        int border = header ? DCPUiTheme.PURPLE : DCPUiTheme.BORDER;
        row.addChildren(
                createSuffixTableCell(suffix, 20, fill, border, header),
                createSuffixTableCell(exponent, 30, fill, border, header),
                createSuffixTableCell(example, 50, fill, border, header));
        return row;
    }

    private static Label createSuffixTableCell(Component text, float widthPercent, int fill,
                                               int border, boolean centered) {
        Label cell = DCPUiComponents.label(text, DCPUiTheme.TEXT, 8);
        cell.layout(layout -> layout.widthPercent(widthPercent).height(18)
                .paddingHorizontal(3).flexShrink(0));
        cell.style(style -> style.backgroundTexture(
                DCPUiComponents.borderedTexture(fill, border)));
        cell.textStyle(style -> style.textAlignHorizontal(
                centered ? Horizontal.CENTER : Horizontal.LEFT));
        return cell;
    }

}
