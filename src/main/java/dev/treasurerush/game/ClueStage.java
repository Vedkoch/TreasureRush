package dev.treasurerush.game;

/**
 * One pre-generated clue. Field usage by type:
 * BIOME: text = biome key | CUSTOM: text = MiniMessage line |
 * COORDINATE: axis 'X'/'Z', min..max = revealed range (min == max means exact) |
 * DISTANCE: min = rounding step | DIRECTION: nothing (computed per viewer).
 */
public record ClueStage(ClueType type, char axis, int min, int max, String text) {}
