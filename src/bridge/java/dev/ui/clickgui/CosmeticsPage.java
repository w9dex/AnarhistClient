package dev.ui.clickgui;

import dev.ui.kit.GuiContext;
import dev.ui.kit.Icons;
import dev.ui.kit.Lang;
import dev.ui.kit.Particles;
import dev.ui.kit.Theme;
import dev.ui.kit.Animation;
import dev.ui.kit.Spring;
import dev.ui.kit.TextSwap;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.features.characters.cosmetic.Cosmetic;
import dev.features.characters.cosmetic.Cosmetics;
import dev.features.characters.CharacterPack;
import dev.features.characters.Characters;
import dev.lib.Color;
import dev.gfx.world.PlayerPreview;
import dev.gfx.canvas.Renderer2D;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class CosmeticsPage {
    private static final String CHARACTERS = "character";
    private static final String[] FILTERS = { "All", "Characters", "Capes", "Wings", "Body", "Pets", "Hats", "Rides" };
    private static final String[] FILTER_TYPES = { "", CHARACTERS, "cape", "wings", "bodywear", "pet", "hat", "mount" };
    private static final float PREVIEW_WIDTH = 214;
    private static final float GAP = 12;
    private static final float CHIP_HEIGHT = 22;
    private static final float CARD_HEIGHT = 112;
    private static final int COLUMNS = 3;
    private static final float LAYER_CHIP = 18;
    private static final float LAYER_GAP = 4;
    private static final float LAYER_TITLE = 16;

    private int filter;
    private final Animation[] filterHovers = new Animation[FILTERS.length];
    private final Animation[] filterPicked = new Animation[FILTERS.length];
    private final TextSwap wornText = new TextSwap();
    private final TextSwap hintText = new TextSwap();
    private final Spring wornPop = new Spring(0);
    private int lastWorn = -1;
    private final Spring filterSlide = new Spring(0);
    private final Spring filterWidth = new Spring(0);
    private final Map<String, Animation> cardHovers = new HashMap<>();
    private final Map<String, Animation> cardOn = new HashMap<>();
    private final Map<String, Spring> cardPops = new HashMap<>();
    private final Animation scroll = new Animation(0);
    private float scrollTarget;
    private float contentHeight;
    private float viewHeight;
    private float filterChange = 10;

    private float yaw = -22;
    private float yawSpeed;
    private boolean dragging;
    private float dragLastX;

    private float gridX, gridY, gridWidth;
    private float previewX, previewY, previewHeight;
    private final float[][] filterBounds = new float[FILTERS.length][4];
    private final Map<String, Animation> layerShown = new HashMap<>();
    private final Map<String, Animation> layerHovers = new HashMap<>();
    private final Map<String, Spring> layerPops = new HashMap<>();
    private final List<float[]> layerBounds = new ArrayList<>();
    private final List<String> layerNames = new ArrayList<>();
    private final List<float[]> pieceBounds = new ArrayList<>();
    private final List<String> pieceNames = new ArrayList<>();
    private final Map<String, Animation> layerFocus = new HashMap<>();
    private @org.jspecify.annotations.Nullable String layerCharacter;
    private @org.jspecify.annotations.Nullable String focusedLayer;

    CosmeticsPage() {
        for (int i = 0; i < FILTERS.length; i++) {
            filterHovers[i] = new Animation(0);
            filterPicked[i] = new Animation(i == 0 ? 1 : 0);
        }
    }

    private String query = "";
    private final Map<String, Animation> progressAnimations = new HashMap<>();

    private boolean charactersShown() {
        return CHARACTERS.equals(FILTER_TYPES[filter]);
    }

    private List<Characters.Entry> shownCharacters() {
        String[] words = query.isBlank() ? new String[0] : query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Characters.Entry> list = new ArrayList<>();
        for (Characters.Entry entry : Characters.entries()) {
            String text = (entry.name() + " " + entry.id() + " character " + Lang.tr("Character")).toLowerCase(Locale.ROOT);
            boolean match = true;
            for (String word : words) {
                if (!text.contains(word)) {
                    match = false;
                    break;
                }
            }
            if (match) list.add(entry);
        }
        return list;
    }

    private int shownCount() {
        return grid().size();
    }

    private List<Object> grid() {
        List<Cosmetic> all = Cosmetics.all();
        List<Characters.Entry> characters = Characters.entries();
        if (gridCache != null && gridFilter == filter && gridQuery.equals(query) && gridAll == all && gridCharacters == characters) return gridCache;
        List<Object> list = new ArrayList<>();
        if (!charactersShown()) list.addAll(shown());
        if (charactersShown() || FILTER_TYPES[filter].isEmpty()) list.addAll(shownCharacters());
        gridCache = list;
        gridFilter = filter;
        gridQuery = query;
        gridAll = all;
        gridCharacters = characters;
        return list;
    }

    private @org.jspecify.annotations.Nullable List<Object> gridCache;
    private int gridFilter = -1;
    private String gridQuery = "";
    private @org.jspecify.annotations.Nullable List<Cosmetic> gridAll;
    private @org.jspecify.annotations.Nullable List<Characters.Entry> gridCharacters;

    private List<Cosmetic> shown() {
        String type = FILTER_TYPES[filter];
        String[] words = query.isBlank() ? new String[0] : query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Cosmetic> list = new ArrayList<>();
        for (Cosmetic cosmetic : Cosmetics.all()) {
            if (!type.isEmpty() && !type.equals(cosmetic.type())) continue;
            String text = (cosmetic.name() + " " + cosmetic.type() + " " + typeName(cosmetic.type()) + " " + Lang.tr(typeName(cosmetic.type()))).toLowerCase(Locale.ROOT);
            boolean match = true;
            for (String word : words) {
                if (!text.contains(word)) {
                    match = false;
                    break;
                }
            }
            if (match) list.add(cosmetic);
        }
        return list;
    }

    String subtitle(String search) {
        int worn = Cosmetics.equippedCount();
        if (!search.isBlank()) {
            setQuery(search);
            int found = shownCount();
            return Lang.format("%d found · %d worn", found, worn);
        }
        if (charactersShown()) {
            int downloaded = Characters.downloaded().size();
            return Lang.format("%d characters · %d downloaded", Characters.entries().size(), downloaded);
        }
        return Lang.format("%d cosmetics · %d worn", Cosmetics.all().size(), worn);
    }

    private void setQuery(String search) {
        if (search.equals(query)) return;
        query = search;
        scrollTarget = 0;
        filterChange = 0;
    }

    void render(GuiContext context, float x, float top, float width, float bottom, float appear, String search) {
        setQuery(search);
        Renderer2D r = context.renderer;
        float eased = Animation.easeOutBack(appear);
        r.push();
        r.translate(0, (1 - eased) * 18);
        r.pushAlpha(Animation.clamp01(appear * 1.6f));

        previewX = x;
        previewY = top;
        previewHeight = bottom - top - 18;
        renderPreview(context, x, top, PREVIEW_WIDTH, previewHeight);

        float rightX = x + PREVIEW_WIDTH + GAP;
        float rightWidth = width - PREVIEW_WIDTH - GAP;
        renderFilters(context, rightX, top, rightWidth);

        gridX = rightX;
        gridY = top + CHIP_HEIGHT + 12;
        gridWidth = rightWidth;
        viewHeight = bottom - gridY;
        renderGrid(context, appear);

        r.popAlpha();
        r.pop();
    }

    private void renderPreview(GuiContext context, float x, float y, float width, float height) {
        Renderer2D r = context.renderer;
        r.rect(x, y, width, height, 10, Theme.CARD);

        if (dragging) {
            float dx = context.mouseX - dragLastX;
            dragLastX = context.mouseX;
            yaw += dx * 1.4f;
            yawSpeed = context.delta > 0 ? dx * 1.4f / context.delta : 0;
        } else {
            yawSpeed += (14 - yawSpeed) * Math.min(1, context.delta * 1.5f);
            yaw += yawSpeed * context.delta;
        }

        CharacterPack pack = Characters.worn();
        List<String> layers = layers(pack);
        if (focusedLayer != null && !layers.contains(focusedLayer)) focusedLayer = null;
        List<String> pieces = focusedPieces(pack);
        float layersHeight = layers.isEmpty() ? 0 : chipsHeight(layers.size(), width) + 8;
        if (!pieces.isEmpty()) layersHeight += chipsHeight(pieces.size(), width) + 6;
        int texWidth = Math.round(width);
        int texHeight = Math.round(height - 50 - layersHeight);
        float size = Math.min(texHeight / 3.1f, width / 1.9f);
        if (Cosmetics.wornMount() != null) size = Math.min(size, width / 2.5f);

        float floorY = y + 6 + texHeight / 2f + 0.9f * size;
        r.shadow(x + width / 2 - size * 0.45f, floorY - 3, size * 0.9f, 6, 3, 12, 0x66000000);
        PlayerPreview.request(texWidth, texHeight, size, yaw, 0);
        GpuTextureView view = PlayerPreview.view();
        if (view != null) {
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            r.texture(view, sampler, x, y + 6, texWidth, texHeight, 0, 1, 1, 0, 0, 0xFFFFFFFF);
        } else {
            String hint = Lang.tr("Join a world to see your player");
            r.centeredText(Theme.REGULAR, hint, x + width / 2, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, y + height / 2 - 20), Theme.DESCRIPTION_SIZE, Theme.MUTED);
        }

        float rowY = y + height - 40;
        layerBounds.clear();
        layerNames.clear();
        pieceBounds.clear();
        pieceNames.clear();
        layerCharacter = pack == null || layers.isEmpty() ? null : pack.id();
        if (layerCharacter != null) renderLayers(context, layerCharacter, layers, pieces, x, rowY - layersHeight, width);
        int count = Cosmetics.equippedCount();
        if (count != lastWorn) {
            if (lastWorn >= 0) {
                wornPop.kick(count > lastWorn ? 6 : -4);
                if (count < lastWorn) wornText.backwards();
            }
            lastWorn = count;
        }
        String worn = count == 0 ? Lang.tr("Nothing worn") : Lang.format("%d worn", count);
        float bump = context.spring(wornPop, 0, 520, 14);
        float wornY = rowY + 8;
        r.push();
        float wornScale = 1 + bump * 0.25f;
        r.translate(x + width / 2, wornY);
        r.scale(wornScale, wornScale);
        r.translate(-(x + width / 2), -wornY);
        wornText.draw(r, Theme.MEDIUM, worn, x + width / 2, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, wornY), Theme.LABEL_SIZE, Theme.TEXT, 0.5f, context.delta);
        r.pop();
        String hint = Lang.tr(dragging ? "Turning" : "Drag to turn");
        hintText.draw(r, Theme.REGULAR, hint, x + width / 2, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, rowY + 23), Theme.HINT_SIZE, Theme.MUTED, 0.5f, context.delta);
    }

    private static List<String> layers(@org.jspecify.annotations.Nullable CharacterPack pack) {
        if (pack == null || pack.pieces.size() < 2) return List.of();
        List<String> layers = new ArrayList<>();
        for (CharacterPack.Chunk chunk : pack.chunks) layers.add(chunk.texture());
        return layers;
    }

    private List<String> focusedPieces(@org.jspecify.annotations.Nullable CharacterPack pack) {
        if (pack == null || focusedLayer == null) return List.of();
        for (int c = 0; c < pack.chunks.size(); c++) {
            if (!pack.chunks.get(c).texture().equals(focusedLayer) || pack.piecesOf(c) < 2) continue;
            List<String> keys = new ArrayList<>();
            for (int i = pack.chunkPieces[c]; i < pack.chunkPieces[c + 1]; i++) keys.add(pack.pieces.get(i).key());
            return keys;
        }
        return List.of();
    }

    private static int chipsPerRow(float width) {
        return Math.max(1, (int) ((width - 20 + LAYER_GAP) / (LAYER_CHIP + LAYER_GAP)));
    }

    private static float chipsHeight(int count, float width) {
        int rows = (count + chipsPerRow(width) - 1) / chipsPerRow(width);
        return LAYER_TITLE + rows * (LAYER_CHIP + LAYER_GAP) - LAYER_GAP;
    }

    private void renderLayers(GuiContext context, String character, List<String> layers, List<String> pieces, float x, float y, float width) {
        Set<String> hidden = Cosmetics.hiddenLayers(character);
        int hiddenLayers = 0;
        for (String layer : layers) if (hidden.contains(layer)) hiddenLayers++;
        String title = hiddenLayers == 0 ? Lang.tr("Layers") : Lang.format("Layers · %d hidden", hiddenLayers);
        String tip = Lang.tr("Click to hide or show it and see its parts, right click to show only this layer");
        float bottom = renderChips(context, title, "Layer %d", tip, layers, hidden, x, y, width, layerBounds, layerNames);
        if (pieces.isEmpty()) return;
        String piecesTitle = Lang.format("Parts of layer %d", layers.indexOf(focusedLayer) + 1);
        String pieceTip = Lang.tr("Click to hide or show it, right click to show only this part");
        renderChips(context, piecesTitle, "Part %d", pieceTip, pieces, hidden, x, bottom + 6, width, pieceBounds, pieceNames);
    }

    private float renderChips(GuiContext context, String title, String name, String tip, List<String> keys, Set<String> hidden,
                              float x, float y, float width, List<float[]> bounds, List<String> names) {
        Renderer2D r = context.renderer;
        r.text(Theme.MEDIUM, title, x + 10, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, y + 5), Theme.HINT_SIZE, Theme.MUTED);
        int perRow = chipsPerRow(width);
        float rowWidth = Math.min(perRow, keys.size()) * (LAYER_CHIP + LAYER_GAP) - LAYER_GAP;
        float startX = x + (width - rowWidth) / 2;
        float bottom = y;
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            float chipX = startX + (i % perRow) * (LAYER_CHIP + LAYER_GAP);
            float chipY = y + LAYER_TITLE + (i / perRow) * (LAYER_CHIP + LAYER_GAP);
            bottom = chipY + LAYER_CHIP;
            bounds.add(new float[] { chipX, chipY, LAYER_CHIP, LAYER_CHIP });
            names.add(key);
            boolean hovered = context.isHovered(chipX, chipY, LAYER_CHIP, LAYER_CHIP);
            float hover = context.animate(layerHovers.computeIfAbsent(key, k -> new Animation(0)), hovered ? 1 : 0, 1.4f);
            float shown = context.animate(layerShown.computeIfAbsent(key, k -> new Animation(1)), hidden.contains(key) ? 0 : 1, 1.3f);
            float focus = context.animate(layerFocus.computeIfAbsent(key, k -> new Animation(0)), key.equals(focusedLayer) ? 1 : 0, 1.3f);
            float pop = context.spring(layerPops.computeIfAbsent(key, k -> new Spring(0)), 0, 520, 14);
            float scale = 1 + pop * 0.3f + hover * 0.08f;
            float centerX = chipX + LAYER_CHIP / 2;
            float centerY = chipY + LAYER_CHIP / 2;
            r.push();
            r.translate(centerX, centerY);
            r.scale(scale, scale);
            r.translate(-centerX, -centerY);
            int off = Color.multiplyAlpha(0x14FFFFFF, 1 + hover);
            r.rect(chipX, chipY, LAYER_CHIP, LAYER_CHIP, 5, Color.lerp(off, Color.multiplyAlpha(context.theme.accent, 0.85f), shown));
            if (focus > 0.01f) r.outline(chipX - 2, chipY - 2, LAYER_CHIP + 4, LAYER_CHIP + 4, 7, 1.2f, Color.multiplyAlpha(context.theme.accent, focus));
            int textColor = Color.lerp(Color.lerp(Theme.MUTED, Theme.LABEL, hover), Theme.TEXT, shown);
            r.centeredText(Theme.MEDIUM, Integer.toString(i + 1), centerX, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, centerY), Theme.HINT_SIZE, textColor);
            if (shown < 0.99f) {
                float slash = (1 - shown) * (LAYER_CHIP - 8);
                r.line(chipX + 4, chipY + 4, chipX + 4 + slash, chipY + 4 + slash, 1.5f, Color.multiplyAlpha(Theme.MUTED, 1 - shown));
            }
            r.pop();
            if (hovered) context.tooltip(Lang.format(name, i + 1), tip);
        }
        return bottom;
    }

    private boolean clickLayer(float mx, float my, int button) {
        String character = layerCharacter;
        if (character == null) return false;
        int layer = hit(layerBounds, mx, my);
        if (layer >= 0) {
            focusedLayer = layerNames.get(layer);
            toggle(character, focusedLayer, layerNames, button);
            return true;
        }
        int piece = hit(pieceBounds, mx, my);
        if (piece < 0) return false;
        toggle(character, pieceNames.get(piece), pieceNames, button);
        return true;
    }

    private static int hit(List<float[]> bounds, float mx, float my) {
        for (int i = 0; i < bounds.size(); i++) {
            float[] b = bounds.get(i);
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) return i;
        }
        return -1;
    }

    private void toggle(String character, String key, List<String> group, int button) {
        Set<String> hidden = new HashSet<>(Cosmetics.hiddenLayers(character));
        if (button == 1) {
            Set<String> others = new HashSet<>(group);
            others.remove(key);
            if (!hidden.contains(key) && hidden.containsAll(others)) hidden.removeAll(others);
            else {
                hidden.addAll(others);
                hidden.remove(key);
            }
        } else if (!hidden.remove(key)) {
            hidden.add(key);
        }
        Cosmetics.setHiddenLayers(character, hidden);
        layerPops.computeIfAbsent(key, k -> new Spring(0)).kick(button == 1 ? 10 : 6);
    }

    private void renderFilters(GuiContext context, float x, float y, float width) {
        Renderer2D r = context.renderer;
        float chipX = x;
        float targetX = 0;
        float targetWidth = 0;
        float labels = 0;
        for (String filterName : FILTERS) labels += Theme.MEDIUM.width(Lang.tr(filterName), Theme.LABEL_SIZE);
        float padding = Math.clamp((width - labels - 6 * (FILTERS.length - 1)) / FILTERS.length, 8, 20);
        for (int i = 0; i < FILTERS.length; i++) {
            float chipWidth = Theme.MEDIUM.width(Lang.tr(FILTERS[i]), Theme.LABEL_SIZE) + padding;
            filterBounds[i] = new float[] { chipX, y, chipWidth, CHIP_HEIGHT };
            if (i == filter) {
                targetX = chipX;
                targetWidth = chipWidth;
            }
            chipX += chipWidth + 6;
        }
        if (filterWidth.get() == 0) {
            filterSlide.set(targetX);
            filterWidth.set(targetWidth);
        }
        float slideX = context.spring(filterSlide, targetX, 260, 22);
        float slideWidth = context.spring(filterWidth, targetWidth, 260, 22);
        r.rect(slideX, y, slideWidth, CHIP_HEIGHT, CHIP_HEIGHT / 2, Color.multiplyAlpha(context.theme.accent, 0.22f));

        for (int i = 0; i < FILTERS.length; i++) {
            float[] b = filterBounds[i];
            boolean hovered = context.isHovered(b[0], b[1], b[2], b[3]);
            float hover = context.animate(filterHovers[i], hovered ? 1 : 0, 1.3f);
            float picked = context.animate(filterPicked[i], i == filter ? 1 : 0, 1.3f);
            if (hover * (1 - picked) > 0.01f) r.rect(b[0], b[1], b[2], b[3], CHIP_HEIGHT / 2, Color.multiplyAlpha(0x10FFFFFF, hover * (1 - picked)));
            int color = Color.lerp(Color.lerp(Theme.MUTED, Theme.LABEL, hover), Theme.TEXT, picked);
            r.text(Theme.MEDIUM, Lang.tr(FILTERS[i]), b[0] + 10, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + CHIP_HEIGHT / 2), Theme.LABEL_SIZE, color);
        }
    }

    private void renderGrid(GuiContext context, float appear) {
        Renderer2D r = context.renderer;
        boolean characters = charactersShown();
        List<Object> items = grid();
        int count = items.size();
        float cardWidth = (gridWidth - (COLUMNS - 1) * 8) / COLUMNS;
        int rows = (count + COLUMNS - 1) / COLUMNS;
        contentHeight = rows * CARD_HEIGHT + Math.max(0, rows - 1) * 8 + 16;
        scrollTarget = Math.clamp(scrollTarget, 0, Math.max(0, contentHeight - viewHeight));
        float scrolled = context.animate(scroll, scrollTarget, 1.1f);
        filterChange += context.delta;

        boolean hoverAllowed = context.hoverAllowed;
        context.hoverAllowed = hoverAllowed && context.mouseY >= gridY && context.mouseY < gridY + viewHeight;
        r.pushClip(gridX - 4, gridY - 4, gridWidth + 8, viewHeight + 4);
        for (int i = 0; i < count; i++) {
            float cardX = gridX + (i % COLUMNS) * (cardWidth + 8);
            float cardY = gridY + (i / COLUMNS) * (CARD_HEIGHT + 8) - scrolled;
            if (cardY > gridY + viewHeight || cardY + CARD_HEIGHT < gridY) continue;
            float cardAppear = Animation.stagger(Math.min(appear, filterChange * 1.4f), Math.min(i, 12) * 0.03f, 0.45f);
            if (items.get(i) instanceof Characters.Entry entry) renderCharacterCard(context, entry, cardX, cardY, cardWidth, cardAppear);
            else renderCard(context, (Cosmetic) items.get(i), cardX, cardY, cardWidth, cardAppear);
        }
        r.popClip();
        context.hoverAllowed = hoverAllowed;

        if (count == 0) {
            float fade = Animation.clamp01(filterChange * 3);
            r.pushAlpha(fade);
            float cx = gridX + gridWidth / 2;
            float cy = gridY + viewHeight * 0.36f + (1 - fade) * 6;
            String title = Lang.tr("Nothing found");
            String hint = query.isBlank() ? Lang.tr("No cosmetics of this kind") : Lang.format("No cosmetic matches \"%s\"", query.trim());
            if (characters && query.isBlank()) {
                Characters.ListState state = Characters.listState();
                title = Lang.tr(state == Characters.ListState.OFFLINE ? "No connection" : "Loading characters");
                hint = Lang.tr(state == Characters.ListState.OFFLINE ? "The character server can not be reached, click to try again" : "Getting the list from the server");
            }
            r.centeredText(Theme.MEDIUM, title, cx, Theme.textY(Theme.MEDIUM, Theme.NAME_SIZE, cy), Theme.NAME_SIZE, Theme.LABEL);
            r.centeredText(Theme.REGULAR, Theme.REGULAR.trim(hint, Theme.DESCRIPTION_SIZE, gridWidth - 16), cx, Theme.textY(Theme.REGULAR, Theme.DESCRIPTION_SIZE, cy + 16), Theme.DESCRIPTION_SIZE, Theme.MUTED);
            r.popAlpha();
        }

        float overflow = contentHeight - viewHeight;
        if (overflow > 1) {
            float trackHeight = viewHeight - 10;
            float thumbHeight = Math.max(24, trackHeight * viewHeight / contentHeight);
            float thumbY = gridY + (trackHeight - thumbHeight) * (scrolled / overflow);
            r.rect(gridX + gridWidth + 5, thumbY, 2.5f, thumbHeight, 1.25f, 0x33FFFFFF);
        }
    }

    private void renderCard(GuiContext context, Cosmetic cosmetic, float x, float y, float width, float appear) {
        Renderer2D r = context.renderer;
        boolean hovered = context.isHovered(x, y, width, CARD_HEIGHT);
        boolean worn = Cosmetics.isEquipped(cosmetic);
        float hover = context.animate(cardHovers.computeIfAbsent(cosmetic.id(), k -> new Animation(0)), hovered ? 1 : 0, 1.3f);
        float on = context.animate(cardOn.computeIfAbsent(cosmetic.id(), k -> new Animation(worn ? 1 : 0)), worn ? 1 : 0, 1.2f);
        float pop = context.spring(cardPops.computeIfAbsent(cosmetic.id(), k -> new Spring(0)), 0, 420, 14);
        float[] chip = Cosmetics.isCompanion(cosmetic) ? placeChip(x, y, width) : null;
        boolean overChip = chip != null && context.isHovered(chip[0], chip[1], chip[2], chip[3]);
        if (overChip) {
            context.tooltip(Lang.tr(Cosmetics.petOnShoulder() ? "On the shoulder" : "Walks behind"),
                Lang.tr("Click to switch: walks after you on the ground like the Claude module, or sits on the shoulder"));
        } else if (hovered) {
            context.tooltip(cosmetic.name(), Lang.tr(worn ? "Click to take it off" : "Click to put it on"));
        }

        float eased = Animation.easeOutBack(appear);
        r.push();
        float scale = (0.94f + 0.06f * eased) * (1 + pop * 0.04f) * (1 + hover * 0.015f);
        r.translate(x + width / 2, y + CARD_HEIGHT / 2 + (1 - eased) * 10);
        r.scale(scale, scale);
        r.translate(-(x + width / 2), -(y + CARD_HEIGHT / 2));
        r.pushAlpha(Animation.clamp01(appear * 1.8f));

        int accent = context.theme.accent;
        r.rect(x, y, width, CARD_HEIGHT, 10, Color.lerp(Theme.CARD, 0x12FFFFFF, hover));

        float picX = x + 8;
        float picY = y + 8;
        float picWidth = width - 16;
        float picHeight = 64;
        r.rect(picX, picY, picWidth, picHeight, 7, 0x0DFFFFFF);
        renderPicture(r, cosmetic, picX, picY, picWidth, picHeight);

        String name = Theme.MEDIUM.trim(cosmetic.name(), Theme.LABEL_SIZE, width - 16);
        r.text(Theme.MEDIUM, name, x + 8, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + 84), Theme.LABEL_SIZE, Theme.TEXT);
        r.text(Theme.REGULAR, Lang.tr(typeName(cosmetic.type())), x + 8, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, y + 99), Theme.HINT_SIZE, Theme.MUTED);

        if (chip != null) {
            String label = chipLabel();
            float chipHover = overChip ? 1 : 0;
            r.rect(chip[0], chip[1], chip[2], chip[3], chip[3] / 2, Color.lerp(0x14FFFFFF, Color.multiplyAlpha(accent, 0.35f), Math.max(on * 0.6f, chipHover)));
            r.text(Theme.MEDIUM, label, chip[0] + 7, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, chip[1] + chip[3] / 2), Theme.HINT_SIZE,
                Color.lerp(Theme.MUTED, Theme.TEXT, Math.max(on, chipHover)));
        }

        float badgeX = x + width - 15;
        float badgeY = y + 98;
        r.circle(badgeX, badgeY, 6.5f, Color.lerp(Color.multiplyAlpha(0x1AFFFFFF, 0.6f + hover * 0.4f), accent, on));
        if (on > 0.01f) Icons.check(r, badgeX, badgeY, 10, on, context.theme.onAccent());

        r.popAlpha();
        r.pop();
    }

    private static String chipLabel() {
        return Lang.tr(Cosmetics.petOnShoulder() ? "Shoulder" : "Behind");
    }

    private static float[] placeChip(float cardX, float cardY, float cardWidth) {
        float w = Theme.MEDIUM.width(chipLabel(), Theme.HINT_SIZE) + 14;
        float h = 14;
        return new float[] { cardX + cardWidth - 26 - w, cardY + 98 - h / 2, w, h };
    }

    private static void renderPicture(Renderer2D r, Cosmetic cosmetic, float x, float y, float width, float height) {
        if (cosmetic.remote()) {
            net.minecraft.resources.Identifier icon = cosmetic.iconTexture();
            float side = height - 4;
            if (icon != null) r.texture(icon, x + (width - side) / 2, y + 2, side, side, 0, 0, 1, 1, 0, 0xFFFFFFFF, true);
            else r.circle(x + width / 2, y + height / 2, 3, 0x33FFFFFF);
            return;
        }
        if (cosmetic.isCape()) {
            float u0, v0, u1, v1;
            if (cosmetic.frames() > 1) {
                u0 = 1 / 22f;
                u1 = 11 / 22f;
                v0 = 1 / 17f / cosmetic.frames();
                v1 = 17 / 17f / cosmetic.frames();
            } else {
                u0 = 1 / 64f;
                u1 = 11 / 64f;
                v0 = 1 / 32f;
                v1 = 17 / 32f;
            }
            float h = height - 8;
            float w = h * 10 / 16;
            r.texture(cosmetic.texture(), x + (width - w) / 2, y + 4, w, h, u0, v0, u1, v1, 2, 0xFFFFFFFF, false);
            return;
        }
        if (cosmetic.icon()) {
            float side = height - 4;
            r.texture(cosmetic.iconTexture(), x + (width - side) / 2, y + 2, side, side, 0, 0, 1, 1, 0, 0xFFFFFFFF, true);
            return;
        }
        float v1 = 1f / Math.max(1, cosmetic.frames());
        float side = height - 10;
        r.texture(cosmetic.texture(), x + (width - side) / 2, y + 5, side, side, 0, 0, 1, v1, 0, 0xFFFFFFFF, false);
    }

    private static String typeName(String type) {
        return switch (type) {
            case "cape" -> "Cape";
            case "wings" -> "Wings";
            case "bodywear" -> "Body";
            case "pet" -> "Pet";
            case "hat" -> "Hat";
            case "mount" -> "Ride";
            case CHARACTERS -> "Character";
            default -> type;
        };
    }

    private static String size(long bytes) {
        if (bytes <= 0) return "";
        return String.format(Locale.ROOT, "%.1f MB", Math.max(0.1, bytes / 1048576.0));
    }

    private static float[] characterChip(Characters.Entry entry, float cardX, float cardY, float cardWidth) {
        String label = Lang.tr(characterAction(entry));
        float w = Theme.MEDIUM.width(label, Theme.HINT_SIZE) + 14;
        float h = 14;
        return new float[] { cardX + cardWidth - 26 - w, cardY + 98 - h / 2, w, h };
    }

    private static String characterAction(Characters.Entry entry) {
        Characters.Download download = Characters.download(entry.id());
        if (download != null && download.error == null) return "Cancel";
        if (!Characters.isDownloaded(entry.id())) return "Download";
        if (Characters.hasUpdate(entry)) return "Update";
        return "Delete";
    }

    private void renderCharacterCard(GuiContext context, Characters.Entry entry, float x, float y, float width, float appear) {
        Renderer2D r = context.renderer;
        String key = "character:" + entry.id();
        boolean hovered = context.isHovered(x, y, width, CARD_HEIGHT);
        boolean downloaded = Characters.isDownloaded(entry.id());
        Characters.Download download = Characters.download(entry.id());
        boolean loading = download != null && download.error == null;
        boolean worn = entry.id().equals(Cosmetics.character());
        float hover = context.animate(cardHovers.computeIfAbsent(key, k -> new Animation(0)), hovered ? 1 : 0, 1.3f);
        float on = context.animate(cardOn.computeIfAbsent(key, k -> new Animation(worn ? 1 : 0)), worn ? 1 : 0, 1.2f);
        float pop = context.spring(cardPops.computeIfAbsent(key, k -> new Spring(0)), 0, 420, 14);
        float[] chip = characterChip(entry, x, y, width);
        boolean overChip = context.isHovered(chip[0], chip[1], chip[2], chip[3]);
        String action = characterAction(entry);
        if (overChip) {
            context.tooltip(Lang.tr(action), Lang.tr(switch (action) {
                case "Cancel" -> "Stop the download";
                case "Download" -> "Click to download and put it on";
                case "Update" -> "A newer version is on the server, download it again";
                default -> "Remove it from this computer, it can be downloaded again any time";
            }));
        } else if (hovered) {
            String hint = loading ? "Downloading, it is put on when done" : !downloaded ? "Click to download and put it on"
                : worn ? "Click to take it off" : "Click to put it on";
            context.tooltip(entry.name(), Lang.tr(hint));
        }

        float eased = Animation.easeOutBack(appear);
        r.push();
        float scale = (0.94f + 0.06f * eased) * (1 + pop * 0.04f) * (1 + hover * 0.015f);
        r.translate(x + width / 2, y + CARD_HEIGHT / 2 + (1 - eased) * 10);
        r.scale(scale, scale);
        r.translate(-(x + width / 2), -(y + CARD_HEIGHT / 2));
        r.pushAlpha(Animation.clamp01(appear * 1.8f));

        int accent = context.theme.accent;
        r.rect(x, y, width, CARD_HEIGHT, 10, Color.lerp(Theme.CARD, 0x12FFFFFF, hover));

        float picX = x + 8;
        float picY = y + 8;
        float picWidth = width - 16;
        float picHeight = 64;
        r.rect(picX, picY, picWidth, picHeight, 7, 0x0DFFFFFF);
        net.minecraft.resources.Identifier preview = Characters.preview(entry.id());
        if (preview != null) {
            float side = picHeight - 2;
            int tint = downloaded || loading ? 0xFFFFFFFF : 0xB0FFFFFF;
            r.texture(preview, picX + (picWidth - side) / 2, picY + 1, side, side, 0, 0, 1, 1, 0, tint, true);
        } else {
            float t = (System.nanoTime() % 1_000_000_000L) / 1e9f;
            Icons.arc(r, picX + picWidth / 2, picY + picHeight / 2, 7, t * 360, t * 360 + 260, 2, 0x55FFFFFF);
        }

        if (loading) {
            float target = download.progress();
            float shownProgress = context.animate(progressAnimations.computeIfAbsent(entry.id(), k -> new Animation(0)), target, 2.5f);
            r.rect(picX + 6, picY + picHeight - 8, picWidth - 12, 4, 2, 0x33000000);
            r.rect(picX + 6, picY + picHeight - 8, Math.max(4, (picWidth - 12) * shownProgress), 4, 2, accent);
        } else {
            progressAnimations.remove(entry.id());
        }

        String name = Theme.MEDIUM.trim(entry.name(), Theme.LABEL_SIZE, width - 16);
        r.text(Theme.MEDIUM, name, x + 8, Theme.textY(Theme.MEDIUM, Theme.LABEL_SIZE, y + 84), Theme.LABEL_SIZE, Theme.TEXT);
        String status;
        int statusColor = Theme.MUTED;
        if (loading) {
            status = Lang.format("Downloading %d%%", Math.round(download.progress() * 100));
            statusColor = Color.lerp(Theme.MUTED, accent, 0.7f);
        } else if (download != null && download.error != null) {
            status = Lang.tr("Download failed");
            statusColor = 0xFFE06C6C;
        } else if (downloaded) {
            status = Characters.hasUpdate(entry) ? Lang.tr("Update available") : Lang.tr("Downloaded");
        } else {
            status = size(entry.size());
        }
        float chipShown = Math.max(hover, downloaded && !loading ? 0 : 1);
        float statusWidth = (chipShown > 0.5f ? chip[0] - x - 12 : width - 34);
        r.text(Theme.REGULAR, Theme.REGULAR.trim(status, Theme.HINT_SIZE, statusWidth), x + 8, Theme.textY(Theme.REGULAR, Theme.HINT_SIZE, y + 99), Theme.HINT_SIZE, statusColor);

        if (chipShown > 0.01f) {
            float chipHover = overChip ? 1 : 0;
            boolean danger = action.equals("Delete") || action.equals("Cancel");
            int base = danger ? Color.multiplyAlpha(0xFFE06C6C, 0.25f + 0.35f * chipHover) : Color.lerp(0x14FFFFFF, Color.multiplyAlpha(accent, 0.45f), Math.max(0.3f, chipHover));
            r.pushAlpha(chipShown);
            r.rect(chip[0], chip[1], chip[2], chip[3], chip[3] / 2, base);
            r.text(Theme.MEDIUM, Lang.tr(action), chip[0] + 7, Theme.textY(Theme.MEDIUM, Theme.HINT_SIZE, chip[1] + chip[3] / 2), Theme.HINT_SIZE,
                Color.lerp(Theme.LABEL, Theme.TEXT, chipHover));
            r.popAlpha();
        }

        float badgeX = x + width - 15;
        float badgeY = y + 98;
        if (loading) {
            float t = (System.nanoTime() % 1_000_000_000L) / 1e9f;
            Icons.arc(r, badgeX, badgeY, 5, t * 360, t * 360 + 250, 1.6f, accent);
        } else if (!downloaded) {
            int color = Color.lerp(Theme.MUTED, Theme.TEXT, hover);
            r.line(badgeX, badgeY - 4.5f, badgeX, badgeY + 2, 1.4f, color);
            r.line(badgeX - 3, badgeY - 0.5f, badgeX, badgeY + 2.5f, 1.4f, color);
            r.line(badgeX + 3, badgeY - 0.5f, badgeX, badgeY + 2.5f, 1.4f, color);
            r.line(badgeX - 4, badgeY + 5, badgeX + 4, badgeY + 5, 1.4f, color);
        } else {
            r.circle(badgeX, badgeY, 6.5f, Color.lerp(Color.multiplyAlpha(0x1AFFFFFF, 0.6f + hover * 0.4f), accent, on));
            if (on > 0.01f) Icons.check(r, badgeX, badgeY, 10, on, context.theme.onAccent());
        }

        r.popAlpha();
        r.pop();
    }

    private boolean clickCharacter(GuiContext context, Characters.Entry entry, float cardX, float cardY, float cardWidth, float mx, float my) {
        String key = "character:" + entry.id();
        Spring pop = cardPops.computeIfAbsent(key, k -> new Spring(0));
        float[] chip = characterChip(entry, cardX, cardY, cardWidth);
        boolean onChip = mx >= chip[0] && mx < chip[0] + chip[2] && my >= chip[1] && my < chip[1] + chip[3];
        Characters.Download download = Characters.download(entry.id());
        boolean loading = download != null && download.error == null;
        if (onChip) {
            switch (characterAction(entry)) {
                case "Cancel" -> Characters.cancelDownload(entry.id());
                case "Download" -> Characters.toggleWear(entry);
                case "Update" -> Characters.startDownload(entry);
                default -> Characters.delete(entry.id());
            }
            pop.kick(6);
            return true;
        }
        if (loading) {
            pop.kick(4);
            return true;
        }
        boolean downloaded = Characters.isDownloaded(entry.id());
        boolean wear = !entry.id().equals(Cosmetics.character());
        Characters.toggleWear(entry);
        if (!downloaded) {
            pop.kick(8);
            return true;
        }
        pop.kick(10);
        if (wear && context.theme.particles) {
            context.particles.burst(cardX + cardWidth - 15, cardY + 98, 6, Particles.Kind.SPARKLE, context.theme.accent, 50);
        }
        return true;
    }

    float contentHeight() {
        return contentHeight;
    }

    boolean mouseClicked(GuiContext context, float mx, float my, int button) {
        for (int i = 0; i < FILTERS.length; i++) {
            float[] b = filterBounds[i];
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                if (filter != i) {
                    filter = i;
                    scrollTarget = 0;
                    filterChange = 0;
                }
                return true;
            }
        }

        if (clickLayer(mx, my, button)) return true;
        if (mx >= previewX && mx < previewX + PREVIEW_WIDTH && my >= previewY && my < previewY + previewHeight) {
            dragging = true;
            dragLastX = mx;
            yawSpeed = 0;
            return true;
        }

        if (my < gridY || my >= gridY + viewHeight) return false;
        List<Object> items = grid();
        if (items.isEmpty() && charactersShown()) {
            Characters.requestList(true);
            return true;
        }
        float cardWidth = (gridWidth - (COLUMNS - 1) * 8) / COLUMNS;
        float scrolled = scroll.get();
        for (int i = 0; i < items.size(); i++) {
            float cardX = gridX + (i % COLUMNS) * (cardWidth + 8);
            float cardY = gridY + (i / COLUMNS) * (CARD_HEIGHT + 8) - scrolled;
            if (mx >= cardX && mx < cardX + cardWidth && my >= cardY && my < cardY + CARD_HEIGHT) {
                if (items.get(i) instanceof Characters.Entry entry) return clickCharacter(context, entry, cardX, cardY, cardWidth, mx, my);
                Cosmetic cosmetic = (Cosmetic) items.get(i);
                if (Cosmetics.isCompanion(cosmetic)) {
                    float[] chip = placeChip(cardX, cardY, cardWidth);
                    if (mx >= chip[0] && mx < chip[0] + chip[2] && my >= chip[1] && my < chip[1] + chip[3]) {
                        Cosmetics.setPetOnShoulder(!Cosmetics.petOnShoulder());
                        if (!Cosmetics.isEquipped(cosmetic)) Cosmetics.toggle(cosmetic);
                        cardPops.computeIfAbsent(cosmetic.id(), k -> new Spring(0)).kick(6);
                        return true;
                    }
                }
                Cosmetics.toggle(cosmetic);
                Spring pop = cardPops.computeIfAbsent(cosmetic.id(), k -> new Spring(0));
                pop.kick(10);
                if (Cosmetics.isEquipped(cosmetic) && context.theme.particles) {
                    context.particles.burst(cardX + cardWidth - 15, cardY + 98, 6, Particles.Kind.SPARKLE, context.theme.accent, 50);
                }
                return true;
            }
        }
        return false;
    }

    void mouseReleased() {
        dragging = false;
    }

    boolean mouseScrolled(float mx, float my, double amount) {
        if (mx < gridX) return false;
        scrollTarget -= (float) amount * 36;
        return true;
    }
}
