package za.tiernation.pvp;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Minecraft clients never animate a mannequin's arm swing (only players run the swing timer), so bots looked frozen when they hit.
 * This shows marked bot mannequins to each client as player-type entities: the server keeps the mannequin (physics, hitbox, damage),
 * and only the spawn packet is rewritten (plus a hidden, unlisted player-info entry before it). Swings, hurt flashes, equipment and
 * movement then animate like a real player. Done with reflection so the plugin still builds against the plain Paper API; if anything
 * doesn't line up on a future server version it switches itself off and the bots simply stay mannequins.
 */
final class Avatars {
    private record Info(UUID uuid, String name, Entity entity) {}
    private static final Map<Integer, Info> MARKED = new ConcurrentHashMap<>();
    private static final String HANDLER = "tn_avatars";
    private static final int LAST_SHARED_DATA = 16; // entity 0-7, living 8-14, avatar 15-16; above that player and mannequin data differ
    private static volatile boolean broken;
    private static Plugin plugin;

    // reflection, filled by setup()
    private static Class<?> addCls, dataCls, removeCls, bundleCls, outHandler;
    private static Constructor<?> addNew, dataNew, bundleNew, infoNew, entryNew, profileNew, infoRemoveNew;
    private static Method addId, addUuid, addType, addX, addY, addZ, addXRot, addYRot, addHead, addData, addMove, dataId, dataItems, valueId, removeIds, subPackets, getHandle;
    private static Object typePlayer, typeMannequin, survival, addPlayerActions;
    private static Field playerConn, conn, channel;

    private Avatars() {}

    static void start(Plugin p) {
        plugin = p;
        try { setup(); } catch (Throwable t) { off("setup", t); return; }
        for (Player pl : p.getServer().getOnlinePlayers()) inject(pl);
        p.getServer().getScheduler().runTaskTimer(p, () -> MARKED.values().removeIf(i -> !i.entity().isValid()), 600, 600);
    }

    static void stop() { if (plugin != null) for (Player pl : plugin.getServer().getOnlinePlayers()) eject(pl); }

    /** Call inside the spawn consumer (the spawn packet goes out during spawn()), after the custom name is set. */
    static void mark(Mannequin m) {
        if (broken) return;
        String name = m.customName() == null ? "Training Bot" : PlainTextComponentSerializer.plainText().serialize(m.customName()).strip();
        if (name.isEmpty()) name = "Training Bot";
        if (name.length() > 16) name = name.substring(0, 16);
        MARKED.put(m.getEntityId(), new Info(m.getUniqueId(), name, m));
    }

    private static void setup() throws Exception {
        String g = "net.minecraft.network.protocol.game.";
        addCls = Class.forName(g + "ClientboundAddEntityPacket"); dataCls = Class.forName(g + "ClientboundSetEntityDataPacket");
        removeCls = Class.forName(g + "ClientboundRemoveEntitiesPacket"); bundleCls = Class.forName(g + "ClientboundBundlePacket");
        Class<?> info = Class.forName(g + "ClientboundPlayerInfoUpdatePacket"), action = Class.forName(g + "ClientboundPlayerInfoUpdatePacket$Action"),
            entry = Class.forName(g + "ClientboundPlayerInfoUpdatePacket$Entry"), infoRemove = Class.forName(g + "ClientboundPlayerInfoRemovePacket"),
            entityType = Class.forName("net.minecraft.world.entity.EntityType"), vec3 = Class.forName("net.minecraft.world.phys.Vec3"),
            gameType = Class.forName("net.minecraft.world.level.GameType"), component = Class.forName("net.minecraft.network.chat.Component"),
            chat = Class.forName("net.minecraft.network.chat.RemoteChatSession$Data"), profile = Class.forName("com.mojang.authlib.GameProfile"),
            value = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue");
        addNew = addCls.getConstructor(int.class, UUID.class, double.class, double.class, double.class, float.class, float.class, entityType, int.class, vec3, double.class);
        addId = addCls.getMethod("getId"); addUuid = addCls.getMethod("getUUID"); addType = addCls.getMethod("getType"); addX = addCls.getMethod("getX"); addY = addCls.getMethod("getY");
        addZ = addCls.getMethod("getZ"); addXRot = addCls.getMethod("getXRot"); addYRot = addCls.getMethod("getYRot"); addHead = addCls.getMethod("getYHeadRot");
        addData = addCls.getMethod("getData"); addMove = addCls.getMethod("getMovement");
        dataNew = dataCls.getConstructor(int.class, List.class); dataId = dataCls.getMethod("id"); dataItems = dataCls.getMethod("packedItems"); valueId = value.getMethod("id");
        removeIds = removeCls.getMethod("getEntityIds"); subPackets = Class.forName("net.minecraft.network.protocol.BundlePacket").getMethod("subPackets");
        bundleNew = bundleCls.getConstructor(Iterable.class);
        infoNew = info.getConstructor(EnumSet.class, entry);
        entryNew = entry.getConstructor(UUID.class, profile, boolean.class, int.class, gameType, component, boolean.class, int.class, chat);
        profileNew = profile.getConstructor(UUID.class, String.class); infoRemoveNew = infoRemove.getConstructor(List.class);
        typePlayer = entityType.getField("PLAYER").get(null); typeMannequin = entityType.getField("MANNEQUIN").get(null);
        survival = gameType.getField("SURVIVAL").get(null);
        @SuppressWarnings({"unchecked", "rawtypes"}) EnumSet set = EnumSet.of((Enum) action.getField("ADD_PLAYER").get(null)); addPlayerActions = set;
        Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer");
        playerConn = serverPlayer.getField("connection");
        conn = Class.forName("net.minecraft.server.network.ServerCommonPacketListenerImpl").getField("connection");
        channel = Class.forName("net.minecraft.network.Connection").getField("channel");
    }

