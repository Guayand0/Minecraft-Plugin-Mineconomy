package dev.guayand0.commands;

import java.math.BigDecimal;
import dev.guayand0.economy.Money;
import dev.guayand0.economy.backend.StorageBackend.BalanceChange;
import dev.guayand0.Mineconomy;
import dev.guayand0.utils.EconomyPlaceholders;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Map;

public class PayCommand implements CommandExecutor {

    private final Mineconomy plugin;

    public PayCommand(Mineconomy plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Map<String, String> ph = EconomyPlaceholders.copyBase(plugin);

        if (!plugin.getConfig().getBoolean("config.pay-command-enabled", true)) {
            return true;
        }

        if (!(sender instanceof Player)) {
            plugin.getSendMessage().sendMessage(sender, "messages.only-players", ph);
            return true;
        }

        if (!sender.hasPermission("mineconomy.use")) {
            plugin.getSendMessage().sendMessage(sender, "messages.no-permission", ph);
            return true;
        }

        if (args.length != 2) {
            plugin.getSendMessage().sendMessage(sender, "messages.help", ph);
            return true;
        }

        Player player = (Player) sender;
        OfflinePlayer target = plugin.getEconomyManager().findPlayer(args[0]);
        if (target == null) {
            EconomyPlaceholders.putTarget(ph, args[0]);
            plugin.getSendMessage().sendMessage(sender, "messages.player-not-found", ph);
            return true;
        }

        if (player.getUniqueId().equals(target.getUniqueId())) {
            plugin.getSendMessage().sendMessage(sender, "messages.pay.self", ph);
            return true;
        }

        BigDecimal amount = parseAmount(sender, ph, args[1]);
        if (amount == null) {
            return true;
        }

        BalanceChange result = plugin.getEconomyManager().transfer(player, target, amount);
        if (result == BalanceChange.LIMIT_EXCEEDED) {
            plugin.getSendMessage().sendMessage(sender, "messages.invalid-positive-amount", ph);
            return true;
        }

        if (result == BalanceChange.INSUFFICIENT_FUNDS) {
            plugin.getSendMessage().sendMessage(sender, "messages.balance.insufficient-balance", ph);
            return true;
        }

        EconomyPlaceholders.putTarget(ph, target.getName() != null ? target.getName()
                : plugin.getEconomyManager().getDisplayName(target.getUniqueId()));
        EconomyPlaceholders.putAmount(ph, plugin.getAmountFormatter(), amount);
        plugin.getSendMessage().sendMessage(sender, "messages.pay.sent", ph);

        if (target.isOnline() && target.getPlayer() != null) {
            Map<String, String> targetPlaceholders = EconomyPlaceholders.copyBase(plugin);
            EconomyPlaceholders.putTarget(targetPlaceholders, player.getName());
            EconomyPlaceholders.putAmount(targetPlaceholders, plugin.getAmountFormatter(), amount);
            plugin.getSendMessage().sendMessage(target.getPlayer(), "messages.pay.received", targetPlaceholders);
        }

        return true;
    }

    private BigDecimal parseAmount(CommandSender sender, Map<String, String> ph, String rawAmount) {
        try {
            BigDecimal amount = new BigDecimal(rawAmount).stripTrailingZeros();
            if (!Money.isValid(amount) || amount.signum() == 0) {
                plugin.getSendMessage().sendMessage(sender, "messages.invalid-positive-amount", ph);
                return null;
            }

            return amount;
        } catch (NumberFormatException exception) {
            plugin.getSendMessage().sendMessage(sender, "messages.invalid-positive-amount", ph);
            return null;
        }
    }
}
