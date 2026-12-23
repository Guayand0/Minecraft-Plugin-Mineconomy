package dev.guayand0.economy.backend.file;

import java.math.BigDecimal;
import dev.guayand0.economy.backend.StorageBackend;
import dev.guayand0.economy.type.StorageType;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

public class YamlEconomyStorage extends AbstractFileEconomyStorage<FileConfiguration> {

    public YamlEconomyStorage(Plugin plugin) {
        super(plugin);
    }

    @Override
    public StorageType getType() {
        return StorageType.YAML;
    }

    @Override
    protected BigDecimal doGetBalance(UUID uuid) {
        File file = getAccountFile(uuid);
        if (!file.exists()) {
            doSetBalance(uuid, BigDecimal.ZERO);
            return BigDecimal.ZERO;
        }

        return new BigDecimal(YamlConfiguration.loadConfiguration(file).getString(BALANCE_PATH, "0"));
    }

    @Override
    protected void doSetBalance(UUID uuid, BigDecimal amount) {
        File file = getAccountFile(uuid);
        FileConfiguration configuration = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        configuration.set(BALANCE_PATH, amount.toPlainString());
        saveYaml(file, configuration);
    }

    @Override
    protected void doUpdatePlayerName(UUID uuid, String playerName) {
        File file = getAccountFile(uuid);
        FileConfiguration configuration = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        configuration.set(PLAYER_NAME_PATH, playerName);
        saveYaml(file, configuration);
    }

    @Override
    protected String getFileExtension() {
        return ".yml";
    }

    @Override
    protected StorageBackend.AccountBalance readAccountBalance(File file, UUID uuid) {
        FileConfiguration configuration = YamlConfiguration.loadConfiguration(file);
        return new AccountBalance(
                uuid,
                configuration.getString(PLAYER_NAME_PATH),
                new BigDecimal(configuration.getString(BALANCE_PATH, "0"))
        );
    }

    private void saveYaml(File file, FileConfiguration configuration) {
        try {
            configuration.save(file);
        } catch (IOException exception) {
            throw new RuntimeException("Could not save player economy file: " + file.getName(), exception);
        }
    }

    @Override
    protected FileConfiguration readDocument(File file) {
        return file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    @Override
    protected BigDecimal documentBalance(FileConfiguration document) {
        return new BigDecimal(document.getString(BALANCE_PATH, "0"));
    }

    @Override
    protected void setDocumentBalance(FileConfiguration document, BigDecimal balance) {
        document.set(BALANCE_PATH, balance.toPlainString());
    }

    @Override
    protected void saveDocument(File file, FileConfiguration document) {
        saveYaml(file, document);
    }
}
