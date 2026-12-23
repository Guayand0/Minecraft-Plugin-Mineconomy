package dev.guayand0.commands;

import java.math.BigDecimal;
import dev.guayand0.Mineconomy;
import dev.guayand0.commands.subcommands.TopSubCommand;
import dev.guayand0.utils.EconomyPlaceholders;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

public abstract class AbstractBalanceCommand implements CommandExecutor {

    protected static final int DEFAULT_TOP_SIZE = 10;
    protected static final int MAX_TOP_SIZE = 20;

    protected final Mineconomy plugin;
    private final TopSubCommand topSubCommand;

    protected AbstractBalanceCommand(Mineconomy plugin) {
        this.plugin = plugin;
        this.topSubCommand = new TopSubCommand(plugin);
    }

    protected Map<String, String> createPlaceholders() {
        return EconomyPlaceholders.copyBase(plugin);
    }

    protected boolean handleSelfBalance(CommandSender sender, boolean isAdmin, Map<String, String> ph) {
        if (!sender.hasPermission("mineconomy.use") && !isAdmin) {
            plugin.getSendMessage().sendMessage(sender, "messages.no-permission", ph);
            return true;
        }

        if (!(sender instanceof Player)) {
            plugin.getSendMessage().sendMessage(sender, "messages.only-players", ph);
            return true;
        }

        sendBalanceMessage(sender, (Player) sender, ph);
        return true;
    }

    protected boolean sendTargetBalance(CommandSender sender, String targetName, Map<String, String> ph) {
        OfflinePlayer target = plugin.getEconomyManager().findPlayer(targetName);
        if (target == null) {
            ph.put("%target%", targetName);
            plugin.getSendMessage().sendMessage(sender, "messages.player-not-found", ph);
            return true;
        }

        sendBalanceMessage(sender, target, ph);
        return true;
    }

    protected void sendBalanceMessage(CommandSender sender, OfflinePlayer target, Map<String, String> ph) {
        BigDecimal balance = plugin.getEconomyManager().getBalance(target);
        EconomyPlaceholders.putTarget(ph, target.getName() != null ? target.getName()
                : plugin.getEconomyManager().getDisplayName(target.getUniqueId()));
        EconomyPlaceholders.putAmount(ph, plugin.getAmountFormatter(), balance);
        EconomyPlaceholders.putBalance(ph, plugin.getAmountFormatter(), balance);
        plugin.getSendMessage().sendMessage(sender, "messages.balance.show", ph);
    }

    protected boolean sendTopBalance(CommandSender sender, int requestedTopSize, Map<String, String> ph) {
        return topSubCommand.sendTopBalance(sender, requestedTopSize, ph);
    }

    protected int parseTopSize(String rawTopSize) {
        try {
            int topSize = Integer.parseInt(rawTopSize);
            return topSize > 0 ? Math.min(topSize, MAX_TOP_SIZE) : DEFAULT_TOP_SIZE;
        } catch (NumberFormatException exception) {
            return DEFAULT_TOP_SIZE;
        }
    }
}
