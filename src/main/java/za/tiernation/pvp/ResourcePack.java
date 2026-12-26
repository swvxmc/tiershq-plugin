package za.tiernation.pvp;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/**
 * The TiersHQ resource pack (rank badge pictures). It's served from the Minecraft port itself: a connection that starts with
 * "GET " is answered as a web request, everything else carries on as Minecraft. So players download it through the same relay
 * they play through, with no extra port to open. Players who decline it (or can't load it) see the text badges instead.
 */
final class ResourcePack implements Listener {
    private static final String PATH = "/tiershq-pack.zip", HANDLER = "tn_pack_http";
    private static final String[] FILES = {"pack.mcmeta", "assets/tiershq/font/badges.json",
        "assets/tiershq/textures/badge/owner.png", "assets/tiershq/textures/badge/co_owner.png", "assets/tiershq/textures/badge/sr_admin.png", "assets/tiershq/textures/badge/admin.png",
        "assets/tiershq/textures/badge/jr_admin.png", "assets/tiershq/textures/badge/sr_mod.png", "assets/tiershq/textures/badge/mod.png", "assets/tiershq/textures/badge/jr_mod.png",
        "assets/tiershq/textures/badge/helper.png", "assets/tiershq/textures/badge/builder.png", "assets/tiershq/textures/badge/media.png", "assets/tiershq/textures/badge/mvp.png",
        "assets/tiershq/textures/badge/vip.png", "assets/tiershq/textures/badge/player.png", "assets/tiershq/textures/badge/logo.png"};
    private final TierNationPvP plugin; private byte[] zip; private String sha1; private UUID id; private boolean served;
    /** Players whose game loaded the pack: they see picture badges. */
    final Set<UUID> loaded = ConcurrentHashMap.newKeySet();

    ResourcePack(TierNationPvP plugin) { this.plugin = plugin; }

    boolean enabled() { return plugin.getConfig().getBoolean("resource-pack.enabled", true) && zip != null; }
    boolean has(Player viewer) { return viewer != null && loaded.contains(viewer.getUniqueId()); }

    void start() {
        if (!plugin.getConfig().getBoolean("resource-pack.enabled", true)) return;
        try { build(); } catch (Exception e) { plugin.getLogger().log(Level.WARNING, "Resource pack couldn't be built; text badges only.", e); return; }
        try { hook(); served = true; } catch (Throwable t) { plugin.getLogger().log(Level.WARNING, "Couldn't serve the resource pack on the game port (" + t + "); set resource-pack.url to a web address that has it.", t); }
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info("Resource pack ready (" + zip.length / 1024 + " KB" + (served ? ", served on the game port at " + PATH : "") + "): " + url());
    }

    private String url() { return plugin.getConfig().getString("resource-pack.url", "http://" + plugin.getConfig().getString("address", "tiershq.duckdns.org") + ":25565" + PATH); }

