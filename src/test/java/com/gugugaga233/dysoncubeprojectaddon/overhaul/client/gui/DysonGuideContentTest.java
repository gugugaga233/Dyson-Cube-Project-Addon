package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DysonGuideContentTest {
    @Test
    void installedLanguagesHaveExactlyTheNavigableChaptersAfterFallback() throws IOException {
        Set<String> expectedKeys = new HashSet<>();
        for (int page = 0; page < DysonGuidePages.PAGE_COUNT; page++) {
            expectedKeys.add(DysonGuidePages.titleKey(page));
            expectedKeys.add(DysonGuidePages.bodyKey(page));
        }
        for (String locale : new String[]{"zh_cn", "en_us", "ja_jp", "tr_tr"}) {
            JsonObject language = language(locale);
            Set<String> actualKeys = new HashSet<>(language.keySet());
            actualKeys.removeIf(key -> !key.startsWith(DysonGuidePages.PAGE_PREFIX));
            assertTrue(expectedKeys.containsAll(actualKeys), locale);
            if (locale.equals("zh_cn") || locale.equals("en_us")) {
                assertEquals(expectedKeys, actualKeys, locale);
            }
            language = effectiveLanguage(locale);
            Set<String> effectiveKeys = new HashSet<>(language.keySet());
            effectiveKeys.removeIf(key -> !key.startsWith(DysonGuidePages.PAGE_PREFIX));
            assertEquals(expectedKeys, effectiveKeys, locale);
            for (int page = 0; page < DysonGuidePages.PAGE_COUNT; page++) {
                assertFalse(language.get(DysonGuidePages.titleKey(page)).getAsString().isBlank());
                assertFalse(language.get(DysonGuidePages.bodyKey(page)).getAsString().isBlank());
            }
        }
    }

    @Test
    void installedLanguagesKeepExistingChapterOrderBeforeLightningHelp() throws IOException {
        String[][] chapters = {
                {"zh_cn", "先看这里", "矿产中心", "看懂大数字", "捕捉和处理生物", "特殊命中与奖励", "资源不在列表中", "常见问题", "更新旧存档", "批量合成步骤", "设置 AE 输出", "开始自动化前", "气态巨行星与闪电"},
                {"en_us", "Start Here", "Mining Hub", "Reading Large Numbers", "Capture and Process Life", "Special Hits and Rewards", "A Resource Is Missing", "Common Problems", "Updating an Old World", "Batch Crafting Steps", "AE Output Settings", "Before Automation", "Gas Giants and Lightning"},
                {"ja_jp", "序章：ここから始める", "採掘中枢の使い方", "大数値の表示と単位", "Capture and Process Life", "Special Hits and Rewards", "A Resource Is Missing", "Common Problems", "Updating an Old World", "Batch Crafting Steps", "AE Output Settings", "Before Automation", "Gas Giants and Lightning"},
                {"tr_tr", "Önsöz: Buradan Başlayın", "Madencilik Merkezi Kullanımı", "Büyük Sayı Gösterimi ve Birimler", "Capture and Process Life", "Special Hits and Rewards", "A Resource Is Missing", "Common Problems", "Updating an Old World", "Batch Crafting Steps", "AE Output Settings", "Before Automation", "Gas Giants and Lightning"}
        };
        for (String[] localized : chapters) {
            JsonObject language = effectiveLanguage(localized[0]);
            assertEquals(DysonGuidePages.PAGE_COUNT + 1, localized.length);
            for (int page = 0; page < localized.length - 1; page++) {
                assertEquals(localized[page + 1],
                        language.get(DysonGuidePages.titleKey(page)).getAsString(),
                        localized[0] + " page " + page);
            }
            assertEquals(DysonGuidePages.LIGHTNING_ENERGY_PAGE_ID,
                    DysonGuidePages.pageId(DysonGuidePages.PAGE_COUNT - 1));
        }
    }

    @Test
    void largeNumberHelpAndSuffixTableShareTheVisibleChapter() throws IOException {
        JsonObject chinese = language("zh_cn");
        JsonObject english = language("en_us");
        assertTrue(DysonGuidePages.showsFluxSuffixTable(2));
        for (int page = 0; page < DysonGuidePages.PAGE_COUNT; page++) {
            if (page != 2) {
                assertFalse(DysonGuidePages.showsFluxSuffixTable(page));
            }
        }
        assertTrue(chinese.get(pageKey(DysonGuidePages.LARGE_NUMBERS_PAGE_ID, "title"))
                .getAsString().contains("大数字"));
        assertTrue(chinese.get(pageKey(DysonGuidePages.LARGE_NUMBERS_PAGE_ID, "body"))
                .getAsString().contains("1E(1E11)"));
        assertTrue(english.get(pageKey(DysonGuidePages.LARGE_NUMBERS_PAGE_ID, "body"))
                .getAsString().contains("1E(1E11)"));
    }

    @Test
    void retainedBiologyChapterExplainsCaptureAndProcessing() throws IOException {
        JsonObject chinese = language("zh_cn");
        JsonObject english = language("en_us");
        String chineseCapture = chinese.get(pageKey(
                DysonGuidePages.BIOLOGY_CAPTURE_PAGE_ID, "body")).getAsString();
        String englishCapture = english.get(pageKey(
                DysonGuidePages.BIOLOGY_CAPTURE_PAGE_ID, "body")).getAsString();
        assertTrue(chineseCapture.contains("刷怪蛋"));
        assertTrue(chineseCapture.contains("预测列表"));
        assertTrue(chineseCapture.contains("所选产物"));
        assertFalse(chineseCapture.contains("战利品表"));
        assertTrue(englishCapture.contains("spawn eggs"));
        assertTrue(englishCapture.contains("prediction list"));
        assertTrue(englishCapture.contains("selected product"));
        assertFalse(englishCapture.contains("loot table"));
    }

    @Test
    void cosmicHeartRewardsHaveTheirOwnPlayerFacingChapter() throws IOException {
        JsonObject chinese = language("zh_cn");
        JsonObject english = language("en_us");
        String chineseRewards = chinese.get(pageKey(
                DysonGuidePages.COSMIC_HEART_REWARDS_PAGE_ID, "body")).getAsString();
        String englishRewards = english.get(pageKey(
                DysonGuidePages.COSMIC_HEART_REWARDS_PAGE_ID, "body")).getAsString();
        assertFalse(chineseRewards.contains("矿产升级怎么计算"));
        assertFalse(chineseRewards.contains("独立章节"));
        assertFalse(englishRewards.contains("Mining Upgrade Rules"));
        assertFalse(englishRewards.contains("its own chapter"));
        for (String text : new String[]{"太阳帆包", "结构梁包", "统一结算", "不会自动应用",
                "寰宇大道基数", "星体产出", "反物质效果", "出现概率"}) {
            assertTrue(chineseRewards.contains(text), text);
        }
        for (String text : new String[]{"Solar Sail Packages", "Structure Beam Packages",
                "Settle All", "do not apply automatically", "Cosmic Path base",
                "stellar output", "antimatter", "appearance chance"}) {
            assertTrue(englishRewards.contains(text), text);
        }
    }

    @Test
    void lightningHelpExplainsPlanetResourcesAndSeparatesOrdinaryEnergyOutput() throws IOException {
        JsonObject chinese = language("zh_cn");
        JsonObject english = language("en_us");
        String bodyKey = pageKey(DysonGuidePages.LIGHTNING_ENERGY_PAGE_ID, "body");
        assertNotNull(chinese.get(bodyKey), bodyKey);
        assertNotNull(english.get(bodyKey), bodyKey);
        String chineseLightning = chinese.get(bodyKey).getAsString();
        String englishLightning = english.get(bodyKey).getAsString();
        for (String text : new String[]{"高压", "极高压", "每颗气态巨行星", "资源预览", "BigNumber",
                "原矿物品页", "有线或无线 ME 网络", "不要求驱动器紧贴", "戴森物品盘",
                "自身容量限制", "不在能源端口切换闪电模式", "FE/Flux 能量", "采矿时",
                "旧版共享闪电只结算一份"}) {
            assertTrue(chineseLightning.contains(text), text);
        }
        for (String text : new String[]{"High Voltage", "Extreme High Voltage", "All gas giants",
                "BigNumber", "item preview", "AE Output > Mined Items", "current wired or wireless ME network",
                "a drive need not touch the hub", "Dyson item cells", "finite capacity",
                "Ordinary FE/Flux energy", "without lightning mode switching", "spent only once"}) {
            assertTrue(englishLightning.contains(text), text);
        }
        for (String body : new String[]{chineseLightning, englishLightning}) {
            assertFalse(body.contains("ae2lt:"));
            assertFalse(body.contains("capability"));
            assertFalse(body.contains("不会出现在资源预览"));
            assertFalse(body.contains("does not appear in the resource preview"));
            assertFalse(body.contains("紧贴矿产中枢"));
            assertFalse(body.contains("against the Mining Hub"));
        }
        String chineseResourceHelp = chinese.get(pageKey(DysonGuidePages.RESOURCE_HELP_PAGE_ID, "body"))
                .getAsString();
        String englishResourceHelp = english.get(pageKey(DysonGuidePages.RESOURCE_HELP_PAGE_ID, "body"))
                .getAsString();
        for (String text : new String[]{"气态巨行星", "物品列表", "高压", "极高压", "闪电章节"}) {
            assertTrue(chineseResourceHelp.contains(text), text);
        }
        for (String text : new String[]{"A gas giant's item list", "High Voltage", "Extreme High Voltage",
                "lightning chapter"}) {
            assertTrue(englishResourceHelp.contains(text), text);
        }
    }

    @Test
    void playerGuideUsesPlayerFacingResourceAndUpdateInstructions() throws IOException {
        JsonObject chinese = language("zh_cn");
        JsonObject english = language("en_us");
        String chineseResourceHelp = chinese.get(pageKey(
                DysonGuidePages.RESOURCE_HELP_PAGE_ID, "body")).getAsString();
        String englishResourceHelp = english.get(pageKey(
                DysonGuidePages.RESOURCE_HELP_PAGE_ID, "body")).getAsString();
        assertTrue(chineseResourceHelp.contains("资源预览"));
        assertTrue(chineseResourceHelp.contains("服务器管理员"));
        assertFalse(chineseResourceHelp.contains("流体标签"));
        assertFalse(chineseResourceHelp.contains("资源 ID"));
        assertTrue(englishResourceHelp.contains("resource preview"));
        assertFalse(englishResourceHelp.contains("fluid tags"));
        assertFalse(englishResourceHelp.contains("resource ID"));

        String chineseUpdate = chinese.get(pageKey(15, "body")).getAsString();
        String englishUpdate = english.get(pageKey(15, "body")).getAsString();
        assertFalse(chineseUpdate.contains("JAR"));
        assertFalse(chineseUpdate.contains("saves 文件夹"));
        assertFalse(englishUpdate.contains("JAR"));
        assertFalse(englishUpdate.contains("mods"));

        String chineseAutomation = chinese.get(pageKey(18, "body")).getAsString();
        String englishAutomation = english.get(pageKey(18, "body")).getAsString();
        assertFalse(chineseAutomation.contains("JAR"));
        assertFalse(chineseAutomation.contains("I/O"));
        assertFalse(englishAutomation.contains("JAR"));
        assertFalse(englishAutomation.contains("source code"));
    }

    @Test
    void playerGuideDoesNotContainPackAuthorConfigurationFields() throws IOException {
        for (String locale : new String[]{"zh_cn", "en_us"}) {
            JsonObject language = language(locale);
            for (int page = 0; page < DysonGuidePages.PAGE_COUNT; page++) {
                String body = language.get(DysonGuidePages.bodyKey(page)).getAsString().toLowerCase();
                assertFalse(body.contains(".toml"), locale + " page " + page);
                assertFalse(body.contains("oreoverrides"), locale + " page " + page);
                assertFalse(body.contains("fluidoverrides"), locale + " page " + page);
                assertFalse(body.contains("customplanets"), locale + " page " + page);
                assertFalse(body.contains("customstars"), locale + " page " + page);
                assertFalse(body.contains("fluidtags"), locale + " page " + page);
            }
        }
    }

    private static JsonObject effectiveLanguage(String locale) throws IOException {
        JsonObject language = language("en_us");
        for (var entry : language(locale).entrySet()) {
            language.add(entry.getKey(), entry.getValue());
        }
        return language;
    }

    private static JsonObject language(String locale) throws IOException {
        String path = "assets/dysoncubeproject/lang/" + locale + ".json";
        InputStream stream = DysonGuideContentTest.class.getClassLoader().getResourceAsStream(path);
        assertNotNull(stream, path);
        try (InputStream input = stream;
             InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static String pageKey(int page, String field) {
        return DysonGuidePages.PAGE_PREFIX + page + "." + field;
    }
}
