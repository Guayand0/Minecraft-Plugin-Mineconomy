package dev.guayand0.placeholders;

import java.math.BigDecimal;
import dev.guayand0.Mineconomy;
import dev.guayand0.economy.type.StorageType;
import dev.guayand0.utils.EconomyAmountFormatter;

import java.util.HashMap;
import java.util.Map;

public final class PluginVariables {

    public static final String PLUGIN = "%plugin%";
    public static final String CHAT_PLUGIN = "%chatplugin%";
    public static final String VERSION = "%version%";
    public static final String LATEST_VERSION = "%latestversion%";
    public static final String LINK = "%link%";
    public static final String AUTHOR = "%author%";
    public static final String STORAGE_TYPE = "%storageType%";
    public static final String DATA_STORAGE = "%dataStorage%";
    public static final String PLAYER_TOP = "%playerTop%";
    public static final String PLAYER_NAME = "%playerName%";
    public static final String TARGET = "%target%";
    public static final String BALANCE = "%balance%";
    public static final String BALANCE_SHORT = "%balance_short%";
    public static final String AMOUNT = "%amount%";
    public static final String AMOUNT_SHORT = "%amount_short%";
    public static final String REGISTERED_PLAYERS_COUNT = "%registeredPlayersCount%";
    public static final String LOADED_PLAYERS_COUNT = "%loadedPlayersCount%";
    public static final String MYSQL_ACTIVE_CONNECTIONS = "%mysqlActiveConnections%";
    public static final String MYSQL_CURRENT_ECONOMY = "%mysqlCurrentEconomy%";
    public static final String TOTAL_STORAGE_AVG_QUERY_MS = "%totalStorageAvgQueryMs%";
    public static final String TOTAL_STORAGE_QUERY_COUNT = "%totalStorageQueryCount%";
    public static final String READ_STORAGE_QUERY_COUNT = "%readStorageQueryCount%";
    public static final String WRITE_STORAGE_QUERY_COUNT = "%writeStorageQueryCount%";
    public static final String READ_STORAGE_AVG_QUERY_MS = "%readStorageAvgQueryMs%";
    public static final String WRITE_STORAGE_AVG_QUERY_MS = "%writeStorageAvgQueryMs%";

    private final Map<String, String> placeholders = new HashMap<>();

    public Map<String, String> getPlaceholders() {
        return placeholders;
    }

    public Map<String, String> copyPlaceholders() {
        return new HashMap<>(placeholders);
    }

    public void refresh(Mineconomy plugin) {
        placeholders.clear();

        String storageType = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getStorageType())
                : String.valueOf(plugin.getConfigurationManager().getConfiguredStorageType());
        String averageStorageTime = plugin.getEconomyManager() != null
                ? plugin.getEconomyManager().getAverageStorageOperationMillisFormatted()
                : "0.000";
        String storageOperations = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getTotalStorageOperationCount())
                : "0";
        String readStorageOperations = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getReadStorageOperationCount())
                : "0";
        String writeStorageOperations = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getWriteStorageOperationCount())
                : "0";
        String readStorageAverageTime = plugin.getEconomyManager() != null
                ? plugin.getEconomyManager().getReadStorageAverageMillisFormatted()
                : "0.000";
        String writeStorageAverageTime = plugin.getEconomyManager() != null
                ? plugin.getEconomyManager().getWriteStorageAverageMillisFormatted()
                : "0.000";
        String loadedPlayersCount = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getLoadedPlayersCount())
                : "0";
        String registeredPlayersCount = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getRegisteredAccountCount())
                : "0";
        String mysqlActiveConnections = plugin.getEconomyManager() != null
                ? String.valueOf(plugin.getEconomyManager().getActiveMysqlConnectionCount())
                : "0";
        String mysqlCurrentEconomy = plugin.getEconomyManager() != null
                && plugin.getEconomyManager().getStorageType() == StorageType.MYSQL
                ? plugin.getConfigurationManager().getConfiguredMysqlTable()
                : storageType;

        placeholders.put(PLUGIN, plugin.prefix);
        placeholders.put(CHAT_PLUGIN, plugin.getConfig().getString("config.chat-prefix", "&4&l[&6&lMineconomy&4&l]&f"));
        placeholders.put(VERSION, plugin.currentVersion);
        placeholders.put(LATEST_VERSION, plugin.lastVersion);
        placeholders.put(LINK, "https://www.spigotmc.org/resources/" + Mineconomy.spigotID);
        placeholders.put(AUTHOR, "Guayand0");
        placeholders.put(STORAGE_TYPE, storageType);
        placeholders.put(DATA_STORAGE, storageType);
        placeholders.put(PLAYER_TOP, "-");
        placeholders.put(PLAYER_NAME, "-");
        placeholders.put(TARGET, "-");
        placeholders.put(BALANCE, "-");
        placeholders.put(BALANCE_SHORT, "-");
        placeholders.put(AMOUNT, "-");
        placeholders.put(AMOUNT_SHORT, "-");
        placeholders.put(REGISTERED_PLAYERS_COUNT, registeredPlayersCount);
        placeholders.put(LOADED_PLAYERS_COUNT, loadedPlayersCount);
        placeholders.put(MYSQL_ACTIVE_CONNECTIONS, mysqlActiveConnections);
        placeholders.put(MYSQL_CURRENT_ECONOMY, mysqlCurrentEconomy);
        placeholders.put(TOTAL_STORAGE_AVG_QUERY_MS, averageStorageTime);
        placeholders.put(TOTAL_STORAGE_QUERY_COUNT, storageOperations);
        placeholders.put(READ_STORAGE_QUERY_COUNT, readStorageOperations);
        placeholders.put(WRITE_STORAGE_QUERY_COUNT, writeStorageOperations);
        placeholders.put(READ_STORAGE_AVG_QUERY_MS, readStorageAverageTime);
        placeholders.put(WRITE_STORAGE_AVG_QUERY_MS, writeStorageAverageTime);
    }

    public static void putTarget(Map<String, String> placeholders, String targetName) {
        placeholders.put(TARGET, targetName);
    }

    public static void putAmount(Map<String, String> placeholders, EconomyAmountFormatter formatter, BigDecimal amount) {
        placeholders.put(AMOUNT, formatter.format(amount));
        placeholders.put(AMOUNT_SHORT, formatter.formatShort(amount));
    }

    public static void putBalance(Map<String, String> placeholders, EconomyAmountFormatter formatter, BigDecimal balance) {
        placeholders.put(BALANCE, formatter.format(balance));
        placeholders.put(BALANCE_SHORT, formatter.formatShort(balance));
    }
}
