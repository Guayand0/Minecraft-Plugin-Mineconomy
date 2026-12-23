package dev.guayand0.utils;

import dev.guayand0.Mineconomy;
import dev.guayand0.zlib.UpdateChecker;
import org.bukkit.Bukkit;
import org.bukkit.plugin.IllegalPluginAccessException;

import java.net.SocketTimeoutException;

public class PluginUpdateManager {

    private final Mineconomy plugin;
    private final UpdateChecker updateChecker;

    public PluginUpdateManager(Mineconomy plugin, UpdateChecker updateChecker) {
        this.plugin = plugin;
        this.updateChecker = updateChecker;
    }

    public void scheduleUpdateChecks() {
        plugin.schedulerCompat.runGlobalTimer(this::checkUpdatesAsync, 100L, 576000L);
    }

    public void checkUpdatesAsync() {
        if (!plugin.isEnabled()) return;
        plugin.schedulerCompat.runAsync(this::fetchUpdate);
    }

    private void fetchUpdate() {
        final String latest;
        try {
            latest = updateChecker.getLatestSpigotVersion(Mineconomy.spigotID, 5000);
        } catch (Exception ex) {
            publishResult(() -> {
                String errorMessage = ex instanceof SocketTimeoutException
                        ? plugin.prefix + " &cConnection timed out. The version will be checked later"
                        : plugin.prefix + " &cError while checking update";
                Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText(errorMessage));
                plugin.lastVersion = plugin.currentVersion;
                plugin.updateCheckerWork = false;
            });
            return;
        }

        publishResult(() -> {
            plugin.lastVersion = latest != null ? latest : plugin.currentVersion;
            plugin.updateCheckerWork = true;
            plugin.getPluginVariables().refresh(plugin);
            comprobarActualizaciones();
        });
    }

    private void publishResult(Runnable result) {
        if (!plugin.isEnabled()) return;
        try {
            plugin.schedulerCompat.runGlobal(() -> {
                if (plugin.isEnabled()) result.run();
            });
        } catch (IllegalPluginAccessException ex) {
            // Paper can disable the plugin between isEnabled() and task registration.
            if (plugin.isEnabled()) throw ex;
        }
    }

    public void comprobarActualizaciones() {
        if (updateChecker.compareVersions(plugin.currentVersion, plugin.lastVersion) < 0) {
            Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText(plugin.prefix + " &fNew version available!"));
            Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText("&fCurrent version: &c" + plugin.currentVersion + "&f, latest version: &a" + plugin.lastVersion + "&f!"));
            Bukkit.getConsoleSender().sendMessage("");
            Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText("   &eSpigotMC     &f-> &7https://www.spigotmc.org/resources/" + Mineconomy.spigotID));
            Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText("   &5Voxel        &f-> &7https://voxel.shop/product/9587"));
            Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText("   &7PaperMC      &f-> &7https://hangar.papermc.io/Guayand0/Mineconomy"));
            Bukkit.getConsoleSender().sendMessage("");
            Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText("&bRead changelog: &fhttps://github.com/Guayand0/Minecraft-Plugin-Mineconomy/releases/latest"));
        } else if (!plugin.updateCheckerWork) {
            Bukkit.getConsoleSender().sendMessage(plugin.getMessageUtils().getColoredText(plugin.prefix + " &aYou are using the last version. &f(&b" + plugin.currentVersion + "&f)"));
        }

        plugin.updateCheckerWork = true;
    }
}
