package org.dimdev.dimdoors.block.entity;

/** Pure numeric rules, separated from Minecraft world mutation for testability. */
public final class RiftRules {
    private RiftRules() {}
    public static boolean canContain(float size, float limit, boolean markTwo) {
        return markTwo || size < limit;
    }
    public static float grow(float size, double rate, float cap) {
        return (float)Math.min(Math.max(1, cap), Math.max(0, size) + Math.max(0, rate) / (Math.max(0, size) + 1));
    }
    public static float absorb(float size, double energy, float cap) {
        return (float)Math.min(Math.max(1, cap), Math.max(0, size) + Math.max(0, energy));
    }
    public static double spawnChance(double instability, double rate) {
        return Math.min(0.5, Math.max(0, rate) * instability * instability);
    }
}