    static void inject(Player p) {
        if (broken) return;
        try {
            Object ch = channelOf(p); if (ch == null) return;
            Object pipeline = ch.getClass().getMethod("pipeline").invoke(ch);
            Class<?> pl = Class.forName("io.netty.channel.ChannelPipeline", false, ch.getClass().getClassLoader());
            if (pl.getMethod("get", String.class).invoke(pipeline, HANDLER) != null) return;
            if (pl.getMethod("get", String.class).invoke(pipeline, "packet_handler") == null) return;
            if (outHandler == null) outHandler = Class.forName("io.netty.channel.ChannelOutboundHandler", false, ch.getClass().getClassLoader());
            Object h = Proxy.newProxyInstance(outHandler.getClassLoader(), new Class<?>[]{outHandler}, new Handler());
            Class<?> handlerType = Class.forName("io.netty.channel.ChannelHandler", false, ch.getClass().getClassLoader());
            pl.getMethod("addBefore", String.class, String.class, handlerType).invoke(pipeline, "packet_handler", HANDLER, h);
        } catch (Throwable t) { off("inject", t); }
    }

    private static void eject(Player p) {
        try {
            Object ch = channelOf(p); if (ch == null) return;
            Object pipeline = ch.getClass().getMethod("pipeline").invoke(ch);
            Class<?> pl = Class.forName("io.netty.channel.ChannelPipeline", false, ch.getClass().getClassLoader());
            if (pl.getMethod("get", String.class).invoke(pipeline, HANDLER) != null) pl.getMethod("remove", String.class).invoke(pipeline, HANDLER);
        } catch (Throwable ignored) {}
    }

    private static Object channelOf(Player p) throws Exception {
        if (getHandle == null) getHandle = p.getClass().getMethod("getHandle");
        Object sp = getHandle.invoke(p), gl = playerConn.get(sp); if (gl == null) return null;
        Object c = conn.get(gl); return c == null ? null : channel.get(c);
    }

    private static void off(String where, Throwable t) {
        if (broken) return; broken = true;
        if (plugin != null) plugin.getLogger().log(Level.WARNING, "Bot swing animations are off (" + where + " failed); bots stay mannequins.", t);
    }

