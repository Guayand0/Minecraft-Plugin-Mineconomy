package dev.guayand0.economy.backend;

import java.math.BigDecimal;
import dev.guayand0.economy.Money;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public abstract class AbstractStorageBackend implements StorageBackend {

    protected static final String BALANCE_PATH = "balance";
    protected static final String PLAYER_NAME_PATH = "player_name";

    protected final Plugin plugin;
    protected final File rootFolder;
    private final AtomicLong totalStorageOperationNanos = new AtomicLong();
    private final AtomicLong totalStorageOperationCount = new AtomicLong();
    private final AtomicLong readStorageOperationNanos = new AtomicLong();
    private final AtomicLong readStorageOperationCount = new AtomicLong();
    private final AtomicLong writeStorageOperationNanos = new AtomicLong();
    private final AtomicLong writeStorageOperationCount = new AtomicLong();

    protected AbstractStorageBackend(Plugin plugin) {
        this.plugin = plugin;
        this.rootFolder = new File(plugin.getDataFolder(), "player_economy");
        ensureFolderExists(rootFolder);
    }

    @Override
    public final synchronized boolean hasAccount(UUID uuid) {
        long startedAt = System.nanoTime();
        try {
            return doHasAccount(uuid);
        } finally {
            recordReadStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized boolean createAccount(UUID uuid) {
        long startedAt = System.nanoTime();
        try {
            return doCreateAccount(uuid);
        } finally {
            recordWriteStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized void clearAccounts() {
        long startedAt = System.nanoTime();
        try {
            doClearAccounts();
        } finally {
            recordWriteStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized void replaceAccounts(List<AccountBalance> accounts) {
        if (accounts == null) {
            throw new IllegalArgumentException("Accounts cannot be null");
        }
        for (AccountBalance account : accounts) {
            if (account == null || account.getUuid() == null || !Money.isValid(account.getBalance())) {
                throw new IllegalArgumentException("Imported account contains invalid account data");
            }
        }

        long startedAt = System.nanoTime();
        try {
            doReplaceAccounts(accounts);
        } finally {
            recordWriteStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized void updatePlayerName(UUID uuid, String playerName) {
        if (playerName == null || playerName.trim().isEmpty()) {
            return;
        }

        long startedAt = System.nanoTime();
        try {
            doUpdatePlayerName(uuid, playerName);
        } finally {
            recordWriteStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized BigDecimal getBalance(UUID uuid) {
        long startedAt = System.nanoTime();
        try {
            return Money.fromStorage(doGetBalance(uuid));
        } finally {
            recordReadStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized void setBalance(UUID uuid, BigDecimal amount) {
        long startedAt = System.nanoTime();
        try {
            doSetBalance(uuid, Money.requireValid(amount));
        } finally {
            recordWriteStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized BalanceChange adjustBalance(UUID uuid, BigDecimal amount, boolean deposit) {
        amount = Money.requireValid(amount);
        long startedAt = System.nanoTime();
        try {
            return doAdjustBalance(uuid, amount, deposit);
        } finally {
            recordWriteStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized BalanceChange transfer(UUID from, UUID to, BigDecimal amount) {
        amount = Money.requireValid(amount);
        if (from.equals(to)) {
            throw new IllegalArgumentException("Cannot transfer to the same account");
        }
        long startedAt = System.nanoTime();
        try {
            return doTransfer(from, to, amount);
        } finally {
            recordWriteStorageOperation(startedAt);
        }
    }

    protected BalanceChange doAdjustBalance(UUID uuid, BigDecimal amount, boolean deposit) {
        BigDecimal current = Money.fromStorage(doGetBalance(uuid));
        BigDecimal next = deposit ? current.add(amount) : current.subtract(amount);
        if (next.signum() < 0) return BalanceChange.INSUFFICIENT_FUNDS;
        if (!Money.isValid(next)) return BalanceChange.LIMIT_EXCEEDED;
        if (amount.signum() != 0) doSetBalance(uuid, next);
        return BalanceChange.SUCCESS;
    }

    protected BalanceChange doTransfer(UUID from, UUID to, BigDecimal amount) {
        BigDecimal sender = Money.fromStorage(doGetBalance(from));
        BigDecimal recipient = Money.fromStorage(doGetBalance(to));
        if (sender.compareTo(amount) < 0) return BalanceChange.INSUFFICIENT_FUNDS;
        BigDecimal next = recipient.add(amount);
        if (!Money.isValid(next)) return BalanceChange.LIMIT_EXCEEDED;
        if (amount.signum() == 0) return BalanceChange.SUCCESS;
        doSetBalance(from, sender.subtract(amount));
        try {
            doSetBalance(to, next);
        } catch (RuntimeException exception) {
            try {
                doSetBalance(from, sender);
            } catch (RuntimeException rollbackException) {
                exception.addSuppressed(rollbackException);
            }
            throw exception;
        }
        return BalanceChange.SUCCESS;
    }

    @Override
    public final synchronized List<AccountBalance> getTopBalances(int limit) {
        long startedAt = System.nanoTime();
        try {
            return doGetTopBalances(limit);
        } finally {
            recordReadStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized List<AccountBalance> getRegisteredAccounts() {
        long startedAt = System.nanoTime();
        try {
            return doGetRegisteredAccounts();
        } finally {
            recordReadStorageOperation(startedAt);
        }
    }

    @Override
    public final synchronized int getRegisteredAccountCount() {
        long startedAt = System.nanoTime();
        try {
            return doGetRegisteredAccountCount();
        } finally {
            recordReadStorageOperation(startedAt);
        }
    }

    @Override
    public double getTotalStorageAverageMillis() {
        long count = totalStorageOperationCount.get();
        if (count <= 0L) {
            return 0.0D;
        }

        return nanosToMillis(totalStorageOperationNanos.get()) / count;
    }

    @Override
    public long getTotalStorageOperationCount() {
        return totalStorageOperationCount.get();
    }

    @Override
    public double getReadStorageAverageMillis() {
        long count = readStorageOperationCount.get();
        if (count <= 0L) {
            return 0.0D;
        }

        return nanosToMillis(readStorageOperationNanos.get()) / count;
    }

    @Override
    public long getReadStorageOperationCount() {
        return readStorageOperationCount.get();
    }

    @Override
    public double getWriteStorageAverageMillis() {
        long count = writeStorageOperationCount.get();
        if (count <= 0L) {
            return 0.0D;
        }

        return nanosToMillis(writeStorageOperationNanos.get()) / count;
    }

    @Override
    public long getWriteStorageOperationCount() {
        return writeStorageOperationCount.get();
    }

    protected File getTypeFolder() {
        return new File(rootFolder, getType().name());
    }

    protected void ensureFolderExists(File folder) {
        if (!folder.exists()) {
            folder.mkdirs();
        }
    }

    private void recordReadStorageOperation(long startedAt) {
        long elapsedNanos = System.nanoTime() - startedAt;
        totalStorageOperationNanos.addAndGet(elapsedNanos);
        totalStorageOperationCount.incrementAndGet();
        readStorageOperationNanos.addAndGet(elapsedNanos);
        readStorageOperationCount.incrementAndGet();
    }

    private void recordWriteStorageOperation(long startedAt) {
        long elapsedNanos = System.nanoTime() - startedAt;
        totalStorageOperationNanos.addAndGet(elapsedNanos);
        totalStorageOperationCount.incrementAndGet();
        writeStorageOperationNanos.addAndGet(elapsedNanos);
        writeStorageOperationCount.incrementAndGet();
    }

    private double nanosToMillis(long nanos) {
        return nanos / 1_000_000.0D;
    }

    protected abstract boolean doHasAccount(UUID uuid);

    protected abstract boolean doCreateAccount(UUID uuid);

    protected abstract void doClearAccounts();

    protected void doReplaceAccounts(List<AccountBalance> accounts) {
        doClearAccounts();
        for (AccountBalance account : accounts) {
            doCreateAccount(account.getUuid());
            if (account.getPlayerName() != null && !account.getPlayerName().trim().isEmpty()) {
                doUpdatePlayerName(account.getUuid(), account.getPlayerName());
            }
            doSetBalance(account.getUuid(), Money.requireValid(account.getBalance()));
        }
    }

    protected abstract BigDecimal doGetBalance(UUID uuid);

    protected abstract void doSetBalance(UUID uuid, BigDecimal amount);

    protected abstract void doUpdatePlayerName(UUID uuid, String playerName);

    protected List<AccountBalance> doGetRegisteredAccounts() {
        return doGetTopBalances(Integer.MAX_VALUE);
    }

    protected int doGetRegisteredAccountCount() {
        return doGetRegisteredAccounts().size();
    }

    protected abstract List<AccountBalance> doGetTopBalances(int limit);
}
