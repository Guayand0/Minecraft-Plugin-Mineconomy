package dev.guayand0.commands.subcommands;

import dev.guayand0.Mineconomy;
import dev.guayand0.economy.backend.StorageBackend;
import dev.guayand0.utils.CsvFileManager;
import dev.guayand0.utils.EconomyPlaceholders;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class ImportCommand {

    private static final long PENDING_IMPORT_TIMEOUT_MILLIS = 10_000L;
    private static final long PENDING_IMPORT_TIMEOUT_TICKS = PENDING_IMPORT_TIMEOUT_MILLIS / 50L;
    private static final int EXPORT_TIMESTAMP_LENGTH = 23;
    private static final DateTimeFormatter EXPORT_TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd_HH-mm-ss-SSS", Locale.ROOT);

    private final Mineconomy plugin;
    private final CsvFileManager csvFileManager = new CsvFileManager();
    private final Map<String, PendingImport> pendingImports = new ConcurrentHashMap<>();

    public ImportCommand(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public boolean execute(CommandSender sender, String[] args) {
        if (args.length != 2) {
            plugin.getSendMessage().sendMessage(sender, "messages.admin-help", plugin.getPlaceholders());
            return true;
        }

        if ("confirm".equalsIgnoreCase(args[1])) {
            return confirmImport(sender);
        }
        return stageImport(sender, args[1]);
    }

    public boolean hasPendingImport(CommandSender sender) {
        PendingImport pendingImport = pendingImports.get(getSenderKey(sender));
        if (pendingImport == null) {
            return false;
        }
        return pendingImport.expiresAtMillis > System.currentTimeMillis();
    }

    public List<String> getAvailableFiles() {
        Path exportsFolder = getExportsFolder();
        if (!Files.isDirectory(exportsFolder)) {
            return Collections.emptyList();
        }

        try (Stream<Path> files = Files.list(exportsFolder)) {
            List<TimestampedExport> timestampedExports = files
                    .filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
                    .map(file -> file.getFileName().toString())
                    .filter(fileName -> fileName.toLowerCase(Locale.ROOT).endsWith(".csv"))
                    .map(this::parseTimestampedExport)
                    .filter(export -> export != null)
                    .collect(Collectors.toList());

            TimestampedExport latest = null;
            for (TimestampedExport candidate : timestampedExports) {
                if (latest == null || isNewer(candidate, latest)) {
                    latest = candidate;
                }
            }
            return latest == null ? Collections.emptyList() : Collections.singletonList(latest.fileName);
        } catch (IOException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not list CSV exports for tab completion", exception);
            return Collections.emptyList();
        }
    }

    private TimestampedExport parseTimestampedExport(String fileName) {
        String baseName = fileName.substring(0, fileName.length() - 4);
        if (baseName.length() < EXPORT_TIMESTAMP_LENGTH) {
            return null;
        }

        try {
            LocalDateTime timestamp = LocalDateTime.parse(
                    baseName.substring(0, EXPORT_TIMESTAMP_LENGTH),
                    EXPORT_TIMESTAMP_FORMAT
            );
            int sequence = 0;
            if (baseName.length() > EXPORT_TIMESTAMP_LENGTH) {
                String suffix = baseName.substring(EXPORT_TIMESTAMP_LENGTH);
                if (!suffix.startsWith("-") || suffix.length() == 1) {
                    return null;
                }
                sequence = Integer.parseInt(suffix.substring(1));
            }
            return new TimestampedExport(fileName, timestamp, sequence);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private boolean isNewer(TimestampedExport candidate, TimestampedExport current) {
        int timestampOrder = candidate.timestamp.compareTo(current.timestamp);
        if (timestampOrder != 0) {
            return timestampOrder > 0;
        }
        return candidate.sequence > current.sequence;
    }

    private boolean stageImport(CommandSender sender, String fileName) {
        Map<String, String> placeholders = EconomyPlaceholders.copyBase(plugin);
        try {
            Path file = resolveImportFile(fileName);
            List<StorageBackend.AccountBalance> accounts = csvFileManager.readAccounts(file);
            PendingImport pendingImport = new PendingImport(
                    fileName,
                    accounts,
                    System.currentTimeMillis() + PENDING_IMPORT_TIMEOUT_MILLIS
            );
            String senderKey = getSenderKey(sender);
            pendingImports.put(senderKey, pendingImport);
            scheduleExpiration(sender, senderKey, pendingImport);

            placeholders.put("%amount%", String.valueOf(accounts.size()));
            plugin.getSendMessage().sendMessage(sender, "messages.import.confirmation", placeholders);
        } catch (IOException | SecurityException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not read economy CSV import file: " + fileName, exception);
            plugin.getSendMessage().sendMessage(sender, "messages.import.invalid-file", placeholders);
        }
        return true;
    }

    private boolean confirmImport(CommandSender sender) {
        String senderKey = getSenderKey(sender);
        PendingImport pendingImport = pendingImports.get(senderKey);
        Map<String, String> placeholders = EconomyPlaceholders.copyBase(plugin);
        if (pendingImport == null) {
            plugin.getSendMessage().sendMessage(sender, "messages.import.no-pending", placeholders);
            return true;
        }

        if (pendingImport.expiresAtMillis <= System.currentTimeMillis()) {
            pendingImports.remove(senderKey, pendingImport);
            plugin.getSendMessage().sendMessage(sender, "messages.import.expired", placeholders);
            return true;
        }

        if (!pendingImports.remove(senderKey, pendingImport)) {
            plugin.getSendMessage().sendMessage(sender, "messages.import.no-pending", placeholders);
            return true;
        }

        try {
            long startedAt = System.nanoTime();
            int importedAccounts = plugin.getEconomyManager().replaceAccounts(pendingImport.accounts);
            placeholders.put("%amount%", String.valueOf(importedAccounts));
            placeholders.put("%importStorageMs%", String.valueOf((System.nanoTime() - startedAt) / 1_000_000L));
            plugin.getSendMessage().sendMessage(sender, "messages.import.success", placeholders);
        } catch (Exception exception) {
            plugin.getLogger().log(Level.SEVERE,
                    "Could not import economy accounts from " + pendingImport.fileName, exception);
            plugin.getSendMessage().sendMessage(sender, "messages.import.failed", placeholders);
        }
        return true;
    }

    private Path resolveImportFile(String fileName) throws IOException {
        if (fileName == null || fileName.trim().isEmpty()
                || fileName.contains("/") || fileName.contains("\\")
                || !fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new IOException("Import requires a CSV filename from the exports folder");
        }

        Path exportsFolder = getExportsFolder().toAbsolutePath().normalize();
        Path file = exportsFolder.resolve(fileName).normalize();
        if (!exportsFolder.equals(file.getParent())
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("CSV import file was not found in the exports folder");
        }
        return file;
    }

    private Path getExportsFolder() {
        return plugin.getDataFolder().toPath().resolve("exports");
    }

    private void scheduleExpiration(CommandSender sender, String senderKey, PendingImport pendingImport) {
        if (sender instanceof Player) {
            Player player = (Player) sender;
            plugin.schedulerCompat.runPlayerLater(
                    player,
                    () -> expirePendingImport(player, senderKey, pendingImport),
                    () -> pendingImports.remove(senderKey, pendingImport),
                    PENDING_IMPORT_TIMEOUT_TICKS
            );
        } else {
            plugin.schedulerCompat.runGlobalLater(
                    () -> expirePendingImport(sender, senderKey, pendingImport),
                    PENDING_IMPORT_TIMEOUT_TICKS
            );
        }
    }

    private void expirePendingImport(CommandSender sender, String senderKey, PendingImport pendingImport) {
        if (!pendingImports.remove(senderKey, pendingImport)) {
            return;
        }
        plugin.getSendMessage().sendMessage(
                sender,
                "messages.import.expired",
                EconomyPlaceholders.copyBase(plugin)
        );
    }

    private String getSenderKey(CommandSender sender) {
        if (sender instanceof Player) {
            return "player:" + ((Player) sender).getUniqueId();
        }
        return "sender:" + sender.getClass().getName() + ":" + sender.getName().toLowerCase(Locale.ROOT);
    }

    private static final class PendingImport {
        private final String fileName;
        private final List<StorageBackend.AccountBalance> accounts;
        private final long expiresAtMillis;

        private PendingImport(
                String fileName,
                List<StorageBackend.AccountBalance> accounts,
                long expiresAtMillis
        ) {
            this.fileName = fileName;
            this.accounts = Collections.unmodifiableList(new ArrayList<>(accounts));
            this.expiresAtMillis = expiresAtMillis;
        }
    }

    private static final class TimestampedExport {
        private final String fileName;
        private final LocalDateTime timestamp;
        private final int sequence;

        private TimestampedExport(String fileName, LocalDateTime timestamp, int sequence) {
            this.fileName = fileName;
            this.timestamp = timestamp;
            this.sequence = sequence;
        }
    }

}
