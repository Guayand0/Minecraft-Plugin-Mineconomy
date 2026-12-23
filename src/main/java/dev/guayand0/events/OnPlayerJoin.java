package dev.guayand0.events;

import dev.guayand0.Mineconomy;
import dev.guayand0.zlib.UpdateChecker;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public class OnPlayerJoin implements Listener {

    private final Mineconomy plugin;

    private final UpdateChecker UC = new UpdateChecker();

    public OnPlayerJoin(Mineconomy plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.getEconomyManager().cachePlayer(event.getPlayer());
        plugin.getEconomyManager().loadPlayerEconomy(event.getPlayer());

        boolean updateCheckerEnabled = plugin.getConfig().getBoolean("config.update-checker", true);
        boolean hasCheckedVersion = plugin.lastVersion != null && plugin.updateCheckerWork;
        boolean hasUpdateAvailable = hasCheckedVersion && UC.compareVersions(plugin.currentVersion, plugin.lastVersion) < 0;
        boolean canReceiveUpdateMessage = event.getPlayer().hasPermission(plugin.pluginName + ".admin") || event.getPlayer().hasPermission(plugin.pluginName + ".updatechecker");

        if (updateCheckerEnabled && hasUpdateAvailable && canReceiveUpdateMessage) {
            plugin.schedulerCompat.runGlobalLater(() -> plugin.getSendMessage().sendMessage(event.getPlayer(), "messages.update-checker", plugin.getPlaceholders()), 20L); // 20 ticks = 1 segundo
        }
    }
}
