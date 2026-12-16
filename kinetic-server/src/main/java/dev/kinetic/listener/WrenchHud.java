package dev.kinetic.listener;

import dev.kinetic.item.KItem;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.Network;
import dev.kinetic.util.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Shows speed and stress in the action bar while a player holds a wrench. */
public final class WrenchHud {
    private final MachineManager manager;

    public WrenchHud(MachineManager manager) {
        this.manager = manager;
    }

    public void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!KItem.WRENCH.matches(p.getInventory().getItemInMainHand())
                    && !KItem.WRENCH.matches(p.getInventory().getItemInOffHand())) continue;
            if (ArmListener.recentlySaid(p)) continue;
            Block b = p.getTargetBlockExact(6, FluidCollisionMode.NEVER);
            if (b == null) continue;
            Machine m = manager.at(b);
            if (m == null) continue;
            p.sendActionBar(describe(m));
        }
    }

    public static Component describe(Machine m) {
        Component line = Component.text(m.type().item().displayName(), Text.BRASS);
        Network n = m.network();
        if (!m.isKinetic()) {
            String detail = m.detail();
            return detail == null ? line : line.append(Component.text("  " + detail, NamedTextColor.GRAY));
        }
        if (n == null) return line.append(Component.text("  (idle)", NamedTextColor.GRAY));
        switch (n.state()) {
            case STOPPED -> line = line.append(Component.text("  no power", NamedTextColor.GRAY));
            case JAMMED -> line = line.append(Component.text("  JAMMED: " + n.problem(), NamedTextColor.RED));
            case OVERSTRESSED -> line = line.append(Component.text("  OVERSTRESSED ", NamedTextColor.RED))
                    .append(stress(n));
            case RUNNING -> line = line.append(Component.text("  " + Text.rpm(m.speed()) + "  ", NamedTextColor.AQUA))
                    .append(stress(n));
        }
        String detail = m.detail();
        if (detail != null) line = line.append(Component.text("  " + detail, NamedTextColor.GRAY));
        return line;
    }

    private static Component stress(Network n) {
        double cap = n.capacity();
        String capText = cap >= 1_000_000 ? "inf" : String.valueOf(Math.round(cap));
        double pct = cap > 0 ? n.usage() / cap : 1;
        NamedTextColor c = pct > 1 ? NamedTextColor.RED : pct > 0.75 ? NamedTextColor.YELLOW : NamedTextColor.GREEN;
        return Component.text("Stress " + Math.round(n.usage()) + "/" + capText + " SU", c);
    }
}
