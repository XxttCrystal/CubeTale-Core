package com.xxttcrystal.cube_tale_magic_lib.client.learning;

import static com.xxttcrystal.cube_tale_magic_lib.client.learning.LearningGui.*;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudyData;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyAccess;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyNetwork;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;

/**
 * Observatory: a scrollable directory opened from the left, a starfield viewport with spell nodes
 * and their parent links (drag to pan), a detail panel on the right with the selected spell's state, parents, study
 * conditions (once revealed) and the reveal cost with an "Observe" button. Parent names in the detail panel are links:
 * clicking one switches to the page holding that spell, selects it and centres it. Spells without a study entry are
 * listed on an extra "unsorted" page. No inventory.
 */
public class ObservatoryScreen extends Screen {
    static final int W = 320, H = 196, GRID = 28;
    // Viewport and panel bounds inside the screen.
    static final int VX0 = 8, VY0 = 22, VX1 = 186, VY1 = 188, PX0 = 192, PX1 = 312;
    private final StudyAccess access;
    private int left, top, page;
    private double panX, panY;
    @Nullable
    private ResourceLocation selected;
    private boolean dragging;
    private boolean directoryOpen, directoryDragging;
    private double directoryScroll;
    private static final int DIRECTORY_X0 = VX0 + 4, DIRECTORY_X1 = PX1 - 12;
    private static final int DIRECTORY_Y0 = VY0 + 4, DIRECTORY_Y1 = VY1 - 4;
    private static final int LEARNED_COLOUR = 0xFF7FE0A0, UNLEARNED_COLOUR = 0xFF92909C;
    /** Parent-name hit boxes laid out by the last detail render: x0, y0, x1, y1 and the parent spell. */
    private final List<ParentLink> parentLinks = new ArrayList<>();

    private record ParentLink(int x0, int y0, int x1, int y1, ResourceLocation spell) {}

    public ObservatoryScreen(BlockPos pos) {
        this(new StudyAccess.AtBlock(pos));
    }

    public ObservatoryScreen(InteractionHand hand) {
        this(new StudyAccess.Held(hand));
    }

    private ObservatoryScreen(StudyAccess access) {
        super(Component.translatable(access instanceof StudyAccess.Held
                ? "item.cube_tale_magic_lib.handheld_observatory" : "block.cube_tale_magic_lib.observatory"));
        this.access = access;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        dragging = directoryDragging = false;
    }

