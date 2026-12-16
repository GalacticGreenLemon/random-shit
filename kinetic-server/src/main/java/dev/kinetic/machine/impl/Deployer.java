package dev.kinetic.machine.impl;

import dev.kinetic.item.Mixing;
import dev.kinetic.machine.DisplayPart;
import dev.kinetic.machine.ItemAcceptor;
import dev.kinetic.machine.ItemSource;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineManager;
import dev.kinetic.machine.MachineType;
import dev.kinetic.util.ItemMoves;
import dev.kinetic.util.Orient;
import dev.kinetic.util.Pos;
import dev.kinetic.util.Text;
import io.papermc.paper.entity.Shearable;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.Lightable;
import org.bukkit.block.data.Orientable;
import org.bukkit.block.data.type.Bed;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractCow;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Animals;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Goat;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ItemType;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * An arm that does what a player's hand would with the item it holds, on
 * the block in front (or, past an empty space, the one beyond it). In use mode it
 * places blocks, plants seeds, bone-meals, tills, strips logs, fills and
 * empties buckets, shears, milks and feeds animals, and works on items held
 * by a depot in front. In punch mode it mines with the held tool and hits
 * mobs with it. Sneak + right-click with an empty hand switches modes.
 */
public class Deployer extends Machine implements ItemAcceptor, ItemSource {
    private static final NamespacedKey HELD = new NamespacedKey("kinetic", "held");
    private static final NamespacedKey EXTRA = new NamespacedKey("kinetic", "extra");
    private static final NamespacedKey PUNCH = new NamespacedKey("kinetic", "punch");
    /** How far the arm reaches out, in blocks. */
    private static final float REACH = 0.7f;
    private static final int EXTRA_SLOTS = 9;

    private enum Phase { IDLE, OUT, BACK }

    private ItemStack held;
    /** What the deployer got back (filled buckets, milk...), waiting to be taken. */
    private final List<ItemStack> extra = new ArrayList<>();
    private boolean punch;
    private Phase phase = Phase.IDLE;
    private int t;
    private int cycle;
    private double mining;
    private Block miningBlock;
    private int lastStage = -1;
    private DisplayPart arm;
    private DisplayPart heldPart;
    private DisplayPart body;

    public Deployer(MachineManager manager, Pos pos) {
        super(manager, MachineType.DEPLOYER, pos);
    }

    @Override
    public boolean hasShaftFace(BlockFace face) {
        return face == facing.getOppositeFace();
    }

    @Override
    public double impactPerRpm() {
        return 4;
    }

    private Block front() {
        return block().getRelative(facing);
    }

    // ---------------------------------------------------------------- items

    @Override
    public int room(ItemStack stack) {
        return ItemAcceptor.roomIn(held, stack);
    }

    @Override
    public ItemStack accept(ItemStack stack) {
        int take;
        if (held == null) take = Math.min(stack.getMaxStackSize(), stack.getAmount());
        else if (held.isSimilar(stack)) take = Math.min(held.getMaxStackSize() - held.getAmount(), stack.getAmount());
        else return stack;
        if (take <= 0) return stack;
        if (held == null) held = stack.asQuantity(take);
        else held.add(take);
        changed();
        return take == stack.getAmount() ? null : stack.asQuantity(stack.getAmount() - take);
    }

    /** Funnels take what the deployer made (filled buckets, milk), never the item it works with. */
    @Override
    public ItemStack extract(int max) {
        if (extra.isEmpty()) return null;
        ItemStack first = extra.getFirst();
        int n = Math.min(max, first.getAmount());
        ItemStack out = first.asQuantity(n);
        first.subtract(n);
        if (first.getAmount() <= 0) extra.removeFirst();
        changed();
        return out;
    }

    @Override
    public void restore(ItemStack stack) {
        extra.addFirst(stack);
        changed();
    }

    /** Uses up one of the held item and, if something comes back (a bucket), keeps it. */
    private void useOne(ItemStack result) {
        if (held == null) return;
        if (held.getAmount() == 1) {
            held = result;
        } else {
            held.subtract(1);
            if (result != null) addExtra(result);
        }
        changed();
    }

    private void addExtra(ItemStack stack) {
        for (ItemStack o : extra) {
            if (!o.isSimilar(stack)) continue;
            int move = Math.min(o.getMaxStackSize() - o.getAmount(), stack.getAmount());
            o.add(move);
            stack.subtract(move);
            if (stack.getAmount() <= 0) return;
        }
        if (extra.size() < EXTRA_SLOTS) extra.add(stack);
        else ItemMoves.drop(center(), stack);
    }

