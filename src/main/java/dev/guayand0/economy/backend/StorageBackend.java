package dev.guayand0.economy.backend;

import java.math.BigDecimal;
import dev.guayand0.economy.Money;
import dev.guayand0.economy.type.StorageType;

import java.util.List;
import java.util.UUID;

public interface StorageBackend {
    StorageType getType();

    boolean hasAccount(UUID uuid);

    boolean createAccount(UUID uuid);

    void clearAccounts();

    void replaceAccounts(List<AccountBalance> accounts);

    void updatePlayerName(UUID uuid, String playerName);

    BigDecimal getBalance(UUID uuid);

    void setBalance(UUID uuid, BigDecimal amount);

    BalanceChange adjustBalance(UUID uuid, BigDecimal amount, boolean deposit);

    BalanceChange transfer(UUID from, UUID to, BigDecimal amount);

    enum BalanceChange {
        SUCCESS, INSUFFICIENT_FUNDS, LIMIT_EXCEEDED
    }

    double getTotalStorageAverageMillis();

    long getTotalStorageOperationCount();

    double getReadStorageAverageMillis();

    long getReadStorageOperationCount();

    double getWriteStorageAverageMillis();

    long getWriteStorageOperationCount();

    List<AccountBalance> getRegisteredAccounts();

    int getRegisteredAccountCount();

    List<AccountBalance> getTopBalances(int limit);

    void close();

    final class AccountBalance {
        private final UUID uuid;
        private final String playerName;
        private final BigDecimal balance;

        public AccountBalance(UUID uuid, String playerName, BigDecimal balance) {
            this.uuid = uuid;
            this.playerName = playerName;
            this.balance = Money.fromStorage(balance);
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