    private void build() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bytes)) {
            for (String f : FILES) try (InputStream in = plugin.getResource("pack/" + f)) {
                if (in == null) throw new IllegalStateException("missing pack/" + f);
                ZipEntry e = new ZipEntry(f); e.setTime(0); z.putNextEntry(e); in.transferTo(z); z.closeEntry();
            }
        }
        zip = bytes.toByteArray();
        sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(zip));
        id = UUID.nameUUIDFromBytes(("tiershq-pack-" + sha1).getBytes(StandardCharsets.UTF_8));
    }

    @EventHandler public void join(PlayerJoinEvent e) {
        if (!enabled()) return; Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline()) send(p); }, 20);
    }
    void send(Player p) {
            p.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(ResourcePackInfo.resourcePackInfo(id, URI.create(url()), sha1))
                .required(plugin.getConfig().getBoolean("resource-pack.required", false)).replace(false)
                .prompt(Component.text("TiersHQ rank badges (tiny download)", NamedTextColor.GOLD)).build());
    }
    @EventHandler public void status(PlayerResourcePackStatusEvent e) {
        if (id != null && e.getID() != null && !id.equals(e.getID())) return; Player p = e.getPlayer();
        if (e.getStatus() != PlayerResourcePackStatusEvent.Status.ACCEPTED && e.getStatus() != PlayerResourcePackStatusEvent.Status.DOWNLOADED) plugin.getLogger().info("Badge pack for " + p.getName() + ": " + e.getStatus().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> { loaded.add(p.getUniqueId()); plugin.retagFor(p); }
            case DECLINED -> { if (loaded.remove(p.getUniqueId())) plugin.retagFor(p);
                // No prompt at all means the game's own setting for this server says no to server packs.
                p.sendMessage(Component.text("Your game turned down the TiersHQ badge pack. ", NamedTextColor.YELLOW).append(Component.text("To get it: Multiplayer > click TiersHQ > Edit > Server Resource Packs: Enabled (or Prompt) > Done, then rejoin or type /badges.", NamedTextColor.GRAY))); }
            case FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> { if (loaded.remove(p.getUniqueId())) plugin.retagFor(p);
                p.sendMessage(Component.text("The badge pack didn't load (" + e.getStatus().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ') + "). Type /badges to try again.", NamedTextColor.YELLOW)); }
            default -> {}
        }
    }
    @EventHandler public void quit(PlayerQuitEvent e) { loaded.remove(e.getPlayer().getUniqueId()); }

    // ---- serving the pack on the Minecraft port (reflection, so the plugin builds against the plain Paper API) ----

    private void hook() throws Exception {
        Class<?> holder = Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder"), listener = Class.forName("io.papermc.paper.network.ChannelInitializeListener");
        Object l = Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener}, (self, m, a) -> switch (m.getName()) {
            case "afterInitChannel" -> { inject(a[0]); yield null; }
            case "hashCode" -> System.identityHashCode(self); case "equals" -> self == a[0]; case "toString" -> "TiersHQ pack server"; default -> null; });
        holder.getMethod("addListener", Key.class, listener).invoke(null, Key.key("tiernation", "pack_http"), l);
    }
    void stop() { try { Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder").getMethod("removeListener", Key.class).invoke(null, Key.key("tiernation", "pack_http")); } catch (Throwable ignored) {} }

    private void inject(Object channel) {
        try {
            Object pipeline = pub(channel.getClass(), "pipeline").invoke(channel);
            ClassLoader cl = channel.getClass().getClassLoader();
            Class<?> inbound = Class.forName("io.netty.channel.ChannelInboundHandler", false, cl), handlerType = Class.forName("io.netty.channel.ChannelHandler", false, cl);
            Object h = Proxy.newProxyInstance(inbound.getClassLoader(), new Class<?>[]{inbound}, new Http());
            pub(pipeline.getClass(), "addFirst", String.class, handlerType).invoke(pipeline, HANDLER, h);
        } catch (Throwable t) { plugin.getLogger().log(Level.FINE, "pack http inject", t); }
    }

    /** Looks at the first bytes of each new connection once. */
    private final class Http implements InvocationHandler {
        @Override public Object invoke(Object self, Method m, Object[] a) throws Throwable {
            String n = m.getName();
            switch (n) {
                case "hashCode": return System.identityHashCode(self);
                case "equals": return self == a[0];
                case "toString": return "TiersHQ pack server";
                case "handlerAdded": case "handlerRemoved": return null;
                case "exceptionCaught": call(a[0], "fireExceptionCaught", new Class<?>[]{Throwable.class}, a[1]); return null;
                case "userEventTriggered": call(a[0], "fireUserEventTriggered", new Class<?>[]{Object.class}, a[1]); return null;
                case "channelRead": read(a[0], a[1]); return null;
                default:
                    if (n.startsWith("channel")) call(a[0], "fire" + Character.toUpperCase(n.charAt(0)) + n.substring(1), new Class<?>[0]);
                    return null;
            }
        }
        private void read(Object ctx, Object msg) throws Throwable {
            Object pipeline = call(ctx, "pipeline", new Class<?>[0]);
            byte[] head = null;
            Class<?> buf = msg.getClass();
            if (has(buf, "readableBytes")) {
                int n = (int) pub(buf, "readableBytes").invoke(msg), at = (int) pub(buf, "readerIndex").invoke(msg);
                if (n >= 4) { head = new byte[Math.min(n, 2048)]; pub(buf, "getBytes", int.class, byte[].class).invoke(msg, at, head); }
            }
            if (head == null || !new String(head, 0, 4, StandardCharsets.US_ASCII).equals("GET ")) { // Minecraft: step aside for good
                call(pipeline, "remove", new Class<?>[]{String.class}, HANDLER);
                call(ctx, "fireChannelRead", new Class<?>[]{Object.class}, msg); return;
            }
            try { pub(buf, "release").invoke(msg); } catch (Throwable ignored) {}
            String line = new String(head, StandardCharsets.US_ASCII).split("\r?\n", 2)[0];
            String path = line.split(" ").length > 1 ? line.split(" ")[1] : "/"; int q = path.indexOf('?'); if (q >= 0) path = path.substring(0, q);
            byte[] body = PATH.equals(path) && zip != null ? zip : "Not found".getBytes(StandardCharsets.US_ASCII);
            String status = body == zip ? "200 OK" : "404 Not Found", type = body == zip ? "application/zip" : "text/plain";
            byte[] hdr = ("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length + "\r\nConnection: close\r\nCache-Control: no-cache\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
            if (body == zip) plugin.getLogger().info("Badge pack downloaded by " + remote(ctx));
            Object alloc = call(ctx, "alloc", new Class<?>[0]);
            Object out = pub(alloc.getClass(), "buffer", int.class).invoke(alloc, hdr.length + body.length);
            pub(out.getClass(), "writeBytes", byte[].class).invoke(out, (Object) hdr); pub(out.getClass(), "writeBytes", byte[].class).invoke(out, (Object) body);
            Object future = call(ctx, "writeAndFlush", new Class<?>[]{Object.class}, out);
            ClassLoader cl = ctx.getClass().getClassLoader();
            Class<?> listener = Class.forName("io.netty.channel.ChannelFutureListener", false, cl), generic = Class.forName("io.netty.util.concurrent.GenericFutureListener", false, cl);
            Object close = listener.getField("CLOSE").get(null);
            pub(future.getClass(), "addListener", generic).invoke(future, close);
        }
    }

    private static String remote(Object ctx) { try { Object ch = call(ctx, "channel", new Class<?>[0]); return String.valueOf(call(ch, "remoteAddress", new Class<?>[0])); } catch (Throwable t) { return "someone"; } }
    private static boolean has(Class<?> c, String name) { try { pub(c, name); return true; } catch (NoSuchMethodException e) { return false; } }
    private static Object call(Object target, String name, Class<?>[] types, Object... args) throws Throwable {
        try { return pub(target.getClass(), name, types).invoke(target, args); } catch (InvocationTargetException e) { throw e.getCause(); }
    }
    /** A public way in to the method (netty's implementation classes aren't public, their interfaces and base classes are). */
    private static Method pub(Class<?> c, String name, Class<?>... types) throws NoSuchMethodException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            if (Modifier.isPublic(k.getModifiers())) try { Method m = k.getMethod(name, types); try { m.setAccessible(true); } catch (RuntimeException ignored) {} return m; } catch (NoSuchMethodException ignored) {}
            for (Class<?> i : k.getInterfaces()) { Method m = viaInterface(i, name, types); if (m != null) return m; }
        }
        throw new NoSuchMethodException(c.getName() + "." + name);
    }
    private static Method viaInterface(Class<?> i, String name, Class<?>[] types) {
        if (Modifier.isPublic(i.getModifiers())) try { return i.getMethod(name, types); } catch (NoSuchMethodException ignored) {}
        for (Class<?> s : i.getInterfaces()) { Method m = viaInterface(s, name, types); if (m != null) return m; }
        return null;
    }
}
