package dev.guayand0.economy;

import java.math.BigDecimal;
import dev.guayand0.economy.backend.StorageBackend;
import dev.guayand0.economy.type.StorageType;
import dev.guayand0.economy.backend.file.JsonEconomyStorage;
import dev.guayand0.economy.backend.sql.MysqlEconomyStorage;
import dev.guayand0.economy.backend.sql.SqliteEconomyStorage;
import dev.guayand0.economy.backend.file.YamlEconomyStorage;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.UUID;

public class EconomyStorage {

    private final StorageBackend backend;

    public EconomyStorage(Plugin plugin) {
        String requestedType = plugin.getConfig().getString("config.storage.type", "SQLITE");
        StorageType configuredType = StorageType.fromConfig(requestedType);
        if (configuredType == StorageType.SQLITE && "JSON".equalsIgnoreCase(requestedType.trim())) {
            plugin.getLogger().warning("JSON storage is unavailable on Minecraft 1.7.10. Using SQLite instead.");
        }
        StorageBackend createdBackend;

        try {
            createdBackend = createBackend(plugin, configuredType);
        } catch (Exception exception) {
            if (configuredType == StorageType.MYSQL) {
                throw new IllegalStateException("Could not initialize configured MYSQL storage", exception);
            }
            plugin.getLogger().warning("[" + configuredType + "] failed to initialize, switching to YAML...");
            createdBackend = new YamlEconomyStorage(plugin);
        }

        this.backend = createdBackend;
    }

    public StorageType getType() {
        return backend.getType();
    }

    public boolean hasAccount(UUID uuid) {
        return backend.hasAccount(uuid);
    }

    public boolean createAccount(UUID uuid) {
        return backend.createAccount(uuid);
    }

    public void clearAccounts() {
        backend.clearAccounts();
    }

    public void replaceAccounts(List<StorageBackend.AccountBalance> accounts) {
        backend.replaceAccounts(accounts);
    }

    public void updatePlayerName(UUID uuid, String playerName) {
        backend.updatePlayerName(uuid, playerName);
    }

    public BigDecimal getBalance(UUID uuid) {
        return backend.getBalance(uuid);
    }

    public void setBalance(UUID uuid, BigDecimal amount) {
        backend.setBalance(uuid, amount);
    }

    public StorageBackend.BalanceChange adjustBalance(UUID uuid, BigDecimal amount, boolean deposit) {
        return backend.adjustBalance(uuid, amount, deposit);
    }

    public StorageBackend.BalanceChange transfer(UUID from, UUID to, BigDecimal amount) {
        return backend.transfer(from, to, amount);
    }

    public double getTotalStorageAverageMillis() {
        return backend.getTotalStorageAverageMillis();
    }

    public long getTotalStorageOperationCount() {
        return backend.getTotalStorageOperationCount();
    }

    public double getReadStorageAverageMillis() {
        return backend.getReadStorageAverageMillis();
    }

    public long getReadStorageOperationCount() {
        return backend.getReadStorageOperationCount();
    }

    public double getWriteStorageAverageMillis() {
        return backend.getWriteStorageAverageMillis();
    }

    public long getWriteStorageOperationCount() {
        return backend.getWriteStorageOperationCount();
    }

    public List<StorageBackend.AccountBalance> getRegisteredAccounts() {
        return backend.getRegisteredAccounts();
    }

    public int getRegisteredAccountCount() {
        return backend.getRegisteredAccountCount();
    }

    public List<StorageBackend.AccountBalance> getTopBalances(int limit) {
        return backend.getTopBalances(limit);
    }

    public void close() {
        backend.close();
    }

    public int getActiveMysqlConnectionCount() {
        if (backend instanceof MysqlEconomyStorage) {
            return ((MysqlEconomyStorage) backend).getActiveConnectionCount();
        }
        return 0;
    }

    public BigDecimal getMysqlBalanceFromTable(String tableName, UUID uuid) {
        if (backend instanceof MysqlEconomyStorage) {
            return ((MysqlEconomyStorage) backend).getBalanceFromTable(tableName, uuid);
        }
        throw new IllegalStateException("MYSQL table lookup is only available for MYSQL storage");
    }

    public List<MysqlEconomyStorage.MysqlTopEntry> getMysqlTopBalancesFromTable(String tableName, int limit) {
        if (backend instanceof MysqlEconomyStorage) {
            return ((MysqlEconomyStorage) backend).getTopBalancesFromTable(tableName, limit);
        }
        throw new IllegalStateException("MYSQL table lookup is only available for MYSQL storage");
    }

    public int getMysqlRegisteredAccountCountFromTable(String tableName) {
        if (backend instanceof MysqlEconomyStorage) {
            return ((MysqlEconomyStorage) backend).getRegisteredAccountCountFromTable(tableName);
        }
        throw new IllegalStateException("MYSQL table lookup is only available for MYSQL storage");
    }

    private StorageBackend createBackend(Plugin plugin, StorageType type) {
        switch (type) {
            case YAML:
                return new YamlEconomyStorage(plugin);
            case JSON:
                return new JsonEconomyStorage(plugin);
            case SQLITE:
                return new SqliteEconomyStorage(plugin);
            case MYSQL:
                return new MysqlEconomyStorage(plugin);
            default:
                throw new IllegalArgumentException("Unsupported storage type: " + type);
        }
    }
}
