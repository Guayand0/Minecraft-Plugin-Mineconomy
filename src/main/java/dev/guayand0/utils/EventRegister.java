package dev.guayand0.utils;

import dev.guayand0.Mineconomy;
import dev.guayand0.events.OnPlayerExit;
import dev.guayand0.events.OnPlayerJoin;
import org.bukkit.Bukkit;

public class EventRegister {

    private final Mineconomy plugin;

    public EventRegister(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public void register() {
        Bukkit.getPluginManager().registerEvents(new OnPlayerJoin(plugin), plugin);
        Bukkit.getPluginManager().registerEvents(new OnPlayerExit(plugin), plugin);
    }
}
