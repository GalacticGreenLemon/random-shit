package dev.kinetic.pack;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.kinetic.KineticPlugin;
import io.papermc.paper.connection.PlayerConnection;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds the resource pack from the plugin jar and pushes it to players when
 * they join. By default the plugin also serves the zip over a tiny HTTP server,
 * so nothing has to be uploaded anywhere.
 */
public final class PackServer implements Listener {
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("kinetic-resource-pack".getBytes());

    private final KineticPlugin plugin;
    private byte[] zip;
    private String sha1;
    private HttpServer http;
    private ExecutorService executor;
    private String mode;
    private int port;
    private String publicAddress;
    private String externalUrl;
    private boolean required;
    private Component prompt;

    public PackServer(KineticPlugin plugin) {
        this.plugin = plugin;
    }

    public void start(File pluginJar) {
        FileConfiguration cfg = plugin.getConfig();
        mode = cfg.getString("resource-pack.mode", "self-host");
        port = cfg.getInt("resource-pack.port", 8163);
        publicAddress = cfg.getString("resource-pack.public-address", "auto");
        externalUrl = cfg.getString("resource-pack.external-url", "");
        required = cfg.getBoolean("resource-pack.required", true);
        prompt = Component.text(cfg.getString("resource-pack.prompt", "This server adds machines with a small resource pack."),
                NamedTextColor.GOLD);
        try {
            zip = buildZip(pluginJar);
            sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(zip));
            File out = new File(plugin.getDataFolder(), "kinetic-pack.zip");
            Files.write(out.toPath(), zip);
            plugin.getLogger().info("Resource pack built (" + zip.length / 1024 + " KiB, sha1 " + sha1 + "), saved to " + out.getPath());
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Could not build the resource pack", e);
            return;
        }
        if (mode.equalsIgnoreCase("self-host")) startHttp(cfg.getString("resource-pack.bind-address", "0.0.0.0"));
    }

    private void startHttp(String bind) {
        try {
            http = HttpServer.create(new InetSocketAddress(bind, port), 0);
            http.createContext("/", this::handle);
            executor = Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "Kinetic-PackServer");
                t.setDaemon(true);
                return t;
            });
            http.setExecutor(executor);
            http.start();
            plugin.getLogger().info("Serving the resource pack on port " + port
                    + ". Make sure players can reach this port (open it like the game port).");
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not start the resource pack web server on port " + port
                    + ". Change resource-pack.port or use resource-pack.mode: external.", e);
        }
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            String path = ex.getRequestURI().getPath();
            if (!path.endsWith(".zip") || zip == null) {
                ex.sendResponseHeaders(404, -1);
                return;
            }
            ex.getResponseHeaders().add("Content-Type", "application/zip");
            ex.sendResponseHeaders(200, zip.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(zip);
            }
        }
    }

    public void stop() {
        if (http != null) http.stop(0);
        if (executor != null) executor.shutdownNow();
    }

    private static byte[] buildZip(File jar) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (JarFile jf = new JarFile(jar); ZipOutputStream zos = new ZipOutputStream(bytes)) {
            List<JarEntry> entries = new ArrayList<>();
            Enumeration<JarEntry> en = jf.entries();
            while (en.hasMoreElements()) {
                JarEntry e = en.nextElement();
                if (e.getName().startsWith("pack/") && !e.isDirectory()) entries.add(e);
            }
            entries.sort((a, b) -> a.getName().compareTo(b.getName()));
            for (JarEntry e : entries) {
                ZipEntry out = new ZipEntry(e.getName().substring("pack/".length()));
                out.setTime(0); // stable hash between restarts
                zos.putNextEntry(out);
                zos.write(jf.getInputStream(e).readAllBytes());
                zos.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private String urlFor(Player player) {
        if (mode.equalsIgnoreCase("external")) return externalUrl;
        String host = publicAddress;
        if (host == null || host.isBlank() || host.equalsIgnoreCase("auto")) {
            host = null;
            if (player.getConnection() instanceof PlayerConnection pc && pc.getVirtualHost() != null) {
                host = pc.getVirtualHost().getHostString();
            }
            if (host == null || host.isBlank()) host = plugin.getServer().getIp();
            if (host == null || host.isBlank()) host = "localhost";
        }
        if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
        return "http://" + host + ":" + port + "/kinetic-" + sha1.substring(0, 8) + ".zip";
    }

    public void send(Player player) {
        if (zip == null || mode.equalsIgnoreCase("off")) return;
        String url = urlFor(player);
        if (url == null || url.isBlank()) {
            plugin.getLogger().warning("resource-pack.mode is external but external-url is empty");
            return;
        }
        String hash = mode.equalsIgnoreCase("external") ? plugin.getConfig().getString("resource-pack.external-sha1", sha1) : sha1;
        ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), hash == null ? "" : hash);
        player.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(info)
                .required(required)
                .replace(false)
                .prompt(prompt)
                .build());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        send(e.getPlayer());
    }
}
