package za.tiernation.pvp;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.security.spec.KeySpec;
import java.util.*;
import java.util.regex.Pattern;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Accounts for a cracked (offline-mode) server. The first time a name joins it picks a password with /register; after that
 * it has to /login, so nobody can play under someone else's name. Only one player with a name (in any letter case) can be on
 * at a time. Staff names (owners, ops and anyone with a role) also need the one-time code in staff-code.txt to register.
 * Off when the server is in online mode, where Mojang already checks every account.
 */
final class Auth implements Listener {
    static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,16}");
    static final int ITERATIONS = 120_000, TIME_LIMIT = 60, TRIES = 3;
    private final TierNationPvP plugin; private final File file, codeFile; private final YamlConfiguration data;
    private final Set<UUID> in = new HashSet<>(); private final Map<UUID, Integer> tries = new HashMap<>(), waited = new HashMap<>();
    private final Map<UUID, String> realNames = new HashMap<>(); private final Map<UUID, Component> joinMessages = new HashMap<>();
    private final Set<UUID> busy = new HashSet<>(); private String staffCode;

    Auth(TierNationPvP plugin) {
        this.plugin = plugin; file = new File(plugin.getDataFolder(), "accounts.yml"); codeFile = new File(plugin.getDataFolder(), "staff-code.txt");
        data = YamlConfiguration.loadConfiguration(file);
        if (enabled()) newStaffCode();
    }
    boolean enabled() { return !Bukkit.getOnlineMode() && plugin.getConfig().getBoolean("auth.enabled", true); }
    boolean in(Player p) { return !enabled() || in.contains(p.getUniqueId()); }
    /** The name the player logged in with, even while a /nick is on. */
    String realName(Player p) { String n = realNames.get(p.getUniqueId()); return n != null ? n : p.getName(); }
    String registeredAs(String name) { return data.getString("accounts." + name.toLowerCase(Locale.ROOT) + ".name"); }
    boolean taken(String name) {
        if (registeredAs(name) != null) return true;
        for (Player o : Bukkit.getOnlinePlayers()) if (o.getName().equalsIgnoreCase(name) || realName(o).equalsIgnoreCase(name)) return true;
        return false;
    }

    private boolean reserved(String name) {
        if (plugin.getConfig().getStringList("owners").stream().anyMatch(name::equalsIgnoreCase)) return true;
        if (Bukkit.getOperators().stream().anyMatch(o -> name.equalsIgnoreCase(o.getName()))) return true;
        UUID id = plugin.profiles.find(name); return id != null && plugin.profiles.of(id, null).role != null;
    }
    private void newStaffCode() {
        StringBuilder b = new StringBuilder(); SecureRandom r = new SecureRandom(); String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        for (int i = 0; i < 8; i++) b.append(abc.charAt(r.nextInt(abc.length())));
        staffCode = b.toString();
        try { plugin.getDataFolder().mkdirs(); Files.writeString(codeFile.toPath(), "One-time code for registering a staff name (owners and roles) on the cracked server:\n" + staffCode + "\nUse it like this: /register <password> <password> " + staffCode + "\nThe code stays the same until the server restarts. Admins can also see it in game with /staffcode.\n"); }
        catch (IOException e) { plugin.getLogger().warning("Could not write staff-code.txt: " + e.getMessage()); }
    }

    /* ---------- joining ---------- */
    @EventHandler(priority = EventPriority.HIGHEST) public void preLogin(AsyncPlayerPreLoginEvent e) {
        if (!enabled() || e.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        String name = e.getName();
        if (!NAME.matcher(name).matches()) { e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Names can only use letters, numbers and _ (3 to 16 long).", NamedTextColor.RED)); return; }
        String as = registeredAs(name);
        if (as != null && !as.equals(name)) { e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("This name is registered as " + as + ". Join with exactly that name.", NamedTextColor.RED)); return; }
        // Checked on the main thread's list; a copy is safe to read here.
        for (Player o : List.copyOf(Bukkit.getOnlinePlayers())) if (o.getName().equalsIgnoreCase(name) || realName(o).equalsIgnoreCase(name)) {
            e.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, Component.text("Someone called " + name + " is already on the server.", NamedTextColor.RED)); return;
        }
    }
    @EventHandler(priority = EventPriority.LOWEST) public void earlyJoin(PlayerJoinEvent e) { realNames.put(e.getPlayer().getUniqueId(), e.getPlayer().getName()); }
    @EventHandler(priority = EventPriority.HIGHEST) public void join(PlayerJoinEvent e) {
        Player p = e.getPlayer(); if (!enabled()) return;
        String key = "accounts." + p.getName().toLowerCase(Locale.ROOT);
        String ip = p.getAddress() == null ? "" : p.getAddress().getAddress().getHostAddress();
        long hours = plugin.getConfig().getLong("auth.session-hours", 12);
        if (data.contains(key) && ip.equals(data.getString(key + ".ip")) && System.currentTimeMillis() - data.getLong(key + ".last") < hours * 3_600_000L) {
            Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline()) done(p, false, "Welcome back! You were logged in automatically."); });
            return;
        }
        joinMessages.put(p.getUniqueId(), e.joinMessage()); e.joinMessage(null);
        waited.put(p.getUniqueId(), 0); tries.remove(p.getUniqueId());
        Bukkit.getScheduler().runTask(plugin, () -> { if (p.isOnline() && !in(p)) { p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, PotionEffect.INFINITE_DURATION, 0, false, false)); remind(p); } });
    }
    @EventHandler public void quit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId(); if (enabled() && !in.contains(id)) e.quitMessage(null);
        in.remove(id); tries.remove(id); waited.remove(id); joinMessages.remove(id); realNames.remove(id); busy.remove(id);
    }
    private void remind(Player p) {
        boolean known = data.contains("accounts." + p.getName().toLowerCase(Locale.ROOT));
        Component how = known ? Component.text("/login <password>", NamedTextColor.YELLOW) : Component.text("/register <password> <password>", NamedTextColor.YELLOW);
        Ui.title(p, Component.text(known ? "LOGIN" : "REGISTER", NamedTextColor.AQUA, TextDecoration.BOLD), how, 0, 40, 10);
        p.sendMessage(Component.text(known ? "Log in with " : "This name is free. Pick a password with ", NamedTextColor.GRAY).append(how));
    }
    /** Every second. */
    void tick() {
        if (!enabled()) return;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (in.contains(p.getUniqueId())) continue;
            int t = waited.merge(p.getUniqueId(), 1, Integer::sum);
            if (t >= TIME_LIMIT) { p.kick(Component.text("You took too long to log in.", NamedTextColor.RED)); continue; }
            if (t % 5 == 0) remind(p);
            p.sendActionBar(Component.text((TIME_LIMIT - t) + "s left to log in", NamedTextColor.RED));
        }
    }

    /* ---------- commands ---------- */
    boolean command(Player p, String cmd, String[] a) {
        if (!enabled()) { p.sendMessage(Ui.bad("Accounts are only used when the server runs in cracked mode.")); return true; }
        if (busy.contains(p.getUniqueId())) return true;
        String key = "accounts." + p.getName().toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "register" -> {
                if (in(p) || data.contains(key)) { p.sendMessage(Ui.bad(data.contains(key) ? "This name is already registered. Use /login <password>." : "You're already logged in.")); return true; }
                if (a.length < 2) { p.sendMessage(Ui.bad("Use /register <password> <password>")); return true; }
                if (!a[0].equals(a[1])) { p.sendMessage(Ui.bad("The two passwords don't match.")); return true; }
                if (a[0].length() < 6) { p.sendMessage(Ui.bad("Use at least 6 characters.")); return true; }
                if (a[0].equalsIgnoreCase(p.getName())) { p.sendMessage(Ui.bad("Don't use your name as your password.")); return true; }
                if (reserved(p.getName()) && (a.length < 3 || !a[2].equalsIgnoreCase(staffCode))) { p.sendMessage(Ui.bad("This is a staff name. Add the code from staff-code.txt: /register <password> <password> <code>")); return true; }
                boolean staff = reserved(p.getName()); String pass = a[0]; busy.add(p.getUniqueId());
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    byte[] salt = new byte[16]; new SecureRandom().nextBytes(salt); String hash = hash(pass, salt);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        busy.remove(p.getUniqueId()); if (!p.isOnline()) return;
                        data.set(key + ".name", p.getName()); data.set(key + ".uuid", p.getUniqueId().toString());
                        data.set(key + ".salt", Base64.getEncoder().encodeToString(salt)); data.set(key + ".hash", hash);
                        plugin.profiles.adopt(p.getUniqueId(), p.getName());
                        done(p, true, "Registered! Next time, log in with /login <password>.");
                    });
                });
            }
            case "login" -> {
                if (in(p)) { p.sendMessage(Ui.bad("You're already logged in.")); return true; }
                if (!data.contains(key)) { p.sendMessage(Ui.bad("This name isn't registered yet. Use /register <password> <password>.")); return true; }
                if (a.length < 1) { p.sendMessage(Ui.bad("Use /login <password>")); return true; }
                String pass = a[0], salt = data.getString(key + ".salt"), want = data.getString(key + ".hash"); busy.add(p.getUniqueId());
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean ok = want != null && salt != null && java.security.MessageDigest.isEqual(want.getBytes(), hash(pass, Base64.getDecoder().decode(salt)).getBytes());
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        busy.remove(p.getUniqueId()); if (!p.isOnline()) return;
                        if (ok) { done(p, true, "Logged in. Welcome back!"); return; }
                        int n = tries.merge(p.getUniqueId(), 1, Integer::sum);
                        if (n >= TRIES) { p.kick(Component.text("Wrong password too many times.", NamedTextColor.RED)); plugin.getLogger().warning(p.getName() + " was kicked for wrong passwords from " + p.getAddress()); }
                        else p.sendMessage(Ui.bad("Wrong password. " + (TRIES - n) + " tries left."));
                    });
                });
            }
            case "changepassword" -> {
                if (!in(p)) { p.sendMessage(Ui.bad("Log in first.")); return true; }
                if (a.length < 2) { p.sendMessage(Ui.bad("Use /changepassword <old password> <new password>")); return true; }
                if (a[1].length() < 6) { p.sendMessage(Ui.bad("Use at least 6 characters.")); return true; }
                String k = "accounts." + realName(p).toLowerCase(Locale.ROOT), salt = data.getString(k + ".salt"), want = data.getString(k + ".hash"), old = a[0], neu = a[1]; busy.add(p.getUniqueId());
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean ok = want != null && salt != null && want.equals(hash(old, Base64.getDecoder().decode(salt)));
                    byte[] s2 = new byte[16]; new SecureRandom().nextBytes(s2); String h2 = ok ? hash(neu, s2) : null;
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        busy.remove(p.getUniqueId()); if (!p.isOnline()) return;
                        if (!ok) { p.sendMessage(Ui.bad("Your old password is wrong.")); return; }
                        data.set(k + ".salt", Base64.getEncoder().encodeToString(s2)); data.set(k + ".hash", h2); save();
                        p.sendMessage(Ui.line("Password changed.", NamedTextColor.GREEN));
                    });
                });
            }
            default -> { return false; }
        }
        return true;
    }
    String staffCode() { return staffCode; }
    /** Console or owner: /unregister <name> wipes a password so the owner of the name can register again. */
    boolean unregister(String name) { String k = "accounts." + name.toLowerCase(Locale.ROOT); if (!data.contains(k)) return false; data.set(k, null); save(); return true; }

    private void done(Player p, boolean announce, String message) {
        in.add(p.getUniqueId()); waited.remove(p.getUniqueId()); tries.remove(p.getUniqueId());
        String key = "accounts." + p.getName().toLowerCase(Locale.ROOT);
        if (p.getAddress() != null) data.set(key + ".ip", p.getAddress().getAddress().getHostAddress());
        data.set(key + ".last", System.currentTimeMillis()); save();
        p.removePotionEffect(PotionEffectType.BLINDNESS); p.clearTitle();
        p.sendMessage(Ui.line(message, NamedTextColor.GREEN));
        Component join = joinMessages.remove(p.getUniqueId()); if (announce && join != null) Bukkit.broadcast(join);
        plugin.tag(p); plugin.skins.apply(p, () -> { if (p.isOnline()) plugin.nicks.apply(p); });
    }
    private void save() { try { data.save(file); } catch (IOException e) { plugin.getLogger().warning("Could not save accounts.yml: " + e.getMessage()); } }
    static String hash(String password, byte[] salt) {
        try { KeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256); return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded()); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    /* ---------- until you log in you can't do anything ---------- */
    private boolean locked(Player p) { return enabled() && !in.contains(p.getUniqueId()); }
    @EventHandler(priority = EventPriority.LOWEST) public void move(PlayerMoveEvent e) { if (locked(e.getPlayer()) && e.hasChangedPosition()) { var to = e.getFrom().clone(); to.setYaw(e.getTo().getYaw()); to.setPitch(e.getTo().getPitch()); e.setTo(to); } }
    @EventHandler(priority = EventPriority.LOWEST) public void command(PlayerCommandPreprocessEvent e) {
        if (!locked(e.getPlayer())) return; String c = e.getMessage().split(" ")[0].toLowerCase(Locale.ROOT).replace("tiernationpvp:", "");
        if (!List.of("/login", "/l", "/register", "/reg").contains(c)) { e.setCancelled(true); remind(e.getPlayer()); }
    }
    @EventHandler(priority = EventPriority.LOWEST) public void chat(io.papermc.paper.event.player.AsyncChatEvent e) { if (locked(e.getPlayer())) { e.setCancelled(true); e.getPlayer().sendMessage(Ui.bad("Log in first.")); } }
    @EventHandler(priority = EventPriority.LOWEST) public void interact(PlayerInteractEvent e) { if (locked(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void interactEntity(PlayerInteractEntityEvent e) { if (locked(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void click(InventoryClickEvent e) { if (e.getWhoClicked() instanceof Player p && locked(p)) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void drop(PlayerDropItemEvent e) { if (locked(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void swap(PlayerSwapHandItemsEvent e) { if (locked(e.getPlayer())) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void pickup(EntityPickupItemEvent e) { if (e.getEntity() instanceof Player p && locked(p)) e.setCancelled(true); }
    @EventHandler(priority = EventPriority.LOWEST) public void damage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && locked(p)) e.setCancelled(true);
        if (e instanceof org.bukkit.event.entity.EntityDamageByEntityEvent by && by.getDamager() instanceof Player p && locked(p)) e.setCancelled(true);
    }
}
