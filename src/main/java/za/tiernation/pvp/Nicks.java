package za.tiernation.pvp;

import com.destroystokyo.paper.profile.PlayerProfile;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** /nick for VIP and every role above it. The new name shows above your head, in the tab list and in chat; your stats stay yours. */
final class Nicks {
    private final TierNationPvP plugin;
    Nicks(TierNationPvP plugin) { this.plugin = plugin; }

    boolean allowed(Player p) { return plugin.role(p) != null || p.hasPermission("tiernation.admin"); }
    String real(Player p) { return plugin.auth.realName(p); }

    void command(Player p, String[] a) {
        if (!allowed(p)) { p.sendMessage(Ui.bad("/nick is for VIP and above.")); return; }
        if (plugin.session(p) != null) { p.sendMessage(Ui.bad("You can only change your nick in spawn.")); return; }
        var prof = plugin.profiles.of(p.getUniqueId(), null);
        if (a.length == 0) { p.sendMessage(Ui.line(prof.nick == null ? "Use /nick <name> or /nick off" : "Your nick is " + prof.nick + ". /nick off to remove it.", NamedTextColor.GRAY)); return; }
        String want = a[0];
        if (want.equalsIgnoreCase("off") || want.equalsIgnoreCase("reset") || want.equalsIgnoreCase(real(p))) {
            prof.nick = null; plugin.profiles.touch(); rename(p, real(p)); p.sendMessage(Ui.line("Nick removed. You're " + real(p) + " again.", NamedTextColor.GREEN)); return;
        }
        if (!Auth.NAME.matcher(want).matches()) { p.sendMessage(Ui.bad("Nicks can only use letters, numbers and _ (3 to 16 long).")); return; }
        if (used(want, p)) { p.sendMessage(Ui.bad("That name belongs to another player.")); return; }
        prof.nick = want; plugin.profiles.touch(); rename(p, want);
        p.sendMessage(Ui.line("You're now shown as " + want + ". /nick off to go back.", NamedTextColor.GREEN));
        plugin.getLogger().info(real(p) + " is now nicked as " + want);
    }
    /** A nick can't be anyone else's real name, registered name or nick. */
    private boolean used(String name, Player self) {
        for (Player o : Bukkit.getOnlinePlayers()) if (o != self && (o.getName().equalsIgnoreCase(name) || real(o).equalsIgnoreCase(name))) return true;
        if (plugin.auth.registeredAs(name) != null) return true;
        java.util.UUID id = plugin.profiles.find(name); if (id != null && !id.equals(self.getUniqueId())) return true;
        for (var e : plugin.profiles.all().entrySet()) if (!e.getKey().equals(self.getUniqueId()) && name.equalsIgnoreCase(e.getValue().nick)) return true;
        return false;
    }
    /** After joining (and logging in, on the cracked server). */
    void apply(Player p) {
        var prof = plugin.profiles.of(p.getUniqueId(), null);
        if (prof.nick == null) return;
        if (!allowed(p) || used(prof.nick, p)) { prof.nick = null; plugin.profiles.touch(); return; }
        rename(p, prof.nick);
    }
    private void rename(Player p, String name) {
        if (p.getName().equals(name)) { plugin.tag(p); return; }
        String old = p.getName();
        PlayerProfile now = p.getPlayerProfile(), next = Bukkit.createProfileExact(p.getUniqueId(), name);
        next.setProperties(now.getProperties());
        p.setPlayerProfile(next);
        p.displayName(Component.text(name));
        plugin.boards.renamed(p, old);
        plugin.tag(p);
    }
    static String clean(String s) { return s == null ? null : s.toLowerCase(Locale.ROOT); }
}
