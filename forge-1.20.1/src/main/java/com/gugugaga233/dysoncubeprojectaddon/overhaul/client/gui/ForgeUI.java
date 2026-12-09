package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * Forge 1.20.1 backend for the addon's LDLib2 page trees. Only the layout and
 * widgets used by these pages live here; this does not impersonate LDLib2 or
 * expose a replacement library to other mods.
 */
public final class ForgeUI {
    private ForgeUI() { }

    public enum FlexDirection { ROW, COLUMN }
    public enum Horizontal { LEFT, CENTER, RIGHT }
    public enum Vertical { TOP, CENTER, BOTTOM }
    public enum TextWrap { WRAP }
    public enum ScrollDisplay { ALWAYS, NEVER }
    public enum ScrollerMode { VERTICAL }

    public interface Texture {
        void draw(GuiGraphics graphics, int x, int y, int width, int height);
    }

    public static final class RectTexture implements Texture {
        private final int fill;
        private int stroke;
        private int border;
        private RectTexture(int fill) { this.fill = fill; }
        public static RectTexture of(int fill) { return new RectTexture(fill); }
        public RectTexture setStroke(int stroke) { this.stroke = stroke; return this; }
        public RectTexture setBorderColor(int color) { border = color; return this; }
        @Override
        public void draw(GuiGraphics g, int x, int y, int w, int h) {
            g.fill(x, y, x + w, y + h, fill);
            if (stroke > 0) {
                g.fill(x, y, x + w, y + stroke, border);
                g.fill(x, y + h - stroke, x + w, y + h, border);
                g.fill(x, y, x + stroke, y + h, border);
                g.fill(x + w - stroke, y, x + w, y + h, border);
            }
        }
    }

    public static final class SpriteTexture implements Texture {
        private final ResourceLocation texture;
        private SpriteTexture(ResourceLocation texture) { this.texture = texture; }
        public static SpriteTexture of(ResourceLocation texture) { return new SpriteTexture(texture); }
        @Override
        public void draw(GuiGraphics g, int x, int y, int w, int h) {
            g.blit(texture, x, y, w, h, 0, 0, 128, 128, 128, 128);
        }
    }

    public static final class Layout {
        private float width = Float.NaN, height = Float.NaN;
        private float widthPercent = Float.NaN, heightPercent = Float.NaN;
        private float minWidth, minHeight, grow, shrink = 1;
        private float left, right, top, bottom, marginLeft, marginTop, gap;
        private FlexDirection direction = FlexDirection.COLUMN;
        public Layout width(float v) { width = v; widthPercent = Float.NaN; return this; }
        public Layout height(float v) { height = v; heightPercent = Float.NaN; return this; }
        public Layout widthPercent(float v) { widthPercent = v; width = Float.NaN; return this; }
        public Layout heightPercent(float v) { heightPercent = v; height = Float.NaN; return this; }
        public Layout heightAuto() { height = heightPercent = Float.NaN; return this; }
        public Layout minWidth(float v) { minWidth = v; return this; }
        public Layout minHeight(float v) { minHeight = v; return this; }
        public Layout flexGrow(float v) { grow = v; return this; }
        public Layout flexShrink(float v) { shrink = v; return this; }
        public Layout flexDirection(FlexDirection v) { direction = v; return this; }
        public Layout paddingAll(float v) { left = right = top = bottom = v; return this; }
        public Layout paddingHorizontal(float v) { left = right = v; return this; }
        public Layout paddingTop(float v) { top = v; return this; }
        public Layout paddingRight(float v) { right = v; return this; }
        public Layout marginLeft(float v) { marginLeft = v; return this; }
        public Layout marginTop(float v) { marginTop = v; return this; }
        public Layout gapRow(float v) { gap = v; return this; }
    }

    public static final class Style {
        private Texture background;
        public Style backgroundTexture(Texture v) { background = v; return this; }
    }

    public static final class Transform {
        private float x, y, scale = 1;
        public Transform translate(float x, float y) { this.x = x; this.y = y; return this; }
        public Transform pivot(float x, float y) {
            if (x != 0 || y != 0) throw new IllegalArgumentException("Only the page origin pivot is used");
            return this;
        }
        public Transform scale(float v) { scale = v; return this; }
    }

