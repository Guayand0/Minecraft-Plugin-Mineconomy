package dev.guayand0.economy.backend.file;

import java.math.BigDecimal;
import dev.guayand0.economy.backend.AbstractStorageBackend;
import dev.guayand0.economy.backend.StorageBackend;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public abstract class AbstractFileEconomyStorage extends AbstractStorageBackend {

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
    protected List<AccountBalance> doGetTopBalances(int limit) {
        if (limit <= 0) {
            return new ArrayList<>();
        }

        synchronized (reusableBalances) {
            List<AccountBalance> balances = loadBalances(reusableBalances);
            if (balances.isEmpty()) {
                return new ArrayList<>();
            }

            balances.sort(
                    Comparator.comparing(StorageBackend.AccountBalance::getBalance).reversed()
                            .thenComparing(accountBalance -> accountBalance.getUuid().toString(), String.CASE_INSENSITIVE_ORDER)
            );

            int resultSize = Math.min(limit, balances.size());
            List<AccountBalance> result = new ArrayList<>(resultSize);
            for (int i = 0; i < resultSize; i++) {
                result.add(balances.get(i));
            }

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