    /** Wears the held tool down by one use (Unbreaking helps); it breaks when worn out. */
    private void wear() {
        if (held == null || held.getType().getMaxDurability() <= 0) return;
        int unbreaking = held.getEnchantmentLevel(Enchantment.UNBREAKING);
        if (unbreaking > 0 && Math.random() >= 1.0 / (unbreaking + 1)) return;
        ItemMeta meta = held.getItemMeta();
        if (!(meta instanceof Damageable d) || meta.isUnbreakable()) return;
        d.setDamage(d.getDamage() + 1);
        if (d.getDamage() >= held.getType().getMaxDurability()) {
            world().playSound(center(), Sound.ENTITY_ITEM_BREAK, 0.8f, 1f);
            held = null;
        } else {
            held.setItemMeta(meta);
        }
        changed();
    }

    private void changed() {
        manager.markChunkDirty(pos);
        if (heldPart != null) heldPart.setItem(held);
    }

    // ---------------------------------------------------------------- hands

    @Override
    public boolean onUse(Player player, ItemStack hand, boolean sneaking) {
        if (hand.isEmpty() && sneaking) {
            punch = !punch;
            if (body != null) body.setModel(punch ? "deployer_body_punch" : "deployer_body");
            manager.markChunkDirty(pos);
            player.sendActionBar(Text.info(punch ? "Deployer: punch mode (mines and hits with its item)"
                    : "Deployer: use mode (uses its item like a right-click)"));
            world().playSound(center(), Sound.BLOCK_LEVER_CLICK, 0.6f, punch ? 0.7f : 1.2f);
            return true;
        }
        if (hand.isEmpty()) {
            if (held == null && extra.isEmpty()) return false;
            List<ItemStack> all = new ArrayList<>(extra);
            if (held != null) all.add(held);
            extra.clear();
            held = null;
            for (ItemStack s : all) {
                player.getInventory().addItem(s).values()
                        .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
            }
            changed();
            player.playSound(center(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 1.2f);
            return true;
        }
        ItemStack given = hand.clone();
        if (held != null && !held.isSimilar(given)) {
            // Swap: the deployer takes the new item and hands the old one back.
            ItemStack old = held;
            held = null;
            player.getInventory().addItem(old).values()
                    .forEach(left -> player.getWorld().dropItem(player.getLocation(), left));
        }
        ItemStack left = accept(given);
        int used = hand.getAmount() - (left == null ? 0 : left.getAmount());
        if (used <= 0) return false;
        if (player.getGameMode() != GameMode.CREATIVE) hand.subtract(used);
        world().playSound(center(), Sound.ENTITY_ITEM_FRAME_ADD_ITEM, 0.6f, 1.0f);
        return true;
    }

    // ------------------------------------------------------------- the arm

    @Override
    protected void onSpeedChanged(double oldSpeed) {
        if (speed == 0) stopMining();
    }

    @Override
    public void tick(long tick) {
        if (speed == 0) return; // freezes mid-stroke when the power stops
        switch (phase) {
            case IDLE -> {
                if (tick % 5 != 0 || !hasWork()) return;
                cycle = (int) Math.max(8, Math.round(1280 / Math.abs(speed)));
                phase = Phase.OUT;
                t = 0;
                moveArm(REACH, cycle / 2);
            }
            case OUT -> {
                if (++t >= cycle / 2) {
                    act();
                    phase = Phase.BACK;
                    moveArm(0, cycle - cycle / 2);
                }
            }
            case BACK -> {
                if (++t >= cycle) phase = Phase.IDLE;
            }
        }
    }

    private void moveArm(float reach, int ticks) {
        Vector v = Orient.vector(facing).multiply(reach);
        arm.translate((float) v.getX(), (float) v.getY(), (float) v.getZ(), null, ticks);
        Vector h = Orient.vector(facing).multiply(reach + 0.6);
        heldPart.translate((float) h.getX(), (float) h.getY(), (float) h.getZ(), null, ticks);
    }

    /** Whether reaching out would do anything (so an idle deployer stays still). */
    private boolean hasWork() {
        Block front = front();
        if (punch) {
            if (target(front) != null) return true;
            return minable(clicked());
        }
        if (held == null) return false;
        Depot d = depot();
        if (d != null) return d.held() != null && Applying.find(held, d.held()) != null;
        for (Entity e : world().getNearbyEntities(BoundingBox.of(front), e -> e instanceof LivingEntity)) {
            if (canUseOn(e)) return true;
        }
        return useOnBlock(true);
    }

    private void act() {
        Block front = front();
        if (punch) {
            LivingEntity victim = target(front);
            if (victim != null) {
                victim.damage(attackDamage());
                Vector push = Orient.vector(facing).multiply(0.3);
                victim.setVelocity(victim.getVelocity().add(push.setY(0.15)));
                world().playSound(victim.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.6f, 1f);
                wear();
                return;
            }
            mine(clicked());
            return;
        }
        if (held == null) return;
        Depot d = depot();
        if (d != null) {
            applyToDepot(d);
            return;
        }
        for (Entity e : world().getNearbyEntities(BoundingBox.of(front), e -> e instanceof LivingEntity)) {
            if (canUseOn(e)) {
                useOn(e);
                return;
            }
        }
        useOnBlock(false);
    }

    // ------------------------------------------------------------- punching

    private LivingEntity target(Block front) {
        for (Entity e : world().getNearbyEntities(BoundingBox.of(front), e -> e instanceof LivingEntity)) {
            if (e instanceof Player || e instanceof ArmorStand || e.isDead()) continue;
            return (LivingEntity) e;
        }
        return null;
    }

    private double attackDamage() {
        double damage = 1;
        if (held == null) return damage;
        for (AttributeModifier m : held.getType().getDefaultAttributeModifiers(EquipmentSlot.HAND).get(Attribute.ATTACK_DAMAGE)) {
            if (m.getOperation() == AttributeModifier.Operation.ADD_NUMBER) damage += m.getAmount();
        }
        return damage;
    }

    private boolean minable(Block b) {
        Material m = b.getType();
        if (m.isAir() || b.isLiquid() || m.getHardness() < 0) return false;
        return manager.at(b) == null;
    }

    /** One punch's worth of mining: as fast as a player with the same item. */
    private void mine(Block b) {
        if (!minable(b)) {
            stopMining();
            return;
        }
        if (!b.equals(miningBlock)) {
            stopMining();
            miningBlock = b;
        }
        ItemStack tool = held == null ? ItemStack.empty() : held;
        float hardness = b.getType().getHardness();
        double perTick;
        if (hardness <= 0) {
            perTick = 1;
        } else {
            boolean harvest = !b.getBlockData().requiresCorrectToolForDrops() || b.isPreferredTool(tool);
            perTick = b.getDestroySpeed(tool, true) / hardness / (harvest ? 30.0 : 100.0);
        }
        mining += perTick * cycle;
        world().playSound(b.getLocation().add(0.5, 0.5, 0.5), b.getBlockData().getSoundGroup().getHitSound(), 0.5f, 0.8f);
        if (mining >= 1) {
            sendStage(b, -1);
            b.breakNaturally(tool, true, true);
            if (tool.getType().getMaxDurability() > 0 && hardness > 0) wear();
            miningBlock = null;
            mining = 0;
            lastStage = -1;
            return;
        }
        int stage = (int) (mining * 10);
        if (stage != lastStage) sendStage(b, stage);
        lastStage = stage;
    }

    private void stopMining() {
        if (miningBlock != null && lastStage >= 0) sendStage(miningBlock, -1);
        miningBlock = null;
        mining = 0;
        lastStage = -1;
    }

    private void sendStage(Block b, int stage) {
        float progress = stage < 0 ? 0 : Math.min(0.99f, (stage + 1) / 10f);
        int sourceId = -(2000 + (pos.hashCode() & 0xFFFFF));
        for (Player p : world().getPlayers()) {
            if (p.getLocation().distanceSquared(b.getLocation()) < 64 * 64) {
                p.sendBlockDamage(b.getLocation(), progress, sourceId);
            }
        }
    }

    // -------------------------------------------------------------- animals

    private boolean canUseOn(Entity e) {
        Material m = held.getType();
        if (m == Material.SHEARS && e instanceof Shearable s) return s.readyToBeSheared();
        if (m == Material.BUCKET && (e instanceof AbstractCow || e instanceof Goat)) return ((Ageable) e).isAdult();
        if (e instanceof Animals a && a.isBreedItem(held)) {
            if (!a.isAdult()) return true; // feeding a baby makes it grow
            return a.canBreed() && !a.isLoveMode();
        }
        return false;
    }

    private void useOn(Entity e) {
        Material m = held.getType();
        Location at = e.getLocation();
        if (m == Material.SHEARS && e instanceof Shearable s) {
            s.shear();
            wear();
            return;
        }
        if (m == Material.BUCKET) {
            world().playSound(at, Sound.ENTITY_COW_MILK, 0.8f, 1f);
            useOne(new ItemStack(Material.MILK_BUCKET));
            return;
        }
        Animals a = (Animals) e;
        if (!a.isAdult()) a.setAge(Math.min(0, a.getAge() + Math.abs(a.getAge()) / 10 + 20));
        else a.setLoveModeTicks(600);
        world().spawnParticle(org.bukkit.Particle.HEART, at.clone().add(0, e.getHeight(), 0), 3, 0.3, 0.2, 0.3, 0);
        world().playSound(at, Sound.ENTITY_GENERIC_EAT, 0.6f, 1f);
        useOne(Mixing.remainder(held));
    }

    // --------------------------------------------------------------- blocks

    /**
     * What the hand clicks: the block in front, or, if that space is empty
     * (air or liquid), the block beyond it, the way a player clicks the
     * ground through the air above it.
     */
    private Block clicked() {
        Block a = front();
        return a.getType().isAir() || a.isLiquid() ? a.getRelative(facing) : a;
    }

    /**
     * Uses the held item like a right-click on {@link #clicked()}; things it
     * places go into the space in front. With {@code test}, only says whether
     * it would do anything.
     */
    private boolean useOnBlock(boolean test) {
        Block a = front();
        Block b = clicked();
        if (manager.at(a) != null || manager.at(b) != null) return false;
        Material item = held.getType();
        Material type = b.getType();
        BlockFace toward = facing.getOppositeFace();
        Location at = b.getLocation().add(0.5, 0.5, 0.5);
        Location aAt = a.getLocation().add(0.5, 0.5, 0.5);

        if (item == Material.BONE_MEAL) {
            if (type.isAir() || b.isLiquid()) return false;
            if (b.getBlockData() instanceof org.bukkit.block.data.Ageable age && age.getAge() >= age.getMaximumAge()) return false;
            if (test) return true;
            if (b.applyBoneMeal(toward)) {
                world().playSound(at, Sound.ITEM_BONE_MEAL_USE, 0.8f, 1f);
                useOne(null);
            }
            return true;
        }
        if (Tag.ITEMS_HOES.isTagged(item) && b.getRelative(BlockFace.UP).getType().isAir()) {
            Material to = switch (type) {
                case DIRT, GRASS_BLOCK, DIRT_PATH -> Material.FARMLAND;
                case COARSE_DIRT, ROOTED_DIRT -> Material.DIRT;
                default -> null;
            };
            if (to == null) return false;
            if (test) return true;
            b.setType(to);
            world().playSound(at, Sound.ITEM_HOE_TILL, 0.8f, 1f);
            wear();
            return true;
        }
        if (Tag.ITEMS_SHOVELS.isTagged(item) && b.getRelative(BlockFace.UP).getType().isAir()
                && (type == Material.GRASS_BLOCK || type == Material.DIRT || type == Material.PODZOL
                || type == Material.COARSE_DIRT || type == Material.MYCELIUM || type == Material.ROOTED_DIRT)) {
            if (test) return true;
            b.setType(Material.DIRT_PATH);
            world().playSound(at, Sound.ITEM_SHOVEL_FLATTEN, 0.8f, 1f);
            wear();
            return true;
        }
        if (Tag.ITEMS_AXES.isTagged(item)) {
            Material stripped = stripped(type);
            if (stripped == null) return false;
            if (test) return true;
            BlockData old = b.getBlockData();
            BlockData now = stripped.createBlockData();
            if (old instanceof Orientable o && now instanceof Orientable n) n.setAxis(o.getAxis());
            b.setBlockData(now);
            world().playSound(at, Sound.ITEM_AXE_STRIP, 0.8f, 1f);
            wear();
            return true;
        }
        if (item == Material.BUCKET) {
            // Liquid in front first, then whatever is clicked through the air.
            Block source = a.isLiquid() ? a : b;
            Material filled = null;
            if (source.getBlockData() instanceof Levelled l && l.getLevel() == 0) {
                if (source.getType() == Material.WATER) filled = Material.WATER_BUCKET;
                else if (source.getType() == Material.LAVA) filled = Material.LAVA_BUCKET;
            }
            if (source.getType() == Material.POWDER_SNOW) filled = Material.POWDER_SNOW_BUCKET;
            if (filled == null) return false;
            if (test) return true;
            source.setType(Material.AIR);
            world().playSound(source.getLocation().add(0.5, 0.5, 0.5),
                    filled == Material.LAVA_BUCKET ? Sound.ITEM_BUCKET_FILL_LAVA : Sound.ITEM_BUCKET_FILL, 0.8f, 1f);
            useOne(new ItemStack(filled));
            return true;
        }
        if (item == Material.WATER_BUCKET || item == Material.LAVA_BUCKET) {
            if (!a.isReplaceable() || a.isLiquid() && ((Levelled) a.getBlockData()).getLevel() == 0) return false;
            if (test) return true;
            if (item == Material.WATER_BUCKET && world().isUltraWarm()) {
                world().playSound(aAt, Sound.BLOCK_FIRE_EXTINGUISH, 0.6f, 1.6f);
            } else {
                a.setType(item == Material.WATER_BUCKET ? Material.WATER : Material.LAVA);
                world().playSound(aAt, item == Material.LAVA_BUCKET ? Sound.ITEM_BUCKET_EMPTY_LAVA : Sound.ITEM_BUCKET_EMPTY, 0.8f, 1f);
            }
            useOne(new ItemStack(Material.BUCKET));
            return true;
        }
        if (item == Material.FLINT_AND_STEEL || item == Material.FIRE_CHARGE) {
            if (type == Material.TNT) {
                if (test) return true;
                b.setType(Material.AIR);
                world().spawn(at.clone().add(0, -0.5, 0), TNTPrimed.class);
            } else if (b.getBlockData() instanceof Lightable l && !l.isLit()) {
                if (test) return true;
                l.setLit(true);
                b.setBlockData(l);
            } else if (a.getType().isAir() && Material.FIRE.createBlockData().isSupported(a)) {
                if (test) return true;
                a.setBlockData(Material.FIRE.createBlockData());
            } else {
                return false;
            }
            world().playSound(at, item == Material.FIRE_CHARGE ? Sound.ITEM_FIRECHARGE_USE : Sound.ITEM_FLINTANDSTEEL_USE, 0.8f, 1f);
            if (item == Material.FIRE_CHARGE) useOne(null);
            else wear();
            return true;
        }
        // Anything that places a block (blocks, seeds, saplings, torches...) goes into the space in front.
        BlockData data = placeable(item);
        if (data == null || !a.isReplaceable() || a.getType() == data.getMaterial()) return false;
        if (data instanceof Directional d && d.getFaces().contains(toward)) d.setFacing(toward);
        if (data instanceof Orientable o && o.getAxes().contains(Orient.axisOf(facing))) o.setAxis(Orient.axisOf(facing));
        if (!data.isSupported(a)) return false;
        // Don't bury anything standing there.
        if (data.getMaterial().isSolid() && !world().getNearbyEntities(BoundingBox.of(a), e -> e instanceof LivingEntity).isEmpty()) {
            return false;
        }
        if (test) return true;
        if (!a.getType().isAir() && !a.isLiquid()) a.breakNaturally();
        a.setBlockData(data);
        world().playSound(aAt, data.getSoundGroup().getPlaceSound(), 0.8f, 0.9f);
        useOne(null);
        return true;
    }

    /** The block the item places, if it's a simple one-block placement. */
    private static BlockData placeable(Material item) {
        ItemType type = item.asItemType();
        if (type == null || !type.hasBlockType()) return null;
        BlockData data = type.getBlockType().createBlockData();
        // Two-block things (doors, beds, tall flowers) need a player to place properly.
        if (data instanceof Bisected || data instanceof Bed) return null;
        return data;
    }

    private static Material stripped(Material type) {
        String name = type.name();
        if (name.startsWith("STRIPPED_")) return null;
        if (!(name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_STEM") || name.endsWith("_HYPHAE")
                || type == Material.BAMBOO_BLOCK)) return null;
        return Material.matchMaterial("STRIPPED_" + name);
    }

    private static Material waxed(Material type) {
        String name = type.name();
        if (!name.contains("COPPER") || name.startsWith("WAXED_") || !type.isBlock()) return null;
        return Material.matchMaterial("WAXED_" + name);
    }

    // ---------------------------------------------------------------- depot

    /** Working on what a depot holds: one item per reach. */
    static final class Applying {
        record Result(Material output, boolean wearsTool) {
        }

        static Result find(ItemStack tool, ItemStack item) {
            Material t = tool.getType();
            Material i = item.getType();
            if (Tag.ITEMS_AXES.isTagged(t)) {
                Material s = stripped(i);
                if (s != null) return new Result(s, true);
            }
            if (t == Material.HONEYCOMB) {
                Material w = waxed(i);
                if (w != null) return new Result(w, false);
            }
            return null;
        }
    }

    /** A depot in front, or beyond an empty space in front. */
    private Depot depot() {
        if (manager.at(front()) instanceof Depot d) return d;
        return manager.at(clicked()) instanceof Depot d ? d : null;
    }

    private void applyToDepot(Depot d) {
        ItemStack item = d.held();
        if (item == null) return;
        Applying.Result r = Applying.find(held, item);
        if (r == null) return;
        d.process(1, List.of(new ItemStack(r.output())));
        world().playSound(d.center(), r.wearsTool() ? Sound.ITEM_AXE_STRIP : Sound.ITEM_HONEYCOMB_WAX_ON, 0.8f, 1f);
        if (r.wearsTool()) wear();
        else useOne(null);
    }

    // -------------------------------------------------------------- visuals

    @Override
    protected void createParts() {
        Quaternionf orient = Orient.facing(facing);
        body = new DisplayPart(punch ? "deployer_body_punch" : "deployer_body", orient, false);
        parts.add(body);
        arm = new DisplayPart("deployer_arm", orient, false);
        parts.add(arm);
        // The held item stands upright in the hand, pointing forward like a tool held out.
        Vector3f tip = new Vector3f((float) facing.getModX(), (float) facing.getModY(), (float) facing.getModZ()).mul(0.6f);
        heldPart = DisplayPart.item(held, heldOrient()).scale(0.5f).offset(tip.x, tip.y, tip.z);
        parts.add(heldPart);
    }

    /**
     * Turns the held item so a tool's head points along the facing, handle in
     * the hand. (Drawn in a fixed item display, a tool's head ends up pointing
     * up and towards -X; these turns were checked in the client.)
     */
    private Quaternionf heldOrient() {
        float rad = (float) Math.toRadians(1);
        return switch (facing) {
            case UP -> new Quaternionf().rotationZ(-45 * rad);
            case DOWN -> new Quaternionf().rotationZ(135 * rad);
            case WEST -> new Quaternionf().rotationY(180 * rad).rotateZ(-135 * rad);
            case NORTH -> new Quaternionf().rotationY(90 * rad).rotateZ(-135 * rad);
            case SOUTH -> new Quaternionf().rotationY(-90 * rad).rotateZ(-135 * rad);
            default -> new Quaternionf().rotationZ(-135 * rad);
        };
    }

    @Override
    public void spawnVisuals() {
        super.spawnVisuals();
        phase = Phase.IDLE;
    }

    @Override
    public void onRemoved() {
        stopMining();
        if (held != null) ItemMoves.drop(center(), held);
        for (ItemStack s : extra) ItemMoves.drop(center(), s);
        held = null;
        extra.clear();
    }

    // ---------------------------------------------------------- persistence

    @Override
    public void save(PersistentDataContainer data) {
        if (held != null) data.set(HELD, PersistentDataType.BYTE_ARRAY, held.serializeAsBytes());
        List<byte[]> list = new ArrayList<>();
        for (ItemStack s : extra) list.add(s.serializeAsBytes());
        data.set(EXTRA, PersistentDataType.LIST.byteArrays(), list);
        data.set(PUNCH, PersistentDataType.BOOLEAN, punch);
    }

    @Override
    public void load(PersistentDataContainer data) {
        byte[] bytes = data.get(HELD, PersistentDataType.BYTE_ARRAY);
        held = bytes == null ? null : ItemStack.deserializeBytes(bytes);
        extra.clear();
        List<byte[]> list = data.get(EXTRA, PersistentDataType.LIST.byteArrays());
        if (list != null) for (byte[] b : list) extra.add(ItemStack.deserializeBytes(b));
        punch = Boolean.TRUE.equals(data.get(PUNCH, PersistentDataType.BOOLEAN));
    }

    @Override
    public String detail() {
        String mode = punch ? "Punch mode" : "Use mode";
        if (held == null) return mode + ", empty: right-click it with an item";
        String text = mode + ", holding " + held.getAmount() + "x " + Text.itemName(held);
        if (!extra.isEmpty()) text += " (" + Text.itemName(extra.getFirst()) + " to collect)";
        return text;
    }
}
