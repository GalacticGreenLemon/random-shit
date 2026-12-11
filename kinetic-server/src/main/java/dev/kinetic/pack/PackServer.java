package dev.kinetic.pack;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.kinetic.KineticPlugin;
import dev.kinetic.util.Text;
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
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds the resource pack from the plugin jar and pushes it to players when
 * they join. By default the zip is served on the game port itself (see
 * {@link GamePortHttp}), so nothing has to be uploaded and no extra port has to
 * be opened.
 */
public final class PackServer implements Listener {
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("kinetic-resource-pack".getBytes());

    /** How the pack ends up being served. */
    private enum Serving { GAME_PORT, SEPARATE_PORT, EXTERNAL, OFF }

    private final KineticPlugin plugin;
    private final Map<UUID, String> sentUrls = new ConcurrentHashMap<>();
    private volatile byte[] zip;
    private volatile String sha1;
    private Serving serving = Serving.OFF;
    private HttpServer http;
    private ExecutorService executor;
    private boolean gamePortInstalled;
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
        String mode = cfg.getString("resource-pack.mode", "auto").toLowerCase(Locale.ROOT);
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

        switch (mode) {
            case "off" -> serving = Serving.OFF;
            case "external" -> {
                serving = Serving.EXTERNAL;
                if (externalUrl == null || externalUrl.isBlank()) {
                    plugin.getLogger().warning("resource-pack.mode is external but external-url is empty: no pack will be sent.");
                }
            }
            case "self-host", "separate-port" -> {
                if (startHttp(cfg.getString("resource-pack.bind-address", "0.0.0.0"))) serving = Serving.SEPARATE_PORT;
            }
            case "same-port", "game-port" -> {
                if (installGamePort()) serving = Serving.GAME_PORT;
            }
            default -> { // auto
                if (!mode.equals("auto")) plugin.getLogger().warning("Unknown resource-pack.mode '" + mode + "', using auto.");
                if (installGamePort()) serving = Serving.GAME_PORT;
                else if (startHttp(cfg.getString("resource-pack.bind-address", "0.0.0.0"))) serving = Serving.SEPARATE_PORT;
            }
        }
        if (serving == Serving.GAME_PORT) selfTest();
    }

    private boolean installGamePort() {
        try {
            GamePortHttp.install(new GamePortHttp.Content() {
                @Override
                public byte[] zip() {
                    return zip;
                }

                @Override
                public String path() {
                    return packPath();
                }
            }, this::logRequest);
            gamePortInstalled = true;
            plugin.getLogger().info("Serving the resource pack on the game port (" + plugin.getServer().getPort()
                    + "). No extra port needs to be opened.");
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not serve the resource pack on the game port; "
                    + "falling back to a separate port if allowed by resource-pack.mode", e);
            return false;
        }
    }

    private boolean startHttp(String bind) {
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
                    + ". Players must be able to reach this port: open/forward it like the game port.");
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not start the resource pack web server on port " + port
                    + ". Change resource-pack.port or use resource-pack.mode: auto.", e);
            return false;
        }
    }

    /**
     * Fetches the pack from our own game port once the server is up, so the
     * console says straight away whether serving works on this machine.
     */
    private void selfTest() {
        plugin.getServer().getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            String ip = plugin.getServer().getIp();
            String host = ip == null || ip.isBlank() || ip.equals("0.0.0.0") ? "127.0.0.1" : ip;
            int gamePort = plugin.getServer().getPort();
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(host, gamePort), 3000);
                socket.setSoTimeout(5000);
                OutputStream out = socket.getOutputStream();
                out.write(("GET " + packPath() + " HTTP/1.1\r\nHost: " + host + "\r\nUser-Agent: KineticServer self-test\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII));
                out.flush();
                byte[] response = readAll(socket.getInputStream());
                int split = indexOf(response, "\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                String status = new String(response, 0, Math.max(0, Math.min(response.length, 15)), StandardCharsets.US_ASCII);
                if (split < 0 || !status.startsWith("HTTP/1.1 200")) {
                    plugin.getLogger().warning("Resource pack self-test got an unexpected answer from " + host + ":" + gamePort
                            + " (" + status.trim() + "). Players may not get textures.");
                    return;
                }
                byte[] body = java.util.Arrays.copyOfRange(response, split + 4, response.length);
                String got = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(body));
                if (got.equals(sha1)) {
                    plugin.getLogger().info("Resource pack self-test passed: the game port serves the pack.");
                } else {
                    plugin.getLogger().warning("Resource pack self-test downloaded a different file (sha1 " + got + ").");
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Resource pack self-test could not reach " + host + ":" + gamePort + ": " + e);
            }
        }, 40L);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static int indexOf(byte[] data, byte[] needle) {
        outer:
        for (int i = 0; i <= data.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (data[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            String path = ex.getRequestURI().getPath();
            logRequest(ex.getRemoteAddress(), path);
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

    private void logRequest(SocketAddress from, String path) {
        String who = from instanceof InetSocketAddress isa ? isa.getAddress().getHostAddress() : String.valueOf(from);
        if (path.equals(packPath())) plugin.getLogger().info("Resource pack downloaded by " + who);
        else plugin.getLogger().fine("Ignored web request for " + path + " from " + who);
    }

    public void stop() {
        if (gamePortInstalled) GamePortHttp.uninstall();
        if (http != null) http.stop(0);
        if (executor != null) executor.shutdownNow();
    }

    private String packPath() {
        return "/kinetic-" + (sha1 == null ? "pack" : sha1.substring(0, 8)) + ".zip";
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

    /**
     * The address players download from. "auto" reuses the address the player
     * joined with (see {@link JoinAddress}), the one address we know reaches
     * this server from their side.
     */
    private String urlFor(Player player) {
        if (serving == Serving.EXTERNAL) return externalUrl;
        int defaultPort = serving == Serving.GAME_PORT ? plugin.getServer().getPort() : port;
        JoinAddress addr = null;
        if (publicAddress != null && !publicAddress.isBlank() && !publicAddress.equalsIgnoreCase("auto")) {
            addr = JoinAddress.splitHostPort(publicAddress.trim(), defaultPort);
        } else if (player.getConnection() instanceof PlayerConnection pc && pc.getVirtualHost() != null) {
            InetSocketAddress vh = pc.getVirtualHost();
            addr = JoinAddress.parse(vh.getHostString(), vh.getPort() > 0 ? vh.getPort() : defaultPort);
        }
        if (addr == null || addr.host().isBlank()) {
            String ip = plugin.getServer().getIp();
            addr = new JoinAddress(ip == null || ip.isBlank() ? "localhost" : ip, defaultPort);
        }
        // The separate web server only ever listens on its own port.
        if (serving == Serving.SEPARATE_PORT) addr = new JoinAddress(addr.host(), port);
        return "http://" + addr.authority() + packPath();
    }

    public void send(Player player) {
        if (zip == null || serving == Serving.OFF) return;
        String url = urlFor(player);
        if (url == null || url.isBlank()) return;
        String hash = serving == Serving.EXTERNAL ? plugin.getConfig().getString("resource-pack.external-sha1", "") : sha1;
        ResourcePackInfo info;
        try {
            info = ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), hash == null ? "" : hash);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Bad resource pack URL " + url + ": " + e.getMessage());
            return;
        }
        sentUrls.put(player.getUniqueId(), url);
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

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        sentUrls.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        if (!PACK_ID.equals(e.getID())) return;
        Player p = e.getPlayer();
        String url = sentUrls.getOrDefault(p.getUniqueId(), "?");
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> plugin.getLogger().info(p.getName() + " loaded the resource pack.");
            case FAILED_DOWNLOAD, INVALID_URL -> {
                plugin.getLogger().warning(p.getName() + " could not download the resource pack from " + url
                        + " (" + e.getStatus() + "). Machines will look like purple and black cubes for them. "
                        + "If the address is wrong, set resource-pack.public-address in config.yml.");
                p.sendMessage(Text.prefix().append(Component.text(
                        "Your game couldn't download the machine textures from " + url
                                + ". Tell an admin; /kinetic pack tries again.", NamedTextColor.RED)));
            }
            case FAILED_RELOAD -> {
                plugin.getLogger().warning(p.getName() + "'s game downloaded the resource pack but failed to apply it.");
                p.sendMessage(Text.prefix().append(Component.text(
                        "Your game failed to apply the machine textures. Try /kinetic pack.", NamedTextColor.RED)));
            }
            case DECLINED -> {
                plugin.getLogger().info(p.getName() + " declined the resource pack.");
                if (!required) {
                    p.sendMessage(Text.prefix().append(Component.text(
                            "Without the resource pack machines look like purple and black cubes. /kinetic pack to get it.",
                            NamedTextColor.YELLOW)));
                }
            }
            default -> {
            }
        }
    }

    /** One line for /kinetic pack status. */
    public String describe() {
        return switch (serving) {
            case GAME_PORT -> "served on the game port (" + plugin.getServer().getPort() + ")";
            case SEPARATE_PORT -> "served on port " + port;
            case EXTERNAL -> "external: " + externalUrl;
            case OFF -> zip == null ? "not built (see console)" : "off";
        } + (sha1 == null ? "" : ", sha1 " + sha1);
    }

    public String lastUrl(Player player) {
        return sentUrls.get(player.getUniqueId());
    }
}
