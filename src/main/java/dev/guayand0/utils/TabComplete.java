package dev.guayand0.utils;

import dev.guayand0.Mineconomy;
import dev.guayand0.commands.PayCommand;
import dev.guayand0.commands.subcommands.ImportCommand;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class TabComplete implements TabCompleter {

    private static final long PLAYER_SNAPSHOT_CACHE_MILLIS = 2000L;

    private final Mineconomy plugin;
    private final PayCommand payCommand;
    private final ImportCommand importCommand;
    private final Map<String, PlayerSnapshot> playerSnapshots = new ConcurrentHashMap<>();

    public TabComplete(Mineconomy plugin, PayCommand payCommand, ImportCommand importCommand) {
        this.plugin = plugin;
        this.payCommand = payCommand;
        this.importCommand = importCommand;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {

        if (args.length == 0) {
            return Collections.emptyList();
        }

        List<String> completions = new ArrayList<>();
        String currentArg = args[args.length - 1].toLowerCase(Locale.ROOT);

        boolean hasAdminPermission = sender.hasPermission(plugin.getName().toLowerCase() + ".admin");

        if (command.getName().equalsIgnoreCase(plugin.getName().toLowerCase())) {

            if (!hasAdminPermission) {
                return new ArrayList<>();
            }

            if (args.length == 1) {
                completions.addAll(Arrays.asList("help", "reload", "info", "export", "import"));
            } else if (args.length == 2 && "import".equalsIgnoreCase(args[0])) {
                completions.addAll(importCommand.getAvailableFiles());
                if (importCommand.hasPendingImport(sender)) {
                    completions.add("confirm");
                }
            }

        } else if (command.getName().equalsIgnoreCase("meco")) {

            if (!hasAdminPermission) {
                return new ArrayList<>();
            }

            if (args.length == 1) {
                completions.addAll(Arrays.asList("set", "add", "take"));

            } else if (args.length == 2) {

                if (Arrays.asList("set", "add", "take").contains(args[0].toLowerCase(Locale.ROOT))) {
                    completions.addAll(getPlayerSnapshot(sender, "meco:" + args[0].toLowerCase(Locale.ROOT)));
                }

            } else if (args.length == 3) {

                if (Arrays.asList("set", "add", "take").contains(args[0].toLowerCase(Locale.ROOT))) {
                    completions.add("0");
                }

            }

        } else if (Arrays.asList("balance", "money").contains(command.getName().toLowerCase())) {
            if (!plugin.getConfig().getBoolean("config.balance-command-enabled", true)) {
                return Collections.emptyList();
            }

            if (args.length == 1) {
                if (sender.hasPermission("mineconomy.use.top")) {
                    completions.add("top");
                }
                if (hasAdminPermission) {
                    completions.addAll(getPlayerSnapshot(sender, command.getName().toLowerCase()));
                }
            } else if (args.length == 2 && "top".equalsIgnoreCase(args[0])) {
                completions.addAll(Arrays.asList("1", "3", "5"));
            }
        } else if (command.getName().equalsIgnoreCase("pay")) {
            if (!plugin.getConfig().getBoolean("config.pay-command-enabled", true)) {
                return Collections.emptyList();
            }

            if (args.length == 1) {
                completions.addAll(getPlayerSnapshot(sender, "pay"));
            } else if (args.length == 2) {
                completions.addAll(Arrays.asList("0"));
                if (payCommand.hasPendingPaymentFor(sender, args[0])) {
                    completions.add("confirm");
                }
            }
        }

        return filterAndSort(completions, currentArg);
    }

    private List<String> filterAndSort(List<String> completions, String currentArg) {
        return completions.stream()
                .distinct()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(currentArg))
                .collect(Collectors.toList());
    }

    private List<String> getPlayerSnapshot(CommandSender sender, String contextKey) {
        long now = System.currentTimeMillis();
        String senderKey = sender.getName().toLowerCase(Locale.ROOT) + "|" + contextKey;
        PlayerSnapshot snapshot = playerSnapshots.get(senderKey);

        if (snapshot != null && snapshot.expiresAtMillis > now) {
            return snapshot.playerNames;
        }

        List<String> playerNames = new ArrayList<>(plugin.getEconomyManager().getRegisteredPlayerNames());
        playerSnapshots.put(senderKey, new PlayerSnapshot(playerNames, now + PLAYER_SNAPSHOT_CACHE_MILLIS));
        return playerNames;
    }

    private List<String> getTopAndPlayersSnapshot(CommandSender sender, String contextKey) {
        List<String> completions = new ArrayList<>();
        completions.add("top");
        completions.addAll(getPlayerSnapshot(sender, contextKey));
        return completions;
    }

    private static class PlayerSnapshot {
        private final List<String> playerNames;
        private final long expiresAtMillis;

        private PlayerSnapshot(List<String> playerNames, long expiresAtMillis) {
            this.playerNames = playerNames;
            this.expiresAtMillis = expiresAtMillis;
        }
    }
}