    @Override
    public void tick() {
        super.tick();
        if (access instanceof StudyAccess.Held held && (minecraft.player == null
                || !minecraft.player.getItemInHand(held.hand()).is(ModItems.HANDHELD_OBSERVATORY.get()))) onClose();
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ---------------------------------------------------------------- data

    /** Categories: data pages in order, then "unsorted" when some spell has no entry. */
    private List<ResourceLocation> pages() {
        List<ResourceLocation> list = new ArrayList<>(SpellStudy.client().pages().stream().map(SpellStudyData.Page::id).toList());
        if (!unsorted().isEmpty()) list.add(SpellStudyData.UNSORTED_PAGE);
        return list;
    }

    private List<ResourceLocation> unsorted() {
        var entries = SpellStudy.client().entries();
        return sortedSpells().stream().filter(id -> !entries.containsKey(id)).toList();
    }

    private Component pageTitle(ResourceLocation id) {
        if (id.equals(SpellStudyData.UNSORTED_PAGE)) return Component.translatable("spell_study_page.cube_tale_magic_lib.unsorted");
        return SpellStudy.client().pages().stream().filter(p -> p.id().equals(id)).findFirst()
                .map(p -> (Component) Component.translatable(p.title())).orElse(Component.literal(id.toString()));
    }

    /** A node on the current page: spell and its grid position. */
    record Node(ResourceLocation spell, int x, int y, @Nullable SpellStudyData.Entry entry) {}

    public List<Node> nodes() {
        return nodes(page);
    }

    private List<Node> nodes(int index) {
        var pages = pages();
        if (pages.isEmpty()) return List.of();
        return nodesOnPage(pages.get(Mth.clamp(index, 0, pages.size() - 1)));
    }

    private List<Node> nodesOnPage(ResourceLocation current) {
        if (current.equals(SpellStudyData.UNSORTED_PAGE)) {
            List<ResourceLocation> spells = unsorted();
            List<Node> nodes = new ArrayList<>();
            for (int i = 0; i < spells.size(); i++) nodes.add(new Node(spells.get(i), i % 5, i / 5, null));
            return nodes;
        }
        return SpellStudy.client().onPage(current).stream()
                .filter(p -> Spells.REGISTRY.containsKey(p.entry().spell()))
                .filter(p -> !p.entry().hidden() || SpellKnowledge.knows(minecraft.player, p.entry().spell()))
                .map(p -> new Node(p.entry().spell(), p.x(), p.y(), p.entry())).toList();
    }

    enum NodeState { LEARNED, AVAILABLE, LOCKED, UNKNOWN }

    private NodeState state(Node node) {
        if (SpellKnowledge.knows(minecraft.player, node.spell())) return NodeState.LEARNED;
        if (node.entry() == null) return NodeState.UNKNOWN;
        boolean parents = node.entry().parents().stream().allMatch(p -> SpellKnowledge.knows(minecraft.player, p));
        if (!parents) return NodeState.UNKNOWN;
        var progress = SpellStudy.clientProgress().get(node.spell());
        return progress != null && progress.requirementDone() ? NodeState.AVAILABLE : NodeState.LOCKED;
    }

    private int nodeX(Node n) { return (int) (left + VX0 + 26 + n.x() * (GRID * 2.0) + panX); }

    private int nodeY(Node n) { return (int) (top + VY0 + 26 + n.y() * (GRID * 2.0) + panY); }

    /** Keeps the original drag allowance while making every visible node's centre reachable on this page. */
    private void panTo(double x, double y) {
        double minX = -800, minY = -800, maxX = 200, maxY = 200;
        double centreX = (VX0 + VX1) / 2.0, centreY = (VY0 + VY1) / 2.0;
        for (Node node : nodes()) {
            double nodePanX = centreX - (VX0 + 26 + node.x() * (GRID * 2.0) + 12);
            double nodePanY = centreY - (VY0 + 26 + node.y() * (GRID * 2.0) + 12);
            minX = Math.min(minX, nodePanX);
            maxX = Math.max(maxX, nodePanX);
            minY = Math.min(minY, nodePanY);
            maxY = Math.max(maxY, nodePanY);
        }
        panX = Mth.clamp(x, minX, maxX);
        panY = Mth.clamp(y, minY, maxY);
    }

    /** Directory rows use the same placements and visibility rules as the star chart. */
    private record DirectoryRow(int page, @Nullable ResourceLocation spell, int y, int height) {}

    private List<DirectoryRow> directoryRows() {
        List<DirectoryRow> rows = new ArrayList<>();
        var pages = pages();
        int y = 0;
        for (int i = 0; i < pages.size(); i++) {
            rows.add(new DirectoryRow(i, null, y, 18));
            y += 18;
            for (Node node : nodesOnPage(pages.get(i))) {
                rows.add(new DirectoryRow(i, node.spell(), y, 20));
                y += 20;
            }
        }
        return rows;
    }

    private int directoryHeight(List<DirectoryRow> rows) {
        return rows.isEmpty() ? 0 : rows.getLast().y() + rows.getLast().height();
    }

    private double directoryMaxScroll(List<DirectoryRow> rows) {
        return Math.max(0, directoryHeight(rows) - (DIRECTORY_Y1 - DIRECTORY_Y0));
    }

    private int directoryThumbHeight(List<DirectoryRow> rows) {
        int height = DIRECTORY_Y1 - DIRECTORY_Y0;
        return Math.max(12, height * height / Math.max(height, directoryHeight(rows)));
    }

    private int directoryColour(ResourceLocation spell) {
        return SpellKnowledge.knows(minecraft.player, spell) ? LEARNED_COLOUR : UNLEARNED_COLOUR;
    }

    // ---------------------------------------------------------------- render

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        panel(g, left, top, W, H);
        button(g, left + 8, top + 5, left + 68, top + 18, directoryOpen);
        if (directoryOpen) {
            inset(g, left + VX0, top + VY0, left + PX1, top + VY1, INSET);
            return;
        }
        g.fill(left + VX0, top + VY0, left + VX1 + 1, top + VY1 + 1, O);
        inset(g, left + PX0, top + VY0, left + PX1, top + VY1, 0xFF0A0618);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        var pages = pages();
        clipped(g, Component.translatable(directoryOpen ? "spell.cube_tale_magic_lib.observatory.back_to_chart"
                : "spell.cube_tale_magic_lib.observatory.directory"), left + 12, top + 7, 52, TEXT);
        Component current = directoryOpen ? Component.translatable("spell.cube_tale_magic_lib.observatory.directory_title")
                : pages.isEmpty() ? Component.empty() : pageTitle(pages.get(Mth.clamp(page, 0, pages.size() - 1)));
        clipped(g, current, left + 76, top + 7, VX1 - 76, TEXT);
        clipped(g, title, left + PX0, top + 7, PX1 - PX0, ACCENT);
        if (directoryOpen) {
            parentLinks.clear();
            drawDirectory(g, mouseX, mouseY);
            return;
        }
        // Starfield viewport, nodes and links clipped to it.
        int vx0 = left + VX0 + 1, vy0 = top + VY0 + 1, vx1 = left + VX1, vy1 = top + VY1;
        StarfieldRenderer.draw(g, vx0, vy0, vx1, vy1, (float) panX, (float) panY);
        g.enableScissor(vx0, vy0, vx1, vy1);
        List<Node> nodes = nodes();
        for (Node node : nodes) {
            if (node.entry() == null) continue;
            for (ResourceLocation parent : node.entry().parents()) {
                nodes.stream().filter(n -> n.spell().equals(parent)).findFirst().ifPresent(p -> {
                    boolean learned = SpellKnowledge.knows(minecraft.player, parent) && SpellKnowledge.knows(minecraft.player, node.spell());
                    StarfieldRenderer.link(g, nodeX(p) + 12, nodeY(p) + 12, nodeX(node) + 12, nodeY(node) + 12,
                            learned ? 0xFFE8B838 : 0xFF6A4FD0);
                });
            }
        }
        for (Node node : nodes) drawNode(g, node, mouseX, mouseY);
        g.disableScissor();
        if (nodes.isEmpty()) g.drawCenteredString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.empty"),
                (vx0 + vx1) / 2, (vy0 + vy1) / 2, SOFT);
        g.drawString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.pan_hint"), vx0 + 3, vy1 - 10, SOFT, false);
        drawDetail(g, mouseX, mouseY);
    }

    private void clipped(GuiGraphics g, Component text, int x, int y, int width, int colour) {
        String label = text.getString();
        if (font.width(label) > width) label = font.plainSubstrByWidth(label, Math.max(0, width - font.width("…"))) + "…";
        g.drawString(font, label, x, y, colour, false);
    }

    private void drawDirectory(GuiGraphics g, int mouseX, int mouseY) {
        List<DirectoryRow> rows = directoryRows();
        directoryScroll = Mth.clamp(directoryScroll, 0, directoryMaxScroll(rows));
        var pages = pages();
        Component tooltip = null;
        g.enableScissor(left + DIRECTORY_X0, top + DIRECTORY_Y0, left + DIRECTORY_X1, top + DIRECTORY_Y1);
        for (DirectoryRow row : rows) {
            int x = left + DIRECTORY_X0, right = left + DIRECTORY_X1;
            int y = top + DIRECTORY_Y0 + row.y() - (int) directoryScroll;
            if (y + row.height() <= top + DIRECTORY_Y0 || y >= top + DIRECTORY_Y1) continue;
            boolean hover = inside(mouseX, mouseY, x, Math.max(y, top + DIRECTORY_Y0), right - 1,
                    Math.min(y + row.height() - 1, top + DIRECTORY_Y1 - 1));
            Component label;
            if (row.spell() == null) {
                g.fill(x, y, right, y + row.height() - 1, hover ? L : D);
                label = pageTitle(pages.get(row.page()));
                var nodes = nodes(row.page());
                long learned = nodes.stream().filter(n -> SpellKnowledge.knows(minecraft.player, n.spell())).count();
                String count = learned + " / " + nodes.size();
                int countX = right - 4 - font.width(count);
                clipped(g, label, x + 4, y + 4, countX - x - 10, ACCENT);
                g.drawString(font, count, countX, y + 4, TEXT, false);
            } else {
                if (hover) g.fill(x, y, right, y + row.height() - 1, M);
                Spell spell = Spells.REGISTRY.get(row.spell());
                label = spell.displayName();
                int colour = directoryColour(row.spell());
                Component status = Component.translatable(colour == LEARNED_COLOUR
                        ? "spell.cube_tale_magic_lib.study.learned_state" : "spell.cube_tale_magic_lib.observatory.unlearned");
                int statusX = right - 4 - font.width(status);
                SpellIcons.draw(g, spell, x + 5, y + 2, 16);
                clipped(g, label, x + 26, y + 5, statusX - x - 32, colour);
                g.drawString(font, status, statusX, y + 5, colour, false);
            }
            if (hover) tooltip = label;
        }
        g.disableScissor();
        if (rows.isEmpty()) g.drawCenteredString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.empty"),
                left + (VX0 + PX1) / 2, top + (VY0 + VY1) / 2, SOFT);
        double max = directoryMaxScroll(rows);
        if (max > 0) {
            int height = directoryThumbHeight(rows);
            int y = top + DIRECTORY_Y0 + (int) ((DIRECTORY_Y1 - DIRECTORY_Y0 - height) * directoryScroll / max);
            g.fill(left + PX1 - 7, top + DIRECTORY_Y0, left + PX1 - 3, top + DIRECTORY_Y1, O);
            g.fill(left + PX1 - 7, y, left + PX1 - 3, y + height, directoryDragging ? TEXT : ACCENT);
        }
        if (tooltip != null) g.renderTooltip(font, tooltip, mouseX, mouseY);
    }

    private void drawNode(GuiGraphics g, Node node, int mouseX, int mouseY) {
        int x = nodeX(node), y = nodeY(node);
        var spell = Spells.REGISTRY.get(node.spell());
        if (spell == null) return;
        NodeState state = state(node);
        int frame = switch (state) {
            case LEARNED -> 0xFFE8B838;
            case AVAILABLE -> 0xFFA690FF;
            case LOCKED -> 0xFF55555E;
            case UNKNOWN -> 0xFF2E2A40;
        };
        boolean sel = node.spell().equals(selected);
        if (sel) g.fill(x - 2, y - 2, x + 26, y + 26, 0xFF6FD0FF);
        g.fill(x, y, x + 24, y + 24, frame);
        g.fill(x + 1, y + 1, x + 23, y + 23, 0xFF0D0A22);
        if (state == NodeState.UNKNOWN) return;
        SpellIcons.draw(g, spell, x + 4, y + 4, 16);
        if (state == NodeState.LOCKED) g.fill(x + 1, y + 1, x + 23, y + 23, 0x90000000);
        g.fill(x + 20, y + 1, x + 23, y + 4, rarityColour(spell));
    }

    /**
     * "Requires: A、B" with every parent name drawn as a link (underlined, brighter on hover) that wraps as a whole
     * word. Returns the y below the last line and records the hit boxes for {@link #mouseClicked}.
     */
    private int drawParents(GuiGraphics g, List<ResourceLocation> parents, int x, int y, int width, int mouseX, int mouseY) {
        String template = Component.translatable("spell.cube_tale_magic_lib.observatory.parents", "\u0000").getString();
        int split = template.indexOf('\u0000');
        String prefix = split < 0 ? template : template.substring(0, split);
        String suffix = split < 0 ? "" : template.substring(split + 1);
        int cx = x, right = x + width;
        g.drawString(font, prefix, cx, y, TEXT, false);
        cx += font.width(prefix);
        for (int i = 0; i < parents.size(); i++) {
            ResourceLocation parent = parents.get(i);
            Spell spell = Spells.REGISTRY.get(parent);
            String name = spell == null ? parent.toString() : spell.displayName().getString();
            String tail = i < parents.size() - 1 ? "、" : suffix;
            int nameWidth = font.width(name);
            if (cx + nameWidth + font.width(tail) > right && cx > x) {
                cx = x;
                y += 10;
            }
            boolean reachable = locate(parent) != null;
            boolean hover = reachable && inside(mouseX, mouseY, cx, y - 1, cx + nameWidth, y + 9);
            int colour = !reachable ? SOFT : hover ? 0xFFFFFFFF : (spell == null ? TEXT : rarityColour(spell));
            g.drawString(font, name, cx, y, colour, false);
            if (reachable) {
                g.fill(cx, y + 9, cx + nameWidth, y + 10, hover ? 0xFFFFFFFF : (colour & 0x00FFFFFF) | 0x90000000);
                parentLinks.add(new ParentLink(cx, y - 1, cx + nameWidth, y + 10, parent));
            }
            cx += nameWidth;
            g.drawString(font, tail, cx, y, TEXT, false);
            cx += font.width(tail);
        }
        return y + 10;
    }

    /** Page index and node of {@code spell} as shown to this player, or null when it is on no visible page. */
    @Nullable
    private Located locate(ResourceLocation spell) {
        var pages = pages();
        for (int i = 0; i < pages.size(); i++) {
            for (Node node : nodes(i)) if (node.spell().equals(spell)) return new Located(i, node);
        }
        return null;
    }

    private record Located(int page, Node node) {}

    /** Switches to the page holding {@code spell}, selects it and pans it to the centre of the viewport. */
    public boolean jumpTo(ResourceLocation spell) {
        Located found = locate(spell);
        if (found == null) return false;
        show(found);
        return true;
    }

    private void show(Located found) {
        directoryOpen = directoryDragging = dragging = false;
        page = found.page();
        selected = found.node().spell();
        double centreX = (VX0 + VX1) / 2.0, centreY = (VY0 + VY1) / 2.0;
        panTo(centreX - (VX0 + 26 + found.node().x() * (GRID * 2.0) + 12),
                centreY - (VY0 + 26 + found.node().y() * (GRID * 2.0) + 12));
    }

    private void drawDetail(GuiGraphics g, int mouseX, int mouseY) {
        parentLinks.clear();
        int x = left + PX0 + 4, y = top + VY0 + 5, width = PX1 - PX0 - 8;
        Node node = nodes().stream().filter(n -> n.spell().equals(selected)).findFirst().orElse(null);
        if (node == null) {
            for (FormattedCharSequence line : font.split(Component.translatable("spell.cube_tale_magic_lib.observatory.pick"), width))
                g.drawString(font, line, x, (y += 10) - 10, SOFT, false);
            return;
        }
        var spell = Spells.REGISTRY.get(node.spell());
        NodeState state = state(node);
        Component name = state == NodeState.UNKNOWN ? Component.literal("???") : spell.displayName();
        g.drawString(font, name, x, y, rarityColour(spell), false);
        y += 12;
        String stateKey = "spell.cube_tale_magic_lib.observatory.state." + state.name().toLowerCase(java.util.Locale.ROOT);
        int stateColour = switch (state) {
            case LEARNED -> 0xFFE8B838;
            case AVAILABLE -> 0xFF7FE0A0;
            case LOCKED -> 0xFFE07070;
            case UNKNOWN -> SOFT;
        };
        g.drawString(font, Component.translatable(stateKey), x, y, stateColour, false);
        y += 14;
        if (node.entry() == null) {
            for (FormattedCharSequence line : font.split(Component.translatable("spell.cube_tale_magic_lib.observatory.no_entry"), width)) {
                g.drawString(font, line, x, y, SOFT, false);
                y += 10;
            }
            return;
        }
        SpellStudyData.Entry entry = node.entry();
        if (!entry.parents().isEmpty()) {
            y = drawParents(g, entry.parents(), x, y, width, mouseX, mouseY) + 4;
        }
        var progress = SpellStudy.clientProgress().get(node.spell());
        boolean visible = progress != null && progress.conditionsVisible();
        g.drawString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.conditions"), x, y, ACCENT, false);
        y += 11;
        if (entry.requirement().isEmpty()) {
            g.drawString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.no_condition"), x + 4, y, TEXT, false);
            y += 10;
        } else if (visible) {
            for (var criterion : progress.criteria()) {
                String key = "spell_study." + entry.spell().getNamespace() + "." + entry.spell().getPath() + ".criterion." + criterion.name();
                Component label = Component.translatableWithFallback(key, criterion.name());
                Component line = Component.literal(criterion.done() ? "✔ " : "· ").append(label);
                for (FormattedCharSequence part : font.split(line, width - 4)) {
                    g.drawString(font, part, x + 4, y, criterion.done() ? 0xFF7FE0A0 : TEXT, false);
                    y += 10;
                }
            }
        } else {
            g.drawString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.unknown_conditions"), x + 4, y, SOFT, false);
            y += 12;
            entry.revealCost().ifPresent(cost -> drawCost(g, cost, x, top + VY0 + 96));
            boolean hover = inside(mouseX, mouseY, left + PX0 + 4, top + VY1 - 18, left + PX1 - 4, top + VY1 - 4);
            button(g, left + PX0 + 4, top + VY1 - 18, left + PX1 - 4, top + VY1 - 4, hover);
            g.drawCenteredString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.observe"),
                    (left + PX0 + left + PX1) / 2, top + VY1 - 15, 0xFFFFFFFF);
        }
    }

    private void drawCost(GuiGraphics g, SpellStudyData.RevealCost cost, int x, int y) {
        g.drawString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.cost"), x, y, ACCENT, false);
        y += 12;
        for (var item : cost.items()) {
            g.renderItem(new net.minecraft.world.item.ItemStack(item.item()), x, y - 4);
            g.drawString(font, Component.literal("× " + item.count()), x + 18, y, TEXT, false);
            y += 16;
        }
        if (cost.experienceLevels() > 0) {
            g.drawString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.cost.experience", cost.experienceLevels()),
                    x, y, 0xFF7FE0A0, false);
            y += 11;
        }
        if (cost.mana() > 0)
            g.drawString(font, Component.translatable("spell.cube_tale_magic_lib.observatory.cost.mana", cost.mana()), x, y, 0xFF6FA8FF, false);
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (inside(mx, my, left + 8, top + 5, left + 68, top + 18)) {
            directoryOpen = !directoryOpen;
            directoryDragging = dragging = false;
            parentLinks.clear();
            return true;
        }
        if (directoryOpen) {
            List<DirectoryRow> rows = directoryRows();
            double max = directoryMaxScroll(rows);
            directoryScroll = Mth.clamp(directoryScroll, 0, max);
            if (max > 0 && inside(mx, my, left + PX1 - 9, top + DIRECTORY_Y0, left + PX1 - 1, top + DIRECTORY_Y1)) {
                int height = directoryThumbHeight(rows);
                double thumbY = top + DIRECTORY_Y0 + (DIRECTORY_Y1 - DIRECTORY_Y0 - height) * directoryScroll / max;
                if (my < thumbY || my >= thumbY + height)
                    directoryScroll = Mth.clamp((my - top - DIRECTORY_Y0 - height / 2.0)
                            * max / (DIRECTORY_Y1 - DIRECTORY_Y0 - height), 0, max);
                directoryDragging = true;
                return true;
            }
            if (inside(mx, my, left + DIRECTORY_X0, top + DIRECTORY_Y0, left + DIRECTORY_X1 - 1, top + DIRECTORY_Y1 - 1)) {
                int y = (int) (my - top - DIRECTORY_Y0) + (int) directoryScroll;
                for (DirectoryRow row : rows) {
                    if (y < row.y() || y >= row.y() + row.height()) continue;
                    if (row.spell() == null) {
                        page = row.page();
                        panX = panY = 0;
                        selected = null;
                        directoryOpen = false;
                    } else {
                        nodes(row.page()).stream().filter(n -> n.spell().equals(row.spell())).findFirst()
                                .ifPresent(node -> show(new Located(row.page(), node)));
                    }
                    parentLinks.clear();
                    return true;
                }
            }
            return super.mouseClicked(mx, my, button);
        }
        if (inside(mx, my, left + VX0, top + VY0, left + VX1, top + VY1)) {
            for (Node node : nodes()) {
                if (inside(mx, my, nodeX(node), nodeY(node), nodeX(node) + 24, nodeY(node) + 24)) {
                    selected = node.spell();
                    return true;
                }
            }
            dragging = true;
            return true;
        }
        for (ParentLink link : List.copyOf(parentLinks))
            if (inside(mx, my, link.x0(), link.y0(), link.x1(), link.y1()) && jumpTo(link.spell())) return true;
        if (selected != null && inside(mx, my, left + PX0 + 4, top + VY1 - 18, left + PX1 - 4, top + VY1 - 4)) {
            var progress = SpellStudy.clientProgress().get(selected);
            var entry = SpellStudy.client().entry(selected).orElse(null);
            if (entry != null && entry.revealCost().isPresent() && (progress == null || !progress.conditionsVisible())) {
                StudyNetwork.send(new StudyNetwork.RevealPayload(access, selected));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (directoryOpen && directoryDragging && button == 0) {
            var rows = directoryRows();
            double max = directoryMaxScroll(rows);
            int track = DIRECTORY_Y1 - DIRECTORY_Y0 - directoryThumbHeight(rows);
            if (max > 0 && track > 0) directoryScroll = Mth.clamp(directoryScroll + dy * max / track, 0, max);
            return true;
        }
        if (dragging) {
            panTo(panX + dx, panY + dy);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = directoryDragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (directoryOpen && inside(mx, my, left + VX0, top + VY0, left + PX1, top + VY1)) {
            double direction = dy != 0 ? dy : dx;
            directoryScroll = Mth.clamp(directoryScroll - direction * 24, 0, directoryMaxScroll(directoryRows()));
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    /** For tests. */
    public void select(ResourceLocation spell) { selected = spell; }

    /** For tests: the selected spell, the current page index and the pan offset. */
    @Nullable
    public ResourceLocation selected() { return selected; }

    public int page() { return page; }

    public double panX() { return panX; }

    public double panY() { return panY; }

    /** For tests: centre of the first parent link drawn in the last frame, or null. */
    @Nullable
    public int[] parentLinkCentre(ResourceLocation spell) {
        return parentLinks.stream().filter(l -> l.spell().equals(spell)).findFirst()
                .map(l -> new int[]{(l.x0() + l.x1()) / 2, (l.y0() + l.y1()) / 2}).orElse(null);
    }

    public void page(int index) { page = index; }
}
