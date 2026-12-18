package com.xxttcrystal.cube_tale_magic_lib.api.spell;

/** Who started the cast; decides whether mana is spent and cooldowns are applied. */
public enum CastSource {
    PLAYER(true, true),
    MOB(false, true),
    COMMAND(false, false),
    /** Generic code path: behaves like a player cast for players, like a mob cast otherwise. */
    API(true, true),
    /** Spell core item: one-off, spends mana, no cooldown. */
    CORE(true, false),
    /** Enchanted spell core: one-off, no mana, no cooldown. */
    ENCHANTED_CORE(false, false),
    FORM(true, true);

    private final boolean consumesMana;
    private final boolean respectsCooldown;

    CastSource(boolean consumesMana, boolean respectsCooldown) {
        this.consumesMana = consumesMana;
        this.respectsCooldown = respectsCooldown;
    }

    public boolean usesPlayerInput() { return this == PLAYER || this == FORM; }

    public boolean consumesMana() { return consumesMana; }
    public boolean respectsCooldown() { return respectsCooldown; }
}
