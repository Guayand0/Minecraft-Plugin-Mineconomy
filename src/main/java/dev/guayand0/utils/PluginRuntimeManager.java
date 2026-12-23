package dev.guayand0.utils;

import dev.guayand0.Mineconomy;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;

import java.util.Locale;

public class PluginRuntimeManager {

    private final Mineconomy plugin;

    public PluginRuntimeManager(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public void scheduleLoadedPlayerCacheCleanup() {
        int clearMinutes = plugin.getConfig().getInt("config.loaded-player-cache-clear-minutes", 300);
        if (clearMinutes <= 0) {
            return;
        }

        long periodTicks = clearMinutes * 60L * 20L;
        plugin.schedulerCompat.runGlobalTimer(() -> {
            if (plugin.getEconomyManager() != null) {
                plugin.getEconomyManager().clearLoadedPlayerCache();
            }
        }, periodTicks, periodTicks);
    }

    public void registerMetrics() {
        Metrics metrics = new Metrics(plugin, Mineconomy.bstatsID);
        metrics.addCustomChart(new SimplePie("database_system", this::getBStatsDatabaseSystem));
    }

    private String getBStatsDatabaseSystem() {
        String type = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getStorageType())
                : String.valueOf(plugin.getConfigurationManager().getConfiguredStorageType());
        if (type == null || type.trim().isEmpty()) {
            return "SQLITE";
        }

        switch (type.trim().toUpperCase(Locale.ROOT)) {
            case "MYSQL": return "MySQL";
            case "SQLITE": return "SQLite";
            case "JSON": return "JSON";
            case "YAML": return "YAML";
            default: return "OTHER";
        }
    }
}
