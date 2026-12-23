package dev.guayand0.utils.config;

import dev.guayand0.Mineconomy;
import dev.guayand0.economy.backend.sql.MysqlStorageSettings;
import dev.guayand0.economy.type.StorageType;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public class PluginConfigurationManager {

    private final Mineconomy plugin;
    private final YamlDefaultsSynchronizer yamlDefaultsSynchronizer;

    public PluginConfigurationManager(Mineconomy plugin) {
        this.plugin = plugin;
        this.yamlDefaultsSynchronizer = new YamlDefaultsSynchronizer(plugin);
    }

    public void syncConfigDefaults() {
        yamlDefaultsSynchronizer.syncConfigKeys();
    }

    public void syncMessagesDefaults() {
        yamlDefaultsSynchronizer.syncMessagesKeys();
    }

    public void reloadMessages() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }

        File messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            plugin.saveResource("messages.yml", false);
        }

        syncMessagesDefaults();
        plugin.messagesConfig = YamlConfiguration.loadConfiguration(messagesFile);
    }

    public StorageType getConfiguredStorageType() {
        return StorageType.fromConfig(plugin.getConfig().getString("config.storage.type", "SQLITE"));
    }

    public String getConfiguredMysqlTable() {
        return MysqlStorageSettings.fromConfig(plugin).getTableName();
    }
}
