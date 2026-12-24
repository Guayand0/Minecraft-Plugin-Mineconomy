package dev.guayand0.economy;

import dev.guayand0.Mineconomy;
import dev.guayand0.economy.backend.StorageBackend;
import dev.guayand0.economy.backend.sql.MysqlEconomyStorage;
import dev.guayand0.economy.type.StorageType;
import dev.guayand0.utils.PlayerUtils;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class EconomyManager {

    private final Plugin plugin;
    private final EconomyStorage storage;
    private final PlayerUtils playerUtils = new PlayerUtils();
    private final Map<UUID, BigDecimal> cachedBalances = new ConcurrentHashMap<>();
    private final Map<String, UUID> knownPlayersByName = new ConcurrentHashMap<>();
    private final Map<String, String> knownPlayerDisplayNames = new ConcurrentHashMap<>();
    private final Map<String, String> registeredPlayerDisplayNames = new ConcurrentHashMap<>();
    private final Map<UUID, String> storedPlayerNames = new ConcurrentHashMap<>();

    public EconomyManager(Plugin plugin) {
        this.plugin = plugin;
        this.storage = new EconomyStorage(plugin);
        cacheRegisteredPlayers();
    }

    public void close() {
        storage.close();
    }

    public synchronized boolean loadPlayerEconomy(Player player) {
        cachePlayer(player);
        boolean created = storage.createAccount(player.getUniqueId());
        updateNameIfChanged(player);
        markRegisteredPlayer(player);
        if (usesLocalBalanceCache()) {
            cachedBalances.put(player.getUniqueId(), storage.getBalance(player.getUniqueId()));
        } else {
            cachedBalances.remove(player.getUniqueId());
        }
        refreshRegisteredAccountPlaceholdersIfNeeded(created);
        return created;
    }

    public void savePlayerEconomy(Player player) {
        savePlayerEconomy(player.getUniqueId());
    }

    public synchronized void savePlayerEconomy(UUID uuid) {
        // Writes are persisted immediately. Discard the cached copy on logout.
        cachedBalances.remove(uuid);
    }

    public void saveOnlinePlayers() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            savePlayerEconomy(player);
        }
    }

    public OfflinePlayer findPlayer(String name) {
        Player onlinePlayer = Bukkit.getPlayerExact(name);
        if (onlinePlayer != null) {
            cachePlayer(onlinePlayer);
            return onlinePlayer;
        }

        UUID uuid = knownPlayersByName.get(name.toLowerCase());
        if (uuid != null) {
            return Bukkit.getOfflinePlayer(uuid);
        }

        if (storage.getType() == StorageType.MYSQL) {
            UUID resolvedUuid = playerUtils.getUUIDFromName(name);
            if (resolvedUuid != null && storage.hasAccount(resolvedUuid)) {
                String lowerCaseName = name.toLowerCase(Locale.ROOT);
                knownPlayersByName.put(lowerCaseName, resolvedUuid);
                knownPlayerDisplayNames.put(lowerCaseName, name);
                registeredPlayerDisplayNames.put(lowerCaseName, name);
                return Bukkit.getOfflinePlayer(resolvedUuid);
            }
        }

        return null;
    }

    public boolean hasAccount(OfflinePlayer player) {
        return storage.hasAccount(player.getUniqueId());
    }

    public synchronized boolean createAccount(OfflinePlayer player) {
        cachePlayer(player);
        boolean created = storage.createAccount(player.getUniqueId());
        if (player.getName() != null && !player.getName().isEmpty()) {
            updateNameIfChanged(player);
        }
        markRegisteredPlayer(player);
        if (player.isOnline() && usesLocalBalanceCache()) {
            cachedBalances.putIfAbsent(player.getUniqueId(), storage.getBalance(player.getUniqueId()));
        }
        refreshRegisteredAccountPlaceholdersIfNeeded(created);
        return created;
    }

    public BigDecimal getBalance(OfflinePlayer player) {
        cachePlayer(player);
        return getBalance(player.getUniqueId());
    }

    public synchronized BigDecimal getBalance(UUID uuid) {
        if (usesLocalBalanceCache()) {
            BigDecimal cachedBalance = cachedBalances.get(uuid);
            if (cachedBalance != null) {
                return cachedBalance;
            }

            BigDecimal balance = storage.getBalance(uuid);
            cachedBalances.put(uuid, balance);
            return balance;
        }

        return storage.getBalance(uuid);
    }

    public synchronized void setBalance(OfflinePlayer player, BigDecimal amount) {
        cachePlayer(player);
        BigDecimal normalizedAmount = Money.requireValid(amount);
        storage.setBalance(player.getUniqueId(), normalizedAmount);
        markRegisteredPlayer(player);
        if (usesLocalBalanceCache()) {
            cachedBalances.put(player.getUniqueId(), normalizedAmount);
        } else {
            cachedBalances.remove(player.getUniqueId());
        }
        if (player.getName() != null && !player.getName().isEmpty()) {
            updateNameIfChanged(player);
        }
    }

    public synchronized boolean addBalance(OfflinePlayer player, BigDecimal amount) {
        return adjustBalance(player, amount, true) == StorageBackend.BalanceChange.SUCCESS;
    }

    public synchronized boolean removeBalance(OfflinePlayer player, BigDecimal amount) {
        return adjustBalance(player, amount, false) == StorageBackend.BalanceChange.SUCCESS;
    }

    private StorageBackend.BalanceChange adjustBalance(OfflinePlayer player, BigDecimal amount, boolean deposit) {
        if (!Money.isValid(amount)) return StorageBackend.BalanceChange.LIMIT_EXCEEDED;
        StorageBackend.BalanceChange result = storage.adjustBalance(player.getUniqueId(), amount, deposit);
        cachedBalances.remove(player.getUniqueId());
        if (result == StorageBackend.BalanceChange.SUCCESS) {
            cachePlayer(player);
            markRegisteredPlayer(player);
        }
        return result;
    }

    public synchronized StorageBackend.BalanceChange transfer(OfflinePlayer from, OfflinePlayer to, BigDecimal amount) {
        StorageBackend.BalanceChange result = storage.transfer(from.getUniqueId(), to.getUniqueId(), amount);
        cachedBalances.remove(from.getUniqueId());
        cachedBalances.remove(to.getUniqueId());
        return result;
    }

    private void updateNameIfChanged(OfflinePlayer player) {
        String name = player.getName();
        if (name == null || name.isEmpty()) return;
        UUID uuid = player.getUniqueId();
        if (name.equals(storedPlayerNames.get(uuid))) return;
        storage.updatePlayerName(uuid, name);
        storedPlayerNames.put(uuid, name);
    }

    public List<String> getKnownPlayerNames() {
        List<String> names = new ArrayList<>(knownPlayerDisplayNames.values());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    public List<String> getRegisteredPlayerNames() {
        refreshRegisteredPlayers();
        List<String> names = new ArrayList<>(registeredPlayerDisplayNames.values());
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    public int getRegisteredAccountCount() {
        return storage.getRegisteredAccountCount();
    }

    public List<StorageBackend.AccountBalance> getRegisteredAccounts() {
        return storage.getRegisteredAccounts();
    }

    public synchronized int replaceAccounts(List<StorageBackend.AccountBalance> accounts) {
        cachedBalances.clear();
        knownPlayersByName.clear();
        knownPlayerDisplayNames.clear();
        registeredPlayerDisplayNames.clear();
        storedPlayerNames.clear();

        try {
            storage.replaceAccounts(accounts);
        } catch (RuntimeException exception) {
            try {
                cacheRegisteredPlayers();
            } catch (RuntimeException cacheException) {
                exception.addSuppressed(cacheException);
            }
            try {
                refreshRegisteredAccountPlaceholdersIfNeeded(true);
            } catch (RuntimeException refreshException) {
                exception.addSuppressed(refreshException);
            }
            throw exception;
        }

        for (StorageBackend.AccountBalance account : accounts) {
            String playerName = account.getPlayerName();
            if (playerName == null || playerName.trim().isEmpty()) {
                continue;
            }
            String lowerCaseName = playerName.toLowerCase(Locale.ROOT);
            knownPlayersByName.put(lowerCaseName, account.getUuid());
            knownPlayerDisplayNames.put(lowerCaseName, playerName);
            registeredPlayerDisplayNames.put(lowerCaseName, playerName);
            storedPlayerNames.put(account.getUuid(), playerName);
        }

        refreshRegisteredAccountPlaceholdersIfNeeded(true);
        return accounts.size();
    }

    public StorageType getStorageType() {
        return storage.getType();
    }

    public String getAverageStorageOperationMillisFormatted() {
        return String.format(Locale.US, "%.3f", storage.getTotalStorageAverageMillis());
    }

    public long getTotalStorageOperationCount() {
        return storage.getTotalStorageOperationCount();
    }

    public String getReadStorageAverageMillisFormatted() {
        return String.format(Locale.US, "%.3f", storage.getReadStorageAverageMillis());
    }

    public long getReadStorageOperationCount() {
        return storage.getReadStorageOperationCount();
    }

    public String getWriteStorageAverageMillisFormatted() {
        return String.format(Locale.US, "%.3f", storage.getWriteStorageAverageMillis());
    }

    public long getWriteStorageOperationCount() {
        return storage.getWriteStorageOperationCount();
    }

    public int getLoadedPlayersCount() {
        return cachedBalances.size();
    }

    public int getActiveMysqlConnectionCount() {
        return storage.getActiveMysqlConnectionCount();
    }

    public BigDecimal getMysqlBalanceFromTable(String tableName, UUID uuid) {
        return storage.getMysqlBalanceFromTable(tableName, uuid);
    }

    public List<MysqlEconomyStorage.MysqlTopEntry> getMysqlTopBalancesFromTable(String tableName, int limit) {
        return storage.getMysqlTopBalancesFromTable(tableName, limit);
    }

    public int getMysqlRegisteredAccountCountFromTable(String tableName) {
        return storage.getMysqlRegisteredAccountCountFromTable(tableName);
    }

    public List<TopEntry> getTopEntries(int requestedAmount) {
        if (requestedAmount <= 0) {
            return Collections.emptyList();
        }

        boolean includeZeroBalances = plugin.getConfig().getBoolean("config.top-include-zero-balances", true);
        List<StorageBackend.AccountBalance> topBalances = storage.getTopBalances(requestedAmount);
        if (topBalances.isEmpty()) {
            return Collections.emptyList();
        }

        List<TopEntry> topEntries = new ArrayList<>(topBalances.size());
        for (StorageBackend.AccountBalance accountBalance : topBalances) {
            if (!includeZeroBalances && accountBalance.getBalance().signum() <= 0) {
                continue;
            }

            String playerName = accountBalance.getPlayerName();
            if (playerName == null || playerName.isEmpty()) {
                playerName = getDisplayName(accountBalance.getUuid());
            }
            if (playerName == null || playerName.isEmpty()) {
                playerName = accountBalance.getUuid().toString();
            }

            topEntries.add(new TopEntry(accountBalance.getUuid(), playerName, accountBalance.getBalance()));
            if (topEntries.size() >= requestedAmount) {
                break;
            }
        }

        topEntries.sort(
                Comparator.comparing(TopEntry::getBalance).reversed()
                        .thenComparing(TopEntry::getPlayerName, String.CASE_INSENSITIVE_ORDER)
        );
        return topEntries;
    }

    public int getTopPosition(UUID uuid) {
        List<TopEntry> topEntries = getTopEntries(Integer.MAX_VALUE);
        for (int i = 0; i < topEntries.size(); i++) {
            if (topEntries.get(i).getUuid().equals(uuid)) {
                return i + 1;
            }
        }

        return 0;
    }

    public void cachePlayer(OfflinePlayer player) {
        if (player != null && player.getName() != null && !player.getName().isEmpty()) {
            String lowerCaseName = player.getName().toLowerCase();
            knownPlayersByName.put(lowerCaseName, player.getUniqueId());
            knownPlayerDisplayNames.put(lowerCaseName, player.getName());
        }
    }

    public void clearLoadedPlayerCache() {
        cachedBalances.clear();
    }

    public void cacheKnownPlayers() {
        for (OfflinePlayer offlinePlayer : Bukkit.getOfflinePlayers()) {
            cachePlayer(offlinePlayer);
        }
    }

    private void cacheRegisteredPlayers() {
        registeredPlayerDisplayNames.clear();

        for (StorageBackend.AccountBalance accountBalance : storage.getRegisteredAccounts()) {
            String playerName = accountBalance.getPlayerName();
            if (playerName == null || playerName.isEmpty()) {
                playerName = getDisplayName(accountBalance.getUuid());
            }

            if (playerName == null || playerName.isEmpty()) {
                continue;
            }

            String lowerCaseName = playerName.toLowerCase(Locale.ROOT);
            registeredPlayerDisplayNames.put(lowerCaseName, playerName);
            knownPlayersByName.put(lowerCaseName, accountBalance.getUuid());
            knownPlayerDisplayNames.put(lowerCaseName, playerName);
        }
    }

    private void refreshRegisteredPlayers() {
        cacheRegisteredPlayers();
    }

    private void markRegisteredPlayer(OfflinePlayer player) {
        if (player != null && player.getName() != null && !player.getName().isEmpty()) {
            registeredPlayerDisplayNames.put(player.getName().toLowerCase(), player.getName());
        }
    }

    private void refreshRegisteredAccountPlaceholdersIfNeeded(boolean created) {
        if (!created || !(plugin instanceof Mineconomy)) {
            return;
        }

        ((Mineconomy) plugin).getPluginVariables().refresh((Mineconomy) plugin);
    }

    private boolean usesLocalBalanceCache() {
        return storage.getType() != StorageType.MYSQL;
    }

    public String getDisplayName(UUID uuid) {
        for (Map.Entry<String, UUID> entry : knownPlayersByName.entrySet()) {
            if (!entry.getValue().equals(uuid)) {
                continue;
            }

            String displayName = knownPlayerDisplayNames.get(entry.getKey());
            if (displayName != null && !displayName.isEmpty()) {
                return displayName;
            }
        }

        if (Bukkit.getWorlds().isEmpty()) {
            return null;
        }
        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(uuid);
        if (offlinePlayer.getName() != null && !offlinePlayer.getName().isEmpty()) {
            cachePlayer(offlinePlayer);
            return offlinePlayer.getName();
        }

        if (storage.getType() == StorageType.MYSQL) {
            String resolvedName = playerUtils.getNameFromUUID(uuid);
            if (resolvedName != null && !resolvedName.isEmpty()) {
                String lowerCaseName = resolvedName.toLowerCase(Locale.ROOT);
                knownPlayersByName.put(lowerCaseName, uuid);
                knownPlayerDisplayNames.put(lowerCaseName, resolvedName);
                registeredPlayerDisplayNames.put(lowerCaseName, resolvedName);
                return resolvedName;
            }
        }

        return null;
    }

    public static class TopEntry {
        private final UUID uuid;
        private final String playerName;
        private final BigDecimal balance;

        public TopEntry(UUID uuid, String playerName, BigDecimal balance) {
            this.uuid = uuid;
            this.playerName = playerName;
            this.balance = balance;
        }

        public UUID getUuid() {
            return uuid;
        }

        public String getPlayerName() {
            return playerName;
        }

        public BigDecimal getBalance() {
            return balance;
        }
    }
}
