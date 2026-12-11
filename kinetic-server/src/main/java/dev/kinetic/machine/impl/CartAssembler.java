package dev.kinetic.machine.impl;

import dev.kinetic.contraption.CartContraptions;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.Pos;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.PoweredMinecart;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sits under a rail. While it gets a redstone signal, a minecart rolling over
 * it picks up the build standing on the rail above; without a signal, a
 * loaded minecart that reaches it stops and puts its blocks back down.
 */
public class CartAssembler extends Machine {
    private static final NamespacedKey OWNER = new NamespacedKey("kinetic", "owner");

    private UUID owner;
    private boolean powered;
    private DisplayPart body;
    /** Carts it recently failed to load, so it doesn't retry every tick. */
    private final Map<UUID, Long> tried = new HashMap<>();

    public CartAssembler(MachineManager manager, Pos pos) {
        super(manager, MachineType.CART_ASSEMBLER, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return false;
    }

    @Override
    public boolean isKinetic() {
        return false;
    }

    @Override
    public void onPlacedBy(Player player) {
        owner = player.getUniqueId();
    }

    private CartContraptions carts() {
        return manager.plugin().carts();
    }

    @Override
    public void tick(long tick) {
        if (tick % 4 == 0) {
            boolean now = block().isBlockIndirectlyPowered();
            if (now != powered) {
                powered = now;
                if (body != null) body.setModel(powered ? "cart_assembler_on" : "cart_assembler");
            }
        }
        Block rail = block().getRelative(BlockFace.UP);
        if (!Tag.RAILS.isTagged(rail.getType())) return;
        if (tried.size() > 64) tried.clear();
        for (Entity e : world().getNearbyEntities(BoundingBox.of(rail).expand(0.05), x -> x instanceof Minecart)) {
            if (!(e instanceof RideableMinecart || e instanceof PoweredMinecart)) continue;
            Minecart cart = (Minecart) e;
            boolean loaded = carts().carries(cart);
            if (powered && !loaded) {
                Long last = tried.get(cart.getUniqueId());
                if (last != null && tick - last < 40) continue;
                String error = carts().assemble(cart, rail, owner == null ? null : Bukkit.getPlayer(owner));
                if (error == null) {
                    world().playSound(rail.getLocation().add(0.5, 1, 0.5), Sound.BLOCK_PISTON_EXTEND, 0.7f, 1.2f);
                    world().spawnParticle(Particle.CLOUD, rail.getLocation().add(0.5, 1, 0.5), 6, 0.4, 0.3, 0.4, 0.01);
                } else {
                    tried.put(cart.getUniqueId(), tick);
                    tell(error);
                }
            } else if (!powered && loaded) {
                carts().disassemble(cart, rail, true);
                world().playSound(rail.getLocation().add(0.5, 1, 0.5), Sound.BLOCK_PISTON_CONTRACT, 0.7f, 1.2f);
            }
        }
    }

    private void tell(String message) {
        for (Player p : center().getNearbyPlayers(10)) {
            p.sendActionBar(Component.text("Cart Assembler: " + message, NamedTextColor.RED));
        }
    }

    @Override
    protected void createParts() {
        body = new DisplayPart(powered ? "cart_assembler_on" : "cart_assembler", new Quaternionf(), false);
        parts.add(body);
    }

    @Override
    public void save(PersistentDataContainer data) {
        if (owner != null) data.set(OWNER, PersistentDataType.STRING, owner.toString());
    }

    @Override
    public void load(PersistentDataContainer data) {
        String s = data.get(OWNER, PersistentDataType.STRING);
        if (s != null) {
            try {
                owner = UUID.fromString(s);
            } catch (IllegalArgumentException ignored) {
                owner = null;
            }
        }
    }

    @Override
    public String detail() {
        if (!Tag.RAILS.isTagged(block().getRelative(BlockFace.UP).getType())) return "Put a rail on top of it";
        return powered ? "Loading: minecarts passing pick up the build above the rail"
                : "Unloading: loaded minecarts stop here and put their blocks down";
    }
}
