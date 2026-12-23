package za.tiernation.pvp;

import io.netty.buffer.*;
import io.netty.channel.*;
import java.lang.reflect.Proxy;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.*;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Hands out the texture pack over the Minecraft port itself, so no second port, website or relay rule is needed.
 * A connection that starts with "GE" is a download. A Minecraft connection never starts that way, and is passed on untouched.
 */
final class PackServer {
    private static final Key NAME = Key.key("tiernation", "pack");
    private final byte[] zip; private final String sha1, path; private final TierNationPvP plugin; private boolean open;

    PackServer(TierNationPvP plugin) throws Exception {
        this.plugin = plugin;
        try (var in = plugin.getResource("pack.zip")) { zip = Objects.requireNonNull(in, "pack.zip").readAllBytes(); }
        sha1 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(zip)); path = "/tiernation-" + sha1.substring(0, 12) + ".zip";
        Class<?> holder = Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder"), type = Class.forName("io.papermc.paper.network.ChannelInitializeListener");
        Object listener = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> switch (method.getName()) {
            case "afterInitChannel" -> { ((Channel) args[0]).pipeline().addFirst("tn_pack", new Download()); yield null; }
            case "equals" -> self == args[0]; case "hashCode" -> 1; case "toString" -> "TierNation pack"; default -> null; });
        holder.getMethod("addListener", Key.class, type).invoke(null, NAME, listener); open = true;
    }
    void close() { if (open) try { open = false; Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder").getMethod("removeListener", Key.class).invoke(null, NAME); } catch (ReflectiveOperationException ignored) {} }

    /** Offers the pack at the same address the player used to join. */
    void offer(Player p) {
        String set = plugin.getConfig().getString("pack.address", ""); InetSocketAddress used = p.getVirtualHost();
        String host = used == null ? "" : used.getHostString().split("\0")[0].replaceAll("\\.$", ""); int port = used == null ? 25565 : used.getPort();
        String at = set != null && !set.isBlank() ? set : host.matches("[A-Za-z0-9.-]{1,120}") ? host + ":" + port : null; if (at == null) return;
        p.sendResourcePacks(ResourcePackRequest.resourcePackRequest().packs(ResourcePackInfo.resourcePackInfo(UUID.nameUUIDFromBytes(sha1.getBytes(StandardCharsets.UTF_8)), URI.create("http://" + at + path), sha1))
            .replace(true).required(false).prompt(Component.text("Rank badges and the scrolling tier animation. It is small and only changes TierNation text.")).build());
    }

    private final class Download extends ChannelInboundHandlerAdapter {
        @Override public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
            if (!(message instanceof ByteBuf in) || in.readableBytes() < 2 || in.getByte(in.readerIndex()) != 'G' || in.getByte(in.readerIndex() + 1) != 'E') { ctx.pipeline().remove(this); ctx.fireChannelRead(message); return; }
            String first = in.toString(in.readerIndex(), Math.min(200, in.readableBytes()), StandardCharsets.US_ASCII).split("\r\n", 2)[0]; in.release();
            boolean ok = first.startsWith("GET " + path + " "); byte[] body = ok ? zip : "Not found".getBytes(StandardCharsets.US_ASCII);
            String head = "HTTP/1.1 " + (ok ? "200 OK" : "404 Not Found") + "\r\nContent-Type: " + (ok ? "application/zip" : "text/plain") + "\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
            ctx.writeAndFlush(Unpooled.wrappedBuffer(head.getBytes(StandardCharsets.US_ASCII), body)).addListener(ChannelFutureListener.CLOSE);
        }
    }
}
