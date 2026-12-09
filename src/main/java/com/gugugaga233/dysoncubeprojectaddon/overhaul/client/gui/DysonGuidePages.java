package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

public final class DysonGuidePages {
    private static final int[] PAGE_IDS = {0, 3, 8, 10, 12, 13, 14, 15, 16, 17, 18, 19};
    public static final int PAGE_COUNT = PAGE_IDS.length;
    public static final int LARGE_NUMBERS_PAGE_ID = 8;
    public static final int BIOLOGY_CAPTURE_PAGE_ID = 10;
    public static final int COSMIC_HEART_REWARDS_PAGE_ID = 12;
    public static final int RESOURCE_HELP_PAGE_ID = 13;
    public static final int LIGHTNING_ENERGY_PAGE_ID = 19;
    public static final String PAGE_PREFIX = "guide.dysoncubeproject.page.";

    public static int clampPage(int page) {
        return Math.max(0, Math.min(PAGE_COUNT - 1, page));
    }

    public static int pageId(int page) {
        return PAGE_IDS[page];
    }

    public static String titleKey(int page) {
        return PAGE_PREFIX + pageId(page) + ".title";
    }

    public static String bodyKey(int page) {
        return PAGE_PREFIX + pageId(page) + ".body";
    }

    public static boolean showsFluxSuffixTable(int page) {
        return pageId(page) == LARGE_NUMBERS_PAGE_ID;
    }

    public static String[][] fluxSuffixTableRows() {
        return new String[][]{
                {"Dc", "33"}, {"Ud", "36"}, {"Dd", "39"}, {"Td", "42"},
                {"Qad", "45"}, {"Qid", "48"}, {"Sxd", "51"}, {"Spd", "54"},
                {"Ocdd", "57"}, {"Nod", "60"}, {"Vg", "63"}, {"Uvg", "66"},
                {"Dvg", "69"}, {"Tvg", "72"}, {"Qavg", "75"}, {"Qivg", "78"},
                {"Sxvg", "81"}, {"Spvg", "84"}, {"Ocvg", "87"}, {"Novg", "90"},
                {"Tg", "93"}, {"Utg", "96"}, {"Dtg", "99"}, {"Ttg", "102"},
                {"Qatg", "105"}, {"Qitg", "108"}, {"Sxtg", "111"}, {"Sptg", "114"},
                {"Octg", "117"}, {"Notg", "120"}, {"Qag", "123"}, {"Uqag", "126"},
                {"Dqag", "129"}, {"Tqag", "132"}, {"Qaqag", "135"}, {"Qiqag", "138"},
                {"Sxqag", "141"}, {"Spqag", "144"}, {"Ocqag", "147"}, {"Noqag", "150"},
                {"Qig", "153"}, {"UQig", "156"}, {"DQig", "159"}, {"TQig", "162"},
                {"QaQig", "165"}, {"QiQig", "168"}, {"SxQig", "171"}, {"SpQig", "174"},
                {"OcQig", "177"}, {"NoQig", "180"}, {"Sxg", "183"}, {"USxg", "186"},
                {"DSxg", "189"}, {"TSxg", "192"}, {"QaSxg", "195"}, {"QiSxg", "198"},
                {"SxSxg", "201"}, {"SpSxg", "204"}, {"OcSxg", "207"}, {"NoSxg", "210"},
                {"Spg", "213"}, {"USpg", "216"}, {"DSpg", "219"}, {"TSpg", "222"},
                {"QaSpg", "225"}, {"QiSpg", "228"}, {"SxSpg", "231"}, {"SpSpg", "234"},
                {"OcSpg", "237"}, {"NoSpg", "240"}, {"Ocg", "243"}, {"UOcg", "246"},
                {"DOcg", "249"}, {"TOcg", "252"}, {"QaOcg", "255"}, {"QiOcg", "258"},
                {"SxOcg", "261"}, {"SpOcg", "264"}, {"OcOcg", "267"}, {"NoOcg", "270"},
                {"Nog", "273"}, {"UNog", "276"}, {"DNog", "279"}, {"TNog", "282"},
                {"QaNog", "285"}, {"QiNog", "288"}, {"SxNog", "291"}, {"SpNog", "294"},
                {"OcNog", "297"}, {"NoNog", "300"}
        };
    }

    private DysonGuidePages() {
    }
}
