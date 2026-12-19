package fr.robie.craftengineconverter.smoke;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Only loaded by the :Plugin:smoke* tasks, never shipped. Once the server has fully started, it waits a
 * few seconds so CraftEngine's and CraftEngineConverter's startup tasks can run (and log any error),
 * reports whether both are enabled, and shuts the server down. The task then reads the log.
 */
public final class SmokeTestPlugin extends JavaPlugin implements Listener {

    private static final long SETTLE_TICKS = 100L; // 5 seconds

    @Override
    public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, this);
    }

    @EventHandler
    public void onServerLoad(ServerLoadEvent event) {
        if (event.getType() != ServerLoadEvent.LoadType.STARTUP) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            this.getLogger().info("[smoke] " + describe("CraftEngine") + ", " + describe("CraftEngineConverter"));
            Bukkit.shutdown();
        }, SETTLE_TICKS);
    }

    private static String describe(String name) {
        Plugin plugin = Bukkit.getPluginManager().getPlugin(name);
        if (plugin == null) return name + "=missing";
        return name + "=" + (plugin.isEnabled() ? "enabled" : "disabled");
    }
}