    /** Rewrites one outgoing packet: returns the packets to send instead, or null to send it unchanged. "after" collects packets to send once it's written. */
    private static List<Object> rewrite(Object msg, List<Object> after) throws Exception {
        Class<?> c = msg.getClass();
        if (c == addCls) {
            Info i = MARKED.get((Integer) addId.invoke(msg));
            if (i == null || addType.invoke(msg) != typeMannequin) return null;
            Object prof = profileNew.newInstance(addUuid.invoke(msg), i.name());
            Object entry = entryNew.newInstance(addUuid.invoke(msg), prof, false, 0, survival, null, true, 0, null);
            Object add = addNew.newInstance(addId.invoke(msg), addUuid.invoke(msg), addX.invoke(msg), addY.invoke(msg), addZ.invoke(msg), addXRot.invoke(msg), addYRot.invoke(msg),
                typePlayer, addData.invoke(msg), addMove.invoke(msg), (double) (float) addHead.invoke(msg));
            return List.of(infoNew.newInstance(addPlayerActions, entry), add);
        }
        if (c == dataCls) {
            if (!MARKED.containsKey((Integer) dataId.invoke(msg))) return null;
            List<?> items = (List<?>) dataItems.invoke(msg); List<Object> kept = new ArrayList<>(items.size()); boolean cut = false;
            for (Object v : items) { if ((Integer) valueId.invoke(v) <= LAST_SHARED_DATA) kept.add(v); else cut = true; }
            return cut ? List.of(dataNew.newInstance(dataId.invoke(msg), kept)) : null;
        }
        if (c == removeCls) {
            List<UUID> gone = new ArrayList<>();
            for (Object id : (Iterable<?>) removeIds.invoke(msg)) { Info i = MARKED.get((Integer) id); if (i != null) gone.add(i.uuid()); }
            if (!gone.isEmpty()) after.add(infoRemoveNew.newInstance(gone));
            return null;
        }
        if (c == bundleCls) {
            List<Object> out = new ArrayList<>(); boolean changed = false;
            for (Object sub : (Iterable<?>) subPackets.invoke(msg)) {
                List<Object> r = rewrite(sub, after);
                if (r == null) out.add(sub); else { out.addAll(r); changed = true; }
            }
            return changed ? List.of(bundleNew.newInstance(out)) : null;
        }
        return null;
    }

    /** A netty outbound handler built as a proxy, so no netty classes are needed to compile. */
    private static final class Handler implements InvocationHandler {
        private final Map<Method, Method> forward = new ConcurrentHashMap<>();
        @Override public Object invoke(Object self, Method m, Object[] a) throws Throwable {
            switch (m.getName()) {
                case "hashCode": return System.identityHashCode(self);
                case "equals": return self == a[0];
                case "toString": return "TierNation bot avatars";
                case "handlerAdded": case "handlerRemoved": return null;
                case "exceptionCaught": return call(a[0], "fireExceptionCaught", new Class<?>[]{Throwable.class}, a[1]);
                default: break;
            }
            Object ctx = a[0];
            if (m.getName().equals("write") && a.length == 3 && !broken && !MARKED.isEmpty()) {
                List<Object> after = new ArrayList<>(0), out = null;
                try { out = rewrite(a[1], after); } catch (Throwable t) { off("rewrite", t); }
                Class<?>[] one = {Object.class};
                if (out != null) { for (int i = 0; i < out.size() - 1; i++) call(ctx, "write", one, out.get(i)); a = new Object[]{ctx, out.get(out.size() - 1), a[2]}; }
                Object r = fwd(m, a);
                for (Object x : after) call(ctx, "write", one, x);
                return r;
            }
            return fwd(m, a);
        }
        private Object fwd(Method m, Object[] a) throws Throwable {
            Object ctx = a[0];
            Method t = forward.computeIfAbsent(m, k -> { try { Class<?>[] p = k.getParameterTypes(); return findPublic(ctx.getClass(), k.getName(), Arrays.copyOfRange(p, 1, p.length)); } catch (Exception e) { throw new IllegalStateException(e); } });
            try { return t.invoke(ctx, Arrays.copyOfRange(a, 1, a.length)); } catch (InvocationTargetException e) { throw e.getCause(); }
        }
        private static Object call(Object target, String name, Class<?>[] types, Object... args) throws Throwable {
            try { return findPublic(target.getClass(), name, types).invoke(target, args); } catch (InvocationTargetException e) { throw e.getCause(); }
        }
        /** The interface method (ChannelHandlerContext / ChannelOutboundInvoker), since the context class itself isn't public. */
        private static Method findPublic(Class<?> c, String name, Class<?>[] types) throws NoSuchMethodException {
            for (Class<?> k = c; k != null; k = k.getSuperclass()) for (Class<?> i : k.getInterfaces()) { Method m = viaInterface(i, name, types); if (m != null) return m; }
            return c.getMethod(name, types);
        }
        private static Method viaInterface(Class<?> i, String name, Class<?>[] types) {
            if (Modifier.isPublic(i.getModifiers())) try { return i.getMethod(name, types); } catch (NoSuchMethodException ignored) {}
            for (Class<?> s : i.getInterfaces()) { Method m = viaInterface(s, name, types); if (m != null) return m; }
            return null;
        }
    }
}
