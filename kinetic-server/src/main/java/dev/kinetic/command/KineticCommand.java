package dev.kinetic.command;

import dev.kinetic.KineticPlugin;
import dev.kinetic.item.KItem;
import dev.kinetic.listener.ItemMenu;
import dev.kinetic.listener.WrenchHud;
import dev.kinetic.machine.Machine;
import dev.kinetic.machine.MachineType;
import dev.kinetic.machine.Network;
import dev.kinetic.util.Text;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** /kinetic menu | list | pack | give | place | info | stats */
public final class KineticCommand implements BasicCommand {
    private final KineticPlugin plugin;

    public KineticCommand(KineticPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "give" -> give(sender, args);
            case "menu", "items" -> menu(source);
            case "list" -> list(sender);
            case "guide", "book" -> guide(source, args);
            case "ponder" -> ponder(source, args);
            case "pack" -> pack(sender, args);
            case "place" -> place(sender, args);
            case "info" -> info(sender, args);
            case "stats" -> {
                if (!admin(sender)) return;
                sender.sendMessage(Text.prefix().append(Component.text(plugin.machines().all().size()
                        + " machines loaded in " + plugin.machines().networkCount() + " networks")));
            }
            default -> help(sender);
        }
    }

    private boolean admin(CommandSender sender) {
        if (sender.hasPermission("kinetic.admin")) return true;
        sender.sendMessage(Text.prefix().append(Component.text("You don't have permission for that.", NamedTextColor.RED)));
        return false;
    }

    private void help(CommandSender sender) {
        sender.sendMessage(Text.prefix().append(Component.text("Commands:")));
        sender.sendMessage(Component.text(" /kinetic ponder [item]", NamedTextColor.YELLOW).append(Text.info(" - watch how a machine works")));
        sender.sendMessage(Component.text(" /kinetic guide [item]", NamedTextColor.YELLOW).append(Text.info(" - read the guide")));
        sender.sendMessage(Component.text(" /kinetic menu", NamedTextColor.YELLOW).append(Text.info(" - item menu (take items in creative)")));
        sender.sendMessage(Component.text(" /kinetic list", NamedTextColor.YELLOW).append(Text.info(" - every Kinetic item")));
        sender.sendMessage(Component.text(" /kinetic pack", NamedTextColor.YELLOW).append(Text.info(" - re-send the resource pack")));
        if (sender.hasPermission("kinetic.admin")) {
            sender.sendMessage(Component.text(" /kinetic give <item> [amount] [player]", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text(" /kinetic place <machine> <x> <y> <z> [orientation]", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text(" /kinetic info [x y z]", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text(" /kinetic stats", NamedTextColor.YELLOW));
            sender.sendMessage(Component.text(" /kinetic pack status | <player>", NamedTextColor.YELLOW));
        }
        sender.sendMessage(Text.info("Recipes are in the recipe book. Hold a Wrench and look at a machine to see its speed and stress."));
    }

    /** /kinetic place <type> <x> <y> <z> [orientation] [world] */
    private void place(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        if (args.length < 5) {
            sender.sendMessage(Text.prefix().append(Component.text("Usage: /kinetic place <machine> <x> <y> <z> [up|down|north|...|x|y|z] [world]", NamedTextColor.RED)));
            return;
        }
        MachineType type = MachineType.byId(args[1].toLowerCase(Locale.ROOT));
        Block block = block(sender, args, 2, args.length > 6 ? args[6] : null);
        if (type == null || block == null) {
            sender.sendMessage(Text.prefix().append(Component.text("Unknown machine or position.", NamedTextColor.RED)));
            return;
        }
        if (plugin.machines().at(block) != null) plugin.machines().destroy(plugin.machines().at(block));
        BlockFace face = BlockFace.UP;
        if (args.length > 5) {
            String o = args[5].toUpperCase(Locale.ROOT);
            face = switch (o) {
                case "X" -> BlockFace.EAST;
                case "Y" -> BlockFace.UP;
                case "Z" -> BlockFace.SOUTH;
                default -> BlockFace.valueOf(o);
            };
        }
        Machine m = plugin.machines().place(type, block, face, null);
        if (type.orient() == dev.kinetic.machine.OrientKind.PLAYER_HORIZONTAL
                || type.orient() == dev.kinetic.machine.OrientKind.FACING_INTO) {
            m.setFacing(face);
            plugin.machines().reoriented(m);
        }
        sender.sendMessage(Text.prefix().append(Component.text("Placed " + type.id() + " at "
                + block.getX() + " " + block.getY() + " " + block.getZ())));
    }

    /** /kinetic info <x> <y> <z> [world] */
    private void info(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        Block block = args.length >= 4 ? block(sender, args, 1, args.length > 4 ? args[4] : null) : null;
        if (block == null && sender instanceof Player p) block = p.getTargetBlockExact(8);
        Machine m = block == null ? null : plugin.machines().at(block);
        if (m == null) {
            sender.sendMessage(Text.prefix().append(Component.text("No machine there.", NamedTextColor.RED)));
            return;
        }
        Network n = m.network();
        sender.sendMessage(Text.prefix().append(WrenchHud.describe(m)));
        sender.sendMessage(Text.info(" speed=" + m.speed() + " axis=" + m.axis() + " facing=" + m.facing()
                + (n == null ? " network=none" : " state=" + n.state() + " members=" + n.size()
                + " usage=" + Math.round(n.usage()) + " capacity=" + Math.round(n.capacity()))));
    }

    private Block block(CommandSender sender, String[] args, int from, String worldName) {
        try {
            World w = worldName != null ? Bukkit.getWorld(worldName)
                    : sender instanceof Player p ? p.getWorld() : Bukkit.getWorlds().getFirst();
            if (w == null) return null;
            return w.getBlockAt(Integer.parseInt(args[from]), Integer.parseInt(args[from + 1]), Integer.parseInt(args[from + 2]));
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            return null;
        }
    }

    private void list(CommandSender sender) {
        sender.sendMessage(Text.prefix().append(Component.text("Items:")));
        for (KItem item : KItem.values()) {
            sender.sendMessage(Component.text(" " + item.id(), NamedTextColor.YELLOW)
                    .append(Text.info(" - " + item.displayName())));
        }
    }

    /** /kinetic ponder [item | next | replay | close]: watch a machine's scene. */
    private void ponder(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        Player p = source.getExecutor() instanceof Player ex ? ex : sender instanceof Player self ? self : null;
        if (p == null) {
            sender.sendMessage(Text.prefix().append(Component.text("Only players can ponder.", NamedTextColor.RED)));
            return;
        }
        dev.kinetic.ponder.Ponder ponder = dev.kinetic.ponder.Ponder.get();
        String what = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (what) {
            case "" -> dev.kinetic.ponder.PonderMenu.open(p);
            case "next" -> ponder.next(p);
            case "replay" -> ponder.replay(p);
            case "close", "stop" -> ponder.stop(p);
            default -> {
                KItem item = KItem.byId(what);
                if (item == null) {
                    sender.sendMessage(Text.prefix().append(Component.text("Unknown item: " + what + " (see /kinetic list)", NamedTextColor.RED)));
                } else if (!ponder.start(p, item)) {
                    sender.sendMessage(Text.prefix().append(Component.text("No scene for " + item.displayName() + " yet.", NamedTextColor.RED)));
                }
            }
        }
    }

    /** /kinetic guide [item]: opens the guide, or one item's entry. */
    private void guide(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        Player p = source.getExecutor() instanceof Player ex ? ex : sender instanceof Player self ? self : null;
        if (p == null) {
            sender.sendMessage(Text.prefix().append(Component.text("Only players can read the guide.", NamedTextColor.RED)));
            return;
        }
        KItem item = null;
        if (args.length > 1) {
            item = KItem.byId(args[1]);
            if (item == null) {
                sender.sendMessage(Text.prefix().append(Component.text("Unknown item: " + args[1] + " (see /kinetic list)", NamedTextColor.RED)));
                return;
            }
        }
        if (!dev.kinetic.listener.GuideListener.open(p, item)) {
            sender.sendMessage(Text.prefix().append(Component.text("The guide has no page for " + item.displayName() + ".", NamedTextColor.RED)));
        }
    }

    private void menu(CommandSourceStack source) {
        CommandSender sender = source.getSender();
        Player p = source.getExecutor() instanceof Player ex ? ex : sender instanceof Player self ? self : null;
        if (p == null) {
            sender.sendMessage(Text.prefix().append(Component.text("Only players can open the menu.", NamedTextColor.RED)));
            return;
        }
        ItemMenu.open(p);
    }

    private void pack(CommandSender sender, String[] args) {
        if (args.length > 1 && args[1].equalsIgnoreCase("status")) {
            if (!admin(sender)) return;
            sender.sendMessage(Text.prefix().append(Component.text("Resource pack " + plugin.pack().describe())));
            for (Player p : Bukkit.getOnlinePlayers()) {
                String url = plugin.pack().lastUrl(p);
                sender.sendMessage(Text.info(" " + p.getName() + ": " + (url == null ? "not sent" : url)));
            }
            return;
        }
        Player target = sender instanceof Player p ? p : null;
        if (args.length > 1 && admin(sender)) target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(Text.prefix().append(Component.text("Who should get the pack?", NamedTextColor.RED)));
            return;
        }
        plugin.pack().send(target);
        String url = plugin.pack().lastUrl(target);
        if (url != null) sender.sendMessage(Text.prefix().append(Text.info("Sent the resource pack (" + url + ")")));
    }

    private void give(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        if (args.length < 2) {
            sender.sendMessage(Text.prefix().append(Component.text("Usage: /kinetic give <item|all> [amount] [player]", NamedTextColor.RED)));
            return;
        }
        int amount = 1;
        if (args.length > 2) {
            try {
                amount = Math.max(1, Math.min(6400, Integer.parseInt(args[2])));
            } catch (NumberFormatException e) {
                sender.sendMessage(Text.prefix().append(Component.text("Not a number: " + args[2], NamedTextColor.RED)));
                return;
            }
        }
        Player target = args.length > 3 ? Bukkit.getPlayerExact(args[3]) : sender instanceof Player p ? p : null;
        if (target == null) {
            sender.sendMessage(Text.prefix().append(Component.text("No such player.", NamedTextColor.RED)));
            return;
        }
        if (args[1].equalsIgnoreCase("guide")) {
            target.getInventory().addItem(dev.kinetic.item.Guide.stack()).values()
                    .forEach(s -> target.getWorld().dropItem(target.getLocation(), s));
            sender.sendMessage(Text.prefix().append(Component.text("Gave " + target.getName() + " the guide")));
            return;
        }
        List<KItem> items = new ArrayList<>();
        if (args[1].equalsIgnoreCase("all")) items.addAll(Arrays.asList(KItem.values()));
        else {
            KItem item = KItem.byId(args[1]);
            if (item == null) {
                sender.sendMessage(Text.prefix().append(Component.text("Unknown item: " + args[1] + " (see /kinetic list)", NamedTextColor.RED)));
                return;
            }
            items.add(item);
        }
        for (KItem item : items) {
            int left = amount;
            while (left > 0) {
                ItemStack stack = item.stack();
                int n = Math.min(left, stack.getMaxStackSize());
                stack.setAmount(n);
                left -= n;
                target.getInventory().addItem(stack).values().forEach(s -> target.getWorld().dropItem(target.getLocation(), s));
            }
        }
        sender.sendMessage(Text.prefix().append(Component.text("Gave " + target.getName() + " "
                + (items.size() == 1 ? amount + "x " + items.getFirst().displayName() : "every item"))));
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        boolean admin = source.getSender().hasPermission("kinetic.admin");
        if (args.length <= 1) {
            List<String> subs = new ArrayList<>(List.of("ponder", "guide", "menu", "list", "pack", "help"));
            if (admin) subs.addAll(List.of("give", "stats", "place", "info"));
            return filter(subs, args.length == 0 ? "" : args[0]);
        }
        if (args[0].equalsIgnoreCase("pack") && admin && args.length == 2) {
            List<String> opts = new ArrayList<>(List.of("status"));
            opts.addAll(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList());
            return filter(opts, args[1]);
        }
        if (args[0].equalsIgnoreCase("ponder") && args.length == 2) {
            List<String> opts = new ArrayList<>(List.of("next", "replay", "close"));
            for (KItem item : KItem.values()) opts.add(item.id());
            return filter(opts, args[1]);
        }
        if (args[0].equalsIgnoreCase("guide") && args.length == 2) {
            return filter(Arrays.stream(KItem.values()).map(KItem::id).toList(), args[1]);
        }
        if (args[0].equalsIgnoreCase("place") && admin && args.length == 2) {
            return filter(Arrays.stream(MachineType.values()).map(MachineType::id).toList(), args[1]);
        }
        if (args[0].equalsIgnoreCase("give") && admin) {
            if (args.length == 2) {
                List<String> ids = new ArrayList<>(List.of("all", "guide"));
                for (KItem item : KItem.values()) ids.add(item.id());
                return filter(ids, args[1]);
            }
            if (args.length == 3) return List.of("1", "16", "64");
            if (args.length == 4) return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), args[3]);
        }
        return List.of();
    }

    private static List<String> filter(Collection<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(p)).toList();
    }
}
