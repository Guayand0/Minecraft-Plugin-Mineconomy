package dev.guayand0.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import dev.guayand0.Mineconomy;
import dev.guayand0.zlib.UpdateChecker;
import org.bukkit.Bukkit;
import org.bukkit.plugin.IllegalPluginAccessException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class PluginUpdateManager {

    private final Mineconomy plugin;
    private final UpdateChecker updateChecker;

    public PluginUpdateManager(Mineconomy plugin, UpdateChecker updateChecker) {
        this.plugin = plugin;
        this.updateChecker = updateChecker;
    }

    public void scheduleUpdateChecks() {
        plugin.schedulerCompat.runGlobalTimer(this::checkUpdatesAsync, 100L, 36000L);
    }

    public void checkUpdatesAsync() {
        if (!plugin.isEnabled()) return;
        plugin.schedulerCompat.runAsync(this::fetchUpdate);
    }

    private void fetchUpdate() {
        final String latest;
        try {
            latest = fetchLatestVersion();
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

    private String fetchLatestVersion() throws Exception {
        List<Exception> failures = new ArrayList<>();
        String github = readVersion(
                "https://api.github.com/repos/Guayand0/Minecraft-Plugin-Mineconomy/releases/latest",
                reader -> new JsonParser().parse(reader).getAsJsonObject().get("tag_name").getAsString(), failures);
        String spigot = readVersion(
                "https://api.spigotmc.org/legacy/update.php?resource=" + Mineconomy.spigotID,
                BufferedReader::readLine, failures);
        String spiget = readVersion(
                "https://api.spiget.org/v2/resources/" + Mineconomy.spigotID + "/versions?sort=-name&size=1",
                reader -> {
                    JsonArray versions = new JsonParser().parse(reader).getAsJsonArray();
                    return versions.get(0).getAsJsonObject().get("name").getAsString();
                }, failures);

        String latest = updateChecker.getHighestVersion(new String[]{github, spigot, spiget});
        if (latest != null) return latest;
        if (!failures.isEmpty()) throw failures.get(0);
        throw new IOException("No valid version returned by the update sources");
    }

    private String readVersion(String url, ResponseReader reader, List<Exception> failures) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("User-Agent", "Mineconomy-UpdateChecker");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("HTTP " + status + " from " + url);
            try (BufferedReader input = new BufferedReader(
                    new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                return reader.read(input);
            }
        } catch (Exception exception) {
            failures.add(exception);
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private interface ResponseReader {
        String read(BufferedReader reader) throws Exception;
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
