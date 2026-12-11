package dev.kinetic.machine.impl;

import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * A thin canvas panel in a wooden frame. Counts as a sail for a windmill
 * bearing; right-click it with a dye to colour it.
 */
public class Sail extends Machine {
    private static final NamespacedKey COLOR = new NamespacedKey("kinetic", "color");
    /** The model the sail is drawn with (a panel facing up, turned into place). */
    public static final String PANEL_MODEL = "sail_panel";

    private Color color;
    private DisplayPart panel;

    public Sail(MachineManager manager, Pos pos) {
        super(manager, MachineType.SAIL, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    public Color color() {
        return color;
    }

    public void setColor(Color color) {
        this.color = color;
        if (panel != null) panel.setTint(color);
        manager.markChunkDirty(pos);
    }

    /** The colour a dye item paints, or null if it isn't a dye. */
    public static Color dyeColor(ItemStack stack) {
        String name = stack.getType().name();
        if (!name.endsWith("_DYE")) return null;
        try {
            return DyeColor.valueOf(name.substring(0, name.length() - 4)).getColor();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The colour stored on a sail item, or null for a plain one. */
    public static Color colorOf(ItemStack stack) {
        DyedItemColor dyed = stack.getData(DataComponentTypes.DYED_COLOR);
        return dyed == null ? null : dyed.color();
    }

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        Color dye = dyeColor(hand);
        if (dye == null) return false;
        Color next = dye.equals(DyeColor.WHITE.getColor()) ? null : dye;
        if (next == null ? color == null : next.equals(color)) return true;
        setColor(next);
        if (player.getGameMode() != GameMode.CREATIVE) hand.subtract(1);
        world().playSound(center(), Sound.ITEM_DYE_USE, 1f, 1f);
        return true;
    }

    @Override
    public void onPlaced(ItemStack item) {
        color = colorOf(item);
    }

    @Override
    public ItemStack dropItem() {
        ItemStack stack = super.dropItem();
        if (color != null) stack.setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(color));
        return stack;
    }

    @Override
    protected void createParts() {
        panel = new DisplayPart(PANEL_MODEL, Orient.facing(facing), false).tint(color);
        parts.add(panel);
    }

    @Override
    public void save(PersistentDataContainer data) {
        if (color != null) data.set(COLOR, PersistentDataType.INTEGER, color.asRGB());
    }

    @Override
    public void load(PersistentDataContainer data) {
        Integer rgb = data.get(COLOR, PersistentDataType.INTEGER);
        color = rgb == null ? null : Color.fromRGB(rgb);
    }
}
