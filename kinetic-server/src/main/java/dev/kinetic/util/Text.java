package dev.kinetic.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

public final class Text {
    public static final TextColor BRASS = TextColor.color(0xE0B64A);
    public static final TextColor STEEL = TextColor.color(0xB8C4CC);

    private Text() {
    }

    public static Component plain(String s, TextColor color) {
        return Component.text(s, color).decoration(TextDecoration.ITALIC, false);
    }

    public static Component info(String s) {
        return plain(s, NamedTextColor.GRAY);
    }

    public static Component prefix() {
        return Component.text("[Kinetic] ", BRASS);
    }

    public static String rpm(double speed) {
        double a = Math.abs(speed);
        return (a == Math.rint(a) ? String.valueOf((long) a) : String.format("%.1f", a)) + " RPM";
    }

    /** A readable name for an item: the Kinetic name for our items, else the vanilla id. */
    public static String itemName(org.bukkit.inventory.ItemStack stack) {
        dev.kinetic.item.KItem k = dev.kinetic.item.KItem.of(stack);
        if (k != null) return k.displayName();
        String id = stack.getType().getKey().getKey().replace('_', ' ');
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }
}
