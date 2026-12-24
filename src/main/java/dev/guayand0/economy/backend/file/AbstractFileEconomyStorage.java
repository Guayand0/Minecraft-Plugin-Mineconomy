package dev.guayand0.economy.backend.file;

import java.math.BigDecimal;
import dev.guayand0.economy.backend.AbstractStorageBackend;
import dev.guayand0.economy.backend.StorageBackend;
import dev.guayand0.economy.Money;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.UUID;

public abstract class AbstractFileEconomyStorage<T> extends AbstractStorageBackend {

    private final List<AccountBalance> reusableBalances = new ArrayList<>();

    protected AbstractFileEconomyStorage(Plugin plugin) {
        super(plugin);
        ensureFolderExists(getTypeFolder());
    }

    @Override
    protected boolean doHasAccount(UUID uuid) {
        return getAccountFile(uuid).exists();
    }

    @Override
    protected boolean doCreateAccount(UUID uuid) {
        if (doHasAccount(uuid)) {
            return false;
        }

        doSetBalance(uuid, BigDecimal.ZERO);
        return true;
    }

    @Override
    protected void doClearAccounts() {
        File[] files = getTypeFolder().listFiles((dir, name) -> name.toLowerCase().endsWith(getFileExtension()));
        if (files == null) {
            throw new IllegalStateException("Could not list economy account files for " + getType());
        }
        for (File file : files) {
            if (!file.delete()) {
                throw new IllegalStateException("Could not delete economy account file: " + file.getName());
            }
        }
    }

    @Override
    protected BalanceChange doAdjustBalance(UUID uuid, BigDecimal amount, boolean deposit) {
        File file = getAccountFile(uuid);
        T document = readDocument(file);
        BigDecimal current = Money.fromStorage(documentBalance(document));
        BigDecimal next = deposit ? current.add(amount) : current.subtract(amount);
        if (next.signum() < 0) return BalanceChange.INSUFFICIENT_FUNDS;
        if (!Money.isValid(next)) return BalanceChange.LIMIT_EXCEEDED;
        if (amount.signum() != 0) {
            setDocumentBalance(document, next);
            saveDocument(file, document);
        }
        return BalanceChange.SUCCESS;
    }

    @Override
    protected BalanceChange doTransfer(UUID from, UUID to, BigDecimal amount) {
        File senderFile = getAccountFile(from);
        File recipientFile = getAccountFile(to);
        T sender = readDocument(senderFile);
        T recipient = readDocument(recipientFile);
        BigDecimal balance = Money.fromStorage(documentBalance(sender));
        BigDecimal received = Money.fromStorage(documentBalance(recipient)).add(amount);
        if (balance.compareTo(amount) < 0) return BalanceChange.INSUFFICIENT_FUNDS;
        if (!Money.isValid(received)) return BalanceChange.LIMIT_EXCEEDED;
        if (amount.signum() == 0) return BalanceChange.SUCCESS;
        setDocumentBalance(sender, balance.subtract(amount));
        setDocumentBalance(recipient, received);
        saveDocument(senderFile, sender);
        try {
            saveDocument(recipientFile, recipient);
        } catch (RuntimeException exception) {
            try {
                setDocumentBalance(sender, balance);
                saveDocument(senderFile, sender);
            } catch (RuntimeException rollbackException) {
                exception.addSuppressed(rollbackException);
            }
            throw exception;
        }
        return BalanceChange.SUCCESS;
    }

    protected abstract T readDocument(File file);

    protected abstract BigDecimal documentBalance(T document);

    protected abstract void setDocumentBalance(T document, BigDecimal balance);

    protected abstract void saveDocument(File file, T document);

    @Override
    protected List<AccountBalance> doGetTopBalances(int limit) {
        if (limit <= 0) {
            return new ArrayList<>();
        }

        synchronized (reusableBalances) {
            List<AccountBalance> balances = loadBalances(reusableBalances);
            if (balances.isEmpty()) {
                return new ArrayList<>();
            }

            Comparator<AccountBalance> order = Comparator.comparing(StorageBackend.AccountBalance::getBalance).reversed()
                    .thenComparing(accountBalance -> accountBalance.getUuid().toString(), String.CASE_INSENSITIVE_ORDER);
            List<AccountBalance> result;
            if (limit >= balances.size()) {
                result = new ArrayList<>(balances);
            } else {
                PriorityQueue<AccountBalance> best = new PriorityQueue<>(limit, order.reversed());
                for (AccountBalance balance : balances) {
                    if (best.size() < limit) {
                        best.add(balance);
                    } else if (order.compare(balance, best.peek()) < 0) {
                        best.poll();
                        best.add(balance);
                    }
                }
                result = new ArrayList<>(best);
            }
            result.sort(order);

            reusableBalances.clear();
            return result;
        }
    }

    @Override
    protected List<AccountBalance> doGetRegisteredAccounts() {
        synchronized (reusableBalances) {
            List<AccountBalance> balances = loadBalances(reusableBalances);
            List<AccountBalance> result = new ArrayList<>(balances);
            reusableBalances.clear();
            return result;
        }
    }

    @Override
    protected int doGetRegisteredAccountCount() {
        File[] files = getTypeFolder().listFiles((dir, name) -> name.toLowerCase().endsWith(getFileExtension()));
        return files == null ? 0 : files.length;
    }

    @Override
    public void close() {
    }

    protected File getAccountFile(UUID uuid) {
        return new File(getTypeFolder(), uuid + getFileExtension());
    }

    protected UUID parseUuid(String fileName) {
        if (!fileName.toLowerCase().endsWith(getFileExtension())) {
            return null;
        }

        try {
            return UUID.fromString(fileName.substring(0, fileName.length() - getFileExtension().length()));
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private List<AccountBalance> loadBalances(List<AccountBalance> target) {
        target.clear();

        File[] files = getTypeFolder().listFiles((dir, name) -> name.toLowerCase().endsWith(getFileExtension()));
        if (files == null || files.length == 0) {
            return target;
        }

        for (File file : files) {
            UUID uuid = parseUuid(file.getName());
            if (uuid == null) {
                continue;
            }

            target.add(readAccountBalance(file, uuid));
        }

        return target;
    }

    protected abstract String getFileExtension();

    protected abstract AccountBalance readAccountBalance(File file, UUID uuid);
}
