package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.*;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.Button;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.ScrollerView;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.ForgeUI.UIElement;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ForgeUIInteractionTest {
    private static ScrollerView longPage() {
        ScrollerView scroller = new ScrollerView();
        scroller.viewContainer(view -> view.layout(l -> l.heightAuto()));
        for (int i = 0; i < 10; i++) {
            UIElement row = new UIElement();
            row.layout(l -> l.widthPercent(100).height(20).flexShrink(0));
            scroller.addScrollViewChild(row);
        }
        scroller.arrange(10, 10, 100, 100);
        return scroller;
    }

    @Test
    void wheelMovesOnlyTheHoveredViewportAndClampsBothEnds() {
        ScrollerView scroller = longPage();
        assertFalse(scroller.wheel(0, 0, -4));
        assertEquals(0, scroller.scroll());
        assertTrue(scroller.wheel(30, 30, -2));
        assertEquals(48, scroller.scroll());
        scroller.wheel(30, 30, -1000);
        assertEquals(100, scroller.scroll());
        scroller.wheel(30, 30, 1000);
        assertEquals(0, scroller.scroll());
    }

    @Test
    void draggingThumbReachesTheWholeContentRange() {
        ScrollerView scroller = longPage();
        assertTrue(scroller.click(105, 20, 0));
        assertTrue(scroller.drag(105, 45, 0));
        assertEquals(50, scroller.scroll());
        scroller.drag(105, 200, 0);
        assertEquals(100, scroller.scroll());
        scroller.release();
        assertFalse(scroller.drag(105, 10, 0));
    }

    @Test
    void clippedControlsCannotActUntilScrolledIntoView() {
        ScrollerView scroller = new ScrollerView();
        UIElement spacer = new UIElement();
        spacer.layout(l -> l.height(100).flexShrink(0));
        AtomicInteger clicks = new AtomicInteger();
        Button button = new Button();
        button.layout(l -> l.height(20).flexShrink(0));
        button.setOnClick(event -> clicks.incrementAndGet());
        scroller.addScrollViewChild(spacer);
        scroller.addScrollViewChild(button);
        scroller.arrange(10, 10, 100, 60);
        assertFalse(scroller.click(30, 120, 0));
        assertEquals(0, clicks.get());
        scroller.wheel(30, 30, -100);
        assertTrue(scroller.click(30, 60, 0));
        assertEquals(1, clicks.get());
        button.setActive(false);
        assertFalse(scroller.click(30, 60, 0));
        assertEquals(1, clicks.get());
    }

    @Test
    void resizingClampsScrollAndRepositionsTheViewport() {
        ScrollerView scroller = longPage();
        scroller.setScroll(100);
        scroller.arrange(40, 30, 160, 150);
        assertEquals(50, scroller.scroll());
        assertFalse(scroller.wheel(15, 15, -1));
        assertTrue(scroller.wheel(50, 40, 1));
        assertEquals(26, scroller.scroll());
    }
}
