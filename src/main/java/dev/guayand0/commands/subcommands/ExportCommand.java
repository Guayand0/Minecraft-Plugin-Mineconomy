package dev.guayand0.commands.subcommands;

import dev.guayand0.Mineconomy;
import dev.guayand0.economy.backend.StorageBackend;
import dev.guayand0.utils.CsvFileManager;
import dev.guayand0.utils.EconomyPlaceholders;
import org.bukkit.command.CommandSender;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

public final class ExportCommand {

    private static final DateTimeFormatter FILE_NAME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS");

    private final Mineconomy plugin;
    private final CsvFileManager csvFileManager = new CsvFileManager();

    public ExportCommand(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public boolean exportAccounts(CommandSender sender) {
        Map<String, String> placeholders = EconomyPlaceholders.copyBase(plugin);
        long startedAt = System.nanoTime();
        try {
            List<StorageBackend.AccountBalance> accounts = plugin.getEconomyManager().getRegisteredAccounts();
            writeCsv(accounts);
            placeholders.put("%amount%", String.valueOf(accounts.size()));
            placeholders.put("%exportStorageMs%", String.valueOf((System.nanoTime() - startedAt) / 1_000_000L));
            plugin.getSendMessage().sendMessage(sender, "messages.export.success", placeholders);
        } catch (Exception exception) {
            plugin.getLogger().log(Level.SEVERE, "Could not export economy accounts to CSV", exception);
            plugin.getSendMessage().sendMessage(sender, "messages.export.failed", placeholders);
        }
        return true;
    }

    private void writeCsv(List<StorageBackend.AccountBalance> accounts) throws IOException {
        Path exportFolder = plugin.getDataFolder().toPath().resolve("exports");

        String baseName = LocalDateTime.now().format(FILE_NAME_FORMAT);
        Path outputFile = createUniqueOutputPath(exportFolder, baseName);
        csvFileManager.writeAccounts(outputFile, accounts);
    }

    private Path createUniqueOutputPath(Path exportFolder, String baseName) {
        Path outputFile = exportFolder.resolve(baseName + ".csv");
        int suffix = 1;
        while (Files.exists(outputFile)) {
            outputFile = exportFolder.resolve(baseName + "-" + suffix++ + ".csv");
        }
        return outputFile;
    }

}