    public static class UIElement {
        protected final Layout layout = new Layout();
        protected final Style style = new Style();
        protected final Transform transform = new Transform();
        protected final List<UIElement> children = new ArrayList<>();
        protected float x, y, width, height;
        public UIElement layout(Consumer<Layout> action) { action.accept(layout); return this; }
        public UIElement style(Consumer<Style> action) { action.accept(style); return this; }
        public UIElement transform(Consumer<Transform> action) { action.accept(transform); return this; }
        public void addChild(UIElement child) { children.add(child); }
        public void addChildren(UIElement... elements) { children.addAll(List.of(elements)); }
        public List<UIElement> children() { return List.copyOf(children); }
        public float getSizeHeight() { return height; }

        protected float naturalWidth() {
            float measured = 0;
            for (UIElement child : children) {
                float cw = Float.isNaN(child.layout.width) ? child.naturalWidth() : child.layout.width;
                measured = layout.direction == FlexDirection.ROW ? measured + cw : Math.max(measured, cw);
            }
            return Math.max(layout.minWidth, measured + layout.left + layout.right);
        }

        protected float naturalHeight(float availableWidth) {
            float contentWidth = Math.max(1, availableWidth - layout.left - layout.right);
            float measured = 0;
            int count = 0;
            float rowAutoWidths = 0, rowGrow = 0;
            if (layout.direction == FlexDirection.ROW) {
                for (UIElement child : children) {
                    rowGrow += child.layout.grow;
                    if (child.layout.grow <= 0) rowAutoWidths += child.resolveWidth(contentWidth);
                }
            }
            for (UIElement child : children) {
                float cw = layout.direction == FlexDirection.ROW && child.layout.grow > 0
                        ? Math.max(1, contentWidth - rowAutoWidths) * child.layout.grow / Math.max(1, rowGrow)
                        : child.resolveWidth(contentWidth);
                float ch = Float.isNaN(child.layout.height) ? child.naturalHeight(cw) : child.layout.height;
                ch = Math.max(ch, child.layout.minHeight) + child.layout.marginTop;
                measured = layout.direction == FlexDirection.ROW ? Math.max(measured, ch) : measured + ch;
                count++;
            }
            if (layout.direction == FlexDirection.COLUMN) measured += Math.max(0, count - 1) * layout.gap;
            return Math.max(layout.minHeight, measured + layout.top + layout.bottom);
        }

        private float resolveWidth(float availableWidth) {
            if (Float.isFinite(layout.width)) return Math.max(layout.minWidth, layout.width);
            if (Float.isFinite(layout.widthPercent)) return Math.max(layout.minWidth, availableWidth * layout.widthPercent / 100);
            return Math.max(layout.minWidth, availableWidth);
        }

        protected void arrange(float x, float y, float w, float h) {
            this.x = x + transform.x;
            this.y = y + transform.y;
            width = Math.max(0, w * transform.scale);
            height = Math.max(0, h * transform.scale);
            arrangeChildren(this.x + layout.left, this.y + layout.top,
                    Math.max(0, width - layout.left - layout.right),
                    Math.max(0, height - layout.top - layout.bottom));
        }

