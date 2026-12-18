package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.loading.FMLEnvironment;

/** Fixed skills granted by a character provider, independent of learned spells and forms. */
public final class CharacterSkills {
    private static final List<Grant> GRANTS = new ArrayList<>();

    private CharacterSkills() {}

    public static void register(Supplier<? extends Spell> spell, Predicate<Player> eligible, Function<Player, UUID> revision) {
        GRANTS.add(new Grant(spell, eligible, revision));
    }

    public static List<Spell> available(Player player) {
        return GRANTS.stream().filter(grant -> grant.eligible().test(player)).map(grant -> (Spell) grant.spell().get()).toList();
    }

    public static boolean canUse(Player player, Spell spell) {
        return GRANTS.stream().anyMatch(grant -> grant.eligible().test(player) && grant.spell().get() == spell);
    }

    /** Binds an input request to both the form and character assignments. */
    public static UUID inputRevision(Player player) {
        UUID form = PlayerForms.revision(player);
        long most = form.getMostSignificantBits();
        long least = form.getLeastSignificantBits();
        for (Grant grant : GRANTS) {
            UUID revision = grant.revision().apply(player);
            most = Long.rotateLeft(most, 11) ^ revision.getMostSignificantBits();
            least = Long.rotateLeft(least, 11) ^ revision.getLeastSignificantBits();
        }
        return new UUID(most, least);
    }

    public static UUID localInputRevision() {
        return FMLEnvironment.dist.isClient() ? Client.revision() : PlayerForms.localRevision();
    }

    private record Grant(Supplier<? extends Spell> spell, Predicate<Player> eligible, Function<Player, UUID> revision) {}

    private static final class Client {
        private static UUID revision() {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            return player == null ? PlayerForms.localRevision() : inputRevision(player);
        }
    }
}
