package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/** Data-pack records of the study tree; see the design document for the JSON layout. */
public final class SpellStudyData {
    private SpellStudyData() {}

    /**
     * {@code data/<ns>/cube_tale_magic_lib/spell_study/<path>.json}: where a spell sits and how it is learned.
     * {@code page}/{@code x}/{@code y} is the main placement; {@code also_on} lists further pages showing the same
     * entry (one set of conditions). Prerequisite links are drawn only between nodes on the same page.
     */
    public record Entry(ResourceLocation spell, ResourceLocation page, int x, int y, List<ResourceLocation> parents,
                        Optional<ResourceLocation> requirement, boolean autoLearn, Optional<RevealCost> revealCost,
                        boolean hidden, List<Placement> alsoOn) {
        /** Every placement, the main one first. */
        public List<Placement> placements() {
            List<Placement> all = new java.util.ArrayList<>();
            all.add(new Placement(page, x, y));
            all.addAll(alsoOn);
            return all;
        }

        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("spell").forGetter(Entry::spell),
                ResourceLocation.CODEC.fieldOf("page").forGetter(Entry::page),
                Codec.INT.optionalFieldOf("x", 0).forGetter(Entry::x),
                Codec.INT.optionalFieldOf("y", 0).forGetter(Entry::y),
                ResourceLocation.CODEC.listOf().optionalFieldOf("parents", List.of()).forGetter(Entry::parents),
                ResourceLocation.CODEC.optionalFieldOf("requirement").forGetter(Entry::requirement),
                Codec.BOOL.optionalFieldOf("auto_learn", false).forGetter(Entry::autoLearn),
                RevealCost.CODEC.optionalFieldOf("reveal_cost").forGetter(Entry::revealCost),
                Codec.BOOL.optionalFieldOf("hidden", false).forGetter(Entry::hidden),
                Placement.CODEC.listOf().optionalFieldOf("also_on", List.of()).forGetter(Entry::alsoOn)
        ).apply(i, Entry::new));

        public Entry {
            parents = List.copyOf(parents);
            alsoOn = List.copyOf(alsoOn);
        }
    }

    /** A node position on one observatory page. */
    public record Placement(ResourceLocation page, int x, int y) {
        public static final Codec<Placement> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("page").forGetter(Placement::page),
                Codec.INT.optionalFieldOf("x", 0).forGetter(Placement::x),
                Codec.INT.optionalFieldOf("y", 0).forGetter(Placement::y)
        ).apply(i, Placement::new));
    }

    /** What revealing the study requirement at the observatory costs; any combination, all optional. */
    public record RevealCost(List<ItemCost> items, int experienceLevels, int mana) {
        public static final Codec<RevealCost> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemCost.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(RevealCost::items),
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("experience_levels", 0).forGetter(RevealCost::experienceLevels),
                Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("mana", 0).forGetter(RevealCost::mana)
        ).apply(i, RevealCost::new));

        public RevealCost {
            items = List.copyOf(items);
        }
    }

    public record ItemCost(Item item, int count) {
        public static final Codec<ItemCost> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.ITEM.byNameCodec().fieldOf("id").forGetter(ItemCost::item),
                Codec.intRange(1, 64 * 36).optionalFieldOf("count", 1).forGetter(ItemCost::count)
        ).apply(i, ItemCost::new));
    }

    /** {@code data/<ns>/cube_tale_magic_lib/spell_study_page/<path>.json}: one observatory tab. */
    public record Page(ResourceLocation id, String title, Optional<ResourceLocation> iconSpell, Optional<Item> iconItem,
                       int order) {
        /** JSON form without the id (taken from the file name). */
        public record Json(String title, Icon icon, int order) {
            public static final Codec<Json> CODEC = RecordCodecBuilder.create(i -> i.group(
                    Codec.STRING.fieldOf("title").forGetter(Json::title),
                    Icon.CODEC.optionalFieldOf("icon", new Icon(Optional.empty(), Optional.empty())).forGetter(Json::icon),
                    Codec.INT.optionalFieldOf("order", 0).forGetter(Json::order)
            ).apply(i, Json::new));
        }

        public record Icon(Optional<ResourceLocation> spell, Optional<Item> item) {
            public static final Codec<Icon> CODEC = RecordCodecBuilder.create(i -> i.group(
                    ResourceLocation.CODEC.optionalFieldOf("spell").forGetter(Icon::spell),
                    BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("item").forGetter(Icon::item)
            ).apply(i, Icon::new));
        }

        public static final Codec<Page> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("id").forGetter(Page::id),
                Codec.STRING.fieldOf("title").forGetter(Page::title),
                ResourceLocation.CODEC.optionalFieldOf("icon_spell").forGetter(Page::iconSpell),
                BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("icon_item").forGetter(Page::iconItem),
                Codec.INT.fieldOf("order").forGetter(Page::order)
        ).apply(i, Page::new));
    }

    /** Pages for spells that have no study entry; shown last, without links. */
    public static final ResourceLocation UNSORTED_PAGE =
            ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", "unsorted");

    /** Public learning instructions, without player progress. Every group is required; alternatives within a group are OR. */
    public record Method(List<List<String>> requirements, boolean advancementPresent) {
        public static final Codec<Method> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.listOf().listOf().fieldOf("requirements").forGetter(Method::requirements),
                Codec.BOOL.fieldOf("advancement_present").forGetter(Method::advancementPresent)
        ).apply(i, Method::new));

        public Method {
            requirements = requirements.stream().map(List::copyOf).toList();
        }
    }

    /** Per-player progress of one entry, computed on the server for the observatory. */
    public record Progress(ResourceLocation spell, boolean requirementDone, boolean conditionsVisible,
                           List<Criterion> criteria) {
        public static final Codec<Progress> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("spell").forGetter(Progress::spell),
                Codec.BOOL.fieldOf("done").forGetter(Progress::requirementDone),
                Codec.BOOL.fieldOf("visible").forGetter(Progress::conditionsVisible),
                Criterion.CODEC.listOf().fieldOf("criteria").forGetter(Progress::criteria)
        ).apply(i, Progress::new));
    }

    /** One advancement criterion of a study requirement: its name (translated on the client) and state. */
    public record Criterion(String name, boolean done) {
        public static final Codec<Criterion> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Criterion::name),
                Codec.BOOL.fieldOf("done").forGetter(Criterion::done)
        ).apply(i, Criterion::new));
    }
}