        protected void arrangeChildren(float cx, float cy, float cw, float ch) {
            boolean row = layout.direction == FlexDirection.ROW;
            float available = row ? cw : ch;
            float[] sizes = new float[children.size()];
            float total = Math.max(0, children.size() - 1) * layout.gap, grow = 0;
            for (int i = 0; i < children.size(); i++) {
                UIElement c = children.get(i);
                float main = row ? c.layout.width : c.layout.height;
                float percent = row ? c.layout.widthPercent : c.layout.heightPercent;
                float min = row ? c.layout.minWidth : c.layout.minHeight;
                float margin = row ? c.layout.marginLeft : c.layout.marginTop;
                if (Float.isFinite(main)) sizes[i] = Math.max(min, main);
                else if (Float.isFinite(percent)) sizes[i] = Math.max(min, available * percent / 100);
                else if (c.layout.grow > 0) sizes[i] = min;
                else sizes[i] = Math.max(min, row ? c.naturalWidth() : c.naturalHeight(c.resolveWidth(cw)));
                total += sizes[i] + margin;
                grow += c.layout.grow;
            }
            float extra = available - total;
            if (extra > 0 && grow > 0) {
                for (int i = 0; i < sizes.length; i++) sizes[i] += extra * children.get(i).layout.grow / grow;
            } else if (extra < 0) {
                // Shrink only to explicit minima. Iterate because a clamped child
                // must not leave the remaining flexible children outside the panel.
                float remaining = -extra;
                for (int pass = 0; pass < children.size() && remaining > 0.01F; pass++) {
                    float weight = 0;
                    for (int i = 0; i < sizes.length; i++) {
                        UIElement c = children.get(i);
                        if (sizes[i] > (row ? c.layout.minWidth : c.layout.minHeight) + 0.01F)
                            weight += c.layout.shrink * sizes[i];
                    }
                    if (weight <= 0) break;
                    float removed = 0;
                    for (int i = 0; i < sizes.length; i++) {
                        UIElement c = children.get(i);
                        float min = row ? c.layout.minWidth : c.layout.minHeight;
                        float delta = Math.min(sizes[i] - min, remaining * c.layout.shrink * sizes[i] / weight);
                        delta = Math.max(0, delta);
                        sizes[i] -= delta;
                        removed += delta;
                    }
                    remaining -= removed;
                }
            }
            float position = row ? cx : cy;
            for (int i = 0; i < children.size(); i++) {
                UIElement c = children.get(i);
                position += row ? c.layout.marginLeft : c.layout.marginTop;
                float cross = row
                        ? Float.isFinite(c.layout.height) ? c.layout.height
                        : Float.isFinite(c.layout.heightPercent) ? ch * c.layout.heightPercent / 100 : ch
                        : c.resolveWidth(cw);
                if (row) c.arrange(position, cy + c.layout.marginTop, sizes[i], Math.max(c.layout.minHeight, cross));
                else c.arrange(cx + c.layout.marginLeft, position, cross, sizes[i]);
                position += sizes[i] + layout.gap;
            }
        }

        public boolean isMouseOver(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }

        protected void render(GuiGraphics g, double mx, double my) {
            if (style.background != null) style.background.draw(g, Math.round(x), Math.round(y), Math.round(width), Math.round(height));
            for (UIElement c : children) c.render(g, mx, my);
        }

        protected boolean click(double mx, double my, int button) {
            for (int i = children.size() - 1; i >= 0; i--) if (children.get(i).click(mx, my, button)) return true;
            return false;
        }
        protected boolean wheel(double mx, double my, double amount) {
            for (UIElement c : children) if (c.wheel(mx, my, amount)) return true;
            return false;
        }
        protected boolean drag(double mx, double my, int button) {
            for (UIElement c : children) if (c.drag(mx, my, button)) return true;
            return false;
        }
        protected void release() { children.forEach(UIElement::release); }
    }

    public static final class TextStyle {
        private int color = DCPUiTheme.TEXT;
        private float fontSize = 9;
        private float spacing;
        private Horizontal horizontal = Horizontal.LEFT;
        private Vertical vertical = Vertical.CENTER;
        public TextStyle textColor(int v) { color = v; return this; }
        public TextStyle fontSize(float v) { fontSize = v; return this; }
        public TextStyle textWrap(TextWrap v) { return this; }
        public TextStyle adaptiveHeight(boolean v) { return this; }
        public TextStyle lineSpacing(float v) { spacing = v; return this; }
        public TextStyle textAlignHorizontal(Horizontal v) { horizontal = v; return this; }
        public TextStyle textAlignVertical(Vertical v) { vertical = v; return this; }
    }

    public static class Label extends UIElement {
        protected Component text = Component.empty();
        protected final TextStyle textStyle = new TextStyle();
        public void setText(Component v) { text = v; }
        public Label textStyle(Consumer<TextStyle> v) { v.accept(textStyle); return this; }
        public Component getText() { return text; }
        private float fontScale() { return Math.max(1, textStyle.fontSize) / 9; }
        @Override
        protected float naturalWidth() {
            return Math.max(layout.minWidth, Minecraft.getInstance().font.width(text) * fontScale() + layout.left + layout.right);
        }
        @Override
        protected float naturalHeight(float w) {
            Font font = Minecraft.getInstance().font;
            float s = fontScale();
            int wrap = Math.max(1, Math.round((w - layout.left - layout.right) / s));
            int lines = Math.max(1, font.split(text, wrap).size());
            return Math.max(layout.minHeight, lines * (font.lineHeight * s + textStyle.spacing)
                    - textStyle.spacing + layout.top + layout.bottom);
        }
        @Override
        protected void render(GuiGraphics g, double mx, double my) {
            super.render(g, mx, my);
            Font font = Minecraft.getInstance().font;
            float s = fontScale();
            float cw = Math.max(1, width - layout.left - layout.right);
            List<FormattedCharSequence> lines = font.split(text, Math.max(1, Math.round(cw / s)));
            float lineHeight = font.lineHeight * s + textStyle.spacing;
            float th = lines.size() * lineHeight - textStyle.spacing;
            float contentHeight = Math.max(0, height - layout.top - layout.bottom);
            float ty = y + layout.top + switch (textStyle.vertical) {
                case TOP -> 0;
                case CENTER -> Math.max(0, (contentHeight - th) / 2);
                case BOTTOM -> Math.max(0, contentHeight - th);
            };
            g.enableScissor(Math.round(x), Math.round(y), Math.round(x + width), Math.round(y + height));
            for (FormattedCharSequence line : lines) {
                float tw = font.width(line) * s;
                float tx = x + layout.left + switch (textStyle.horizontal) {
                    case LEFT -> 0;
                    case CENTER -> Math.max(0, (cw - tw) / 2);
                    case RIGHT -> Math.max(0, cw - tw);
                };
                g.pose().pushPose();
                g.pose().translate(tx, ty, 0);
                g.pose().scale(s, s, 1);
                g.drawString(font, line, 0, 0, textStyle.color, false);
                g.pose().popPose();
                ty += lineHeight;
            }
            g.disableScissor();
        }
    }

