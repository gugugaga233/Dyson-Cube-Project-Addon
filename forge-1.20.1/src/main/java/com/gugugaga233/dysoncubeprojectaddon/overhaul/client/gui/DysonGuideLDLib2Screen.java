package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ModularUI;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.UIElement;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Horizontal;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ScrollDisplay;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ScrollerMode;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.TextWrap;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Vertical;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Button;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Label;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ScrollerView;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.FlexDirection;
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
        super(createUi(page), Component.translatable("guide.dysoncubeproject.title"), DCPUiTheme.PURPLE);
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
                    DysonGuidePages.PAGE_PREFIX + index + ".title"), DCPUiTheme.PURPLE,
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
                DysonGuidePages.PAGE_PREFIX + page + ".title"), DCPUiTheme.CYAN, 11);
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
                DysonGuidePages.PAGE_PREFIX + page + ".body"), DCPUiTheme.TEXT, 9);
        pageBody.layout(layout -> layout.widthPercent(100).paddingAll(3));
        pageBody.textStyle(style -> style.textWrap(TextWrap.WRAP)
                .adaptiveHeight(true).lineSpacing(3)
                .textAlignVertical(Vertical.TOP));
        UIElement pageContent = new UIElement();
        pageContent.layout(layout -> layout.widthPercent(100).heightAuto()
                .flexDirection(FlexDirection.COLUMN).gapRow(5));
        pageContent.addChild(pageBody);
        if (page == 9 || page == 10) {
            pageContent.addChild(createFluxSuffixTable(page));
        }
        pageScroller.addScrollViewChild(pageContent);

        UIElement footer = new UIElement();
        footer.layout(layout -> layout.widthPercent(100).height(24)
                .paddingTop(4).flexDirection(FlexDirection.ROW));
        Button previous = DCPUiComponents.button(
                Component.translatable("guide.dysoncubeproject.previous"), DCPUiTheme.CYAN,
                () -> Minecraft.getInstance().setScreen(new DysonGuideLDLib2Screen(
                        Math.max(0, page - 1))));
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
                        Math.min(DysonGuidePages.PAGE_COUNT - 1, page + 1))));
        next.layout(layout -> layout.width(94).height(20));
        next.setActive(page < DysonGuidePages.PAGE_COUNT - 1);
        footer.addChildren(previous, pageNumber, next);

        content.addChildren(pageTitle, pageScroller, footer);
        body.addChildren(navigation, content);
        canvas.addChildren(header, body);
        return DCPModularUIScreen.responsiveUi(canvas, GUI_WIDTH, GUI_HEIGHT, true);
    }

    private static UIElement createFluxSuffixTable(int page) {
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
        String[][] rows = page == 9 ? firstSuffixTableRows() : secondSuffixTableRows();
        for (String[] row : rows) {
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

    private static String[][] firstSuffixTableRows() {
        return new String[][]{
                {"Dc", "33"}, {"Ud", "36"}, {"Dd", "39"}, {"Td", "42"},
                {"Qad", "45"}, {"Qid", "48"}, {"Sxd", "51"}, {"Spd", "54"},
                {"Ocdd", "57"}, {"Nod", "60"}, {"Vg", "63"}, {"Uvg", "66"},
                {"Dvg", "69"}, {"Tvg", "72"}, {"Qavg", "75"}, {"Qivg", "78"},
                {"Sxvg", "81"}, {"Spvg", "84"}, {"Ocvg", "87"}, {"Novg", "90"},
                {"Tg", "93"}, {"Utg", "96"}, {"Dtg", "99"}, {"Ttg", "102"},
                {"Qatg", "105"}, {"Qitg", "108"}, {"Sxtg", "111"}, {"Sptg", "114"},
                {"Octg", "117"}, {"Notg", "120"}
        };
    }

    private static String[][] secondSuffixTableRows() {
        return new String[][]{
                {"Qag", "123"}, {"Uqag", "126"}, {"Dqag", "129"}, {"Tqag", "132"},
                {"Qaqag", "135"}, {"Qiqag", "138"}, {"Sxqag", "141"}, {"Spqag", "144"},
                {"Ocqag", "147"}, {"Noqag", "150"}, {"Qig", "153"}, {"UQig", "156"},
                {"DQig", "159"}, {"TQig", "162"}, {"QaQig", "165"}, {"QiQig", "168"},
                {"SxQig", "171"}, {"SpQig", "174"}, {"OcQig", "177"}, {"NoQig", "180"},
                {"Sxg", "183"}, {"USxg", "186"}, {"DSxg", "189"}, {"TSxg", "192"},
                {"QaSxg", "195"}, {"QiSxg", "198"}, {"SxSxg", "201"}, {"SpSxg", "204"},
                {"OcSxg", "207"}, {"NoSxg", "210"}, {"Spg", "213"}, {"USpg", "216"},
                {"DSpg", "219"}, {"TSpg", "222"}, {"QaSpg", "225"}, {"QiSpg", "228"},
                {"SxSpg", "231"}, {"SpSpg", "234"}, {"OcSpg", "237"}, {"NoSpg", "240"},
                {"Ocg", "243"}, {"UOcg", "246"}, {"DOcg", "249"}, {"TOcg", "252"},
                {"QaOcg", "255"}, {"QiOcg", "258"}, {"SxOcg", "261"}, {"SpOcg", "264"},
                {"OcOcg", "267"}, {"NoOcg", "270"}, {"Nog", "273"}, {"UNog", "276"},
                {"DNog", "279"}, {"TNog", "282"}, {"QaNog", "285"}, {"QiNog", "288"},
                {"SxNog", "291"}, {"SpNog", "294"}, {"OcNog", "297"}, {"NoNog", "300"}
        };
    }
}
