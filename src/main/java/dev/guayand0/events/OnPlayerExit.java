package dev.guayand0.events;

import dev.guayand0.Mineconomy;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public class OnPlayerExit implements Listener {

    private final Mineconomy plugin;

    public OnPlayerExit(Mineconomy plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerExit(PlayerQuitEvent event) {
        plugin.getEconomyManager().savePlayerEconomy(event.getPlayer());
    }
}