    public static final class ButtonStyle {
        private Texture base, hover, pressed;
        public ButtonStyle baseTexture(Texture t) { base = t; return this; }
        public ButtonStyle hoverTexture(Texture t) { hover = t; return this; }
        public ButtonStyle pressedTexture(Texture t) { pressed = t; return this; }
    }

    public record ClickEvent(double x, double y, int button) { }

    public static final class Button extends Label {
        private final ButtonStyle buttonStyle = new ButtonStyle();
        private Consumer<ClickEvent> action = event -> { };
        private boolean active = true, pressed;
        public Button buttonStyle(Consumer<ButtonStyle> v) { v.accept(buttonStyle); return this; }
        public void setOnClick(Consumer<ClickEvent> v) { action = v; }
        public void setActive(boolean active) { this.active = active; }
        public boolean isActive() { return active; }
        @Override
        protected void render(GuiGraphics g, double mx, double my) {
            Texture texture = pressed && active ? buttonStyle.pressed
                    : active && isMouseOver(mx, my) ? buttonStyle.hover : buttonStyle.base;
            if (texture != null) texture.draw(g, Math.round(x), Math.round(y), Math.round(width), Math.round(height));
            super.render(g, mx, my);
        }
        @Override
        protected boolean click(double mx, double my, int button) {
            if (button != 0 || !active || !isMouseOver(mx, my)) return false;
            pressed = true;
            Minecraft client = Minecraft.getInstance();
            if (client != null) client.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F));
            action.accept(new ClickEvent(mx, my, button));
            return true;
        }
        @Override
        protected void release() { pressed = false; }
    }

    public static final class ScrollerStyle {
        private boolean visible = true;
        private float thumbMinimum = 18;
        public ScrollerStyle mode(ScrollerMode mode) { return this; }
        public ScrollerStyle verticalScrollDisplay(ScrollDisplay display) { visible = display == ScrollDisplay.ALWAYS; return this; }
        public ScrollerStyle horizontalScrollDisplay(ScrollDisplay display) { return this; }
        public ScrollerStyle adaptiveWidth(boolean v) { return this; }
        public ScrollerStyle adaptiveHeight(boolean v) { return this; }
        public ScrollerStyle scrollBarSize(float v) { thumbMinimum = v; return this; }
    }

    public static final class Scroller {
        private final Layout layout = new Layout();
        private final ScrollerStyle style = new ScrollerStyle();
        private final Button thumb = new Button();
        public Scroller layout(Consumer<Layout> v) { v.accept(layout); return this; }
        public Scroller scrollerStyle(Consumer<ScrollerStyle> v) { v.accept(style); return this; }
        public Scroller scrollBar(Consumer<Button> v) { v.accept(thumb); return this; }
    }

    public static final class ScrollerView extends UIElement {
        private final UIElement view = new UIElement();
        private final ScrollerStyle scrollerStyle = new ScrollerStyle();
        private final Scroller verticalScroller = new Scroller();
        private float scroll, maxScroll, viewHeight, trackWidth = 10, thumbHeight;
        private boolean dragging;
        private double dragStart;
        private float scrollStart;
        public ScrollerView scrollerStyle(Consumer<ScrollerStyle> v) { v.accept(scrollerStyle); return this; }
        public ScrollerView verticalScroller(Consumer<Scroller> v) { v.accept(verticalScroller); return this; }
        public ScrollerView viewContainer(Consumer<UIElement> v) { v.accept(view); return this; }
        public void addScrollViewChild(UIElement child) { view.addChild(child); }
        public float scroll() { return scroll; }
        public void setScroll(float value) { scroll = Math.max(0, Math.min(maxScroll, value)); }
        @Override
        protected float naturalHeight(float availableWidth) { return layout.minHeight; }
        @Override
        protected void arrange(float x, float y, float w, float h) {
            this.x = x; this.y = y; width = w; height = h;
            trackWidth = scrollerStyle.visible ? (Float.isFinite(verticalScroller.layout.width) ? verticalScroller.layout.width : 10) : 0;
            viewHeight = Math.max(h, view.naturalHeight(Math.max(1, w - trackWidth)));
            maxScroll = Math.max(0, viewHeight - h);
            setScroll(scroll);
            thumbHeight = Math.min(h, Math.max(verticalScroller.style.thumbMinimum, h * h / Math.max(1, viewHeight)));
            arrangeView();
        }
        private void arrangeView() {
            view.arrange(x, y - scroll, Math.max(1, width - trackWidth), viewHeight);
            verticalScroller.thumb.arrange(x + width - trackWidth,
                    y + (maxScroll > 0 ? scroll / maxScroll * (height - thumbHeight) : 0),
                    trackWidth, thumbHeight);
        }
        @Override
        protected void render(GuiGraphics g, double mx, double my) {
            g.enableScissor(Math.round(x), Math.round(y), Math.round(x + width - trackWidth), Math.round(y + height));
            view.render(g, mx, my);
            g.disableScissor();
            if (trackWidth > 0) {
                g.fill(Math.round(x + width - trackWidth), Math.round(y), Math.round(x + width), Math.round(y + height), DCPUiTheme.SURFACE);
                verticalScroller.thumb.render(g, mx, my);
            }
        }
        @Override
        protected boolean click(double mx, double my, int button) {
            if (!isMouseOver(mx, my)) return false;
            if (button == 0 && trackWidth > 0 && mx >= x + width - trackWidth) {
                if (!verticalScroller.thumb.isMouseOver(mx, my)) {
                    setScroll((float) ((my - y - thumbHeight / 2) / Math.max(1, height - thumbHeight) * maxScroll));
                    arrangeView();
                }
                dragging = true;
                dragStart = my;
                scrollStart = scroll;
                return true;
            }
            return view.click(mx, my, button);
        }
        @Override
        protected boolean wheel(double mx, double my, double amount) {
            if (!isMouseOver(mx, my)) return false;
            if (view.wheel(mx, my, amount)) return true;
            setScroll(scroll - (float) amount * 24);
            arrangeView();
            return true;
        }
        @Override
        protected boolean drag(double mx, double my, int button) {
            if (!dragging || button != 0) return view.drag(mx, my, button);
            setScroll(scrollStart + (float) (my - dragStart) / Math.max(1, height - thumbHeight) * maxScroll);
            arrangeView();
            return true;
        }
        @Override
        protected void release() { dragging = false; view.release(); }
    }

    public static final class ModularUI {
        private final UIElement canvas;
        private final int preferredWidth, preferredHeight;
        private final boolean fitViewport;
        private int width, height;
        public ModularUI(UIElement canvas, int width, int height, boolean fitViewport) {
            this.canvas = canvas; preferredWidth = width; preferredHeight = height; this.fitViewport = fitViewport;
        }
        public int getWidth() { return width; }
        public int getHeight() { return height; }
        public UIElement canvas() { return canvas; }
        public void arrange(int screenWidth, int screenHeight) {
            int margin = fitViewport ? 0 : 12;
            width = Math.max(1, Math.min(preferredWidth, screenWidth - margin));
            height = Math.max(1, Math.min(preferredHeight, screenHeight - margin));
            canvas.arrange((screenWidth - width) / 2F, (screenHeight - height) / 2F, width, height);
        }
        public void render(GuiGraphics g, double x, double y) { canvas.render(g, x, y); }
        public boolean click(double x, double y, int button) { return canvas.click(x, y, button); }
        public boolean wheel(double x, double y, double amount) { return canvas.wheel(x, y, amount); }
        public boolean drag(double x, double y, int button) { return canvas.drag(x, y, button); }
        public void release() { canvas.release(); }
    }
}
