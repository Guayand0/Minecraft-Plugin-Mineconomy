package dev.guayand0.commands;

import java.math.BigDecimal;
import dev.guayand0.economy.Money;
import dev.guayand0.Mineconomy;
import dev.guayand0.utils.EconomyPlaceholders;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

import java.util.Map;

public class MecoCommand extends AbstractBalanceCommand {

    private Map<String, String> ph;

    public MecoCommand(Mineconomy plugin) {
        super(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            ph = createPlaceholders();
            if (args.length == 0) {
                plugin.getSendMessage().sendMessage(sender, "messages.admin-help", ph);
                return true;
            }

            if (!sender.hasPermission(plugin.pluginName + ".admin")) {
                plugin.getSendMessage().sendMessage(sender, "messages.help", ph);
                return true;
            }

            switch (args[0].toLowerCase()) {
                case "set":
                    return handleSet(sender, args);
                case "add":
                    return handleTransaction(sender, args, true);
                case "take":
                    return handleTransaction(sender, args, false);
                default:
                    plugin.getSendMessage().sendMessage(sender, "messages.admin-help", ph);
                    return true;
            }

        } catch (Exception e) {
            e.printStackTrace();
            plugin.getSendMessage().sendMessage(sender, "messages.command-error", ph);
        }

        return true;
    }

    private boolean handleSet(CommandSender sender, String[] args) {
        if (args.length < 3) {
            plugin.getSendMessage().sendMessage(sender, "messages.admin-help", ph);
            return true;
        }

        OfflinePlayer target = resolveTarget(sender, args[1]);
        if (target == null) return true;

        BigDecimal amount = parseAmount(sender, args[2]);
        if (amount == null) {
            return true;
        }

        plugin.getEconomyManager().setBalance(target, amount);

        notifyAdminChange(sender, "messages.balance.set", target, amount);
        notifyTarget(target, "messages.balance.set-target", amount);
        return true;
    }

    private boolean handleTransaction(CommandSender sender, String[] args, boolean deposit) {
        if (args.length < 3) {
            plugin.getSendMessage().sendMessage(sender, "messages.admin-help", ph);
            return true;
        }

        OfflinePlayer target = resolveTarget(sender, args[1]);
        if (target == null) return true;

        BigDecimal amount = parseAmount(sender, args[2]);
        if (amount == null) {
            return true;
        }

        boolean success = true;
        if (deposit) {
            if (!plugin.getEconomyManager().addBalance(target, amount)) {
                plugin.getSendMessage().sendMessage(sender, "messages.invalid-amount", ph);
                return true;
            }
        } else {
            success = plugin.getEconomyManager().removeBalance(target, amount);
        }

        if (!success) {
            plugin.getSendMessage().sendMessage(sender, "messages.balance.insufficient-target", ph);
            return true;
        }

        String senderMessage = deposit ? "messages.balance.given" : "messages.balance.taken";
        String targetMessage = deposit ? "messages.balance.given-target" : "messages.balance.taken-target";

        notifyAdminChange(sender, senderMessage, target, amount);
        notifyTarget(target, targetMessage, amount);
        return true;
    }

    private OfflinePlayer resolveTarget(CommandSender sender, String targetName) {
        OfflinePlayer target = plugin.getEconomyManager().findPlayer(targetName);
        if (target == null) {
            EconomyPlaceholders.putTarget(ph, targetName);
            plugin.getSendMessage().sendMessage(sender, "messages.player-not-found", ph);
        }

        return target;
    }

    private void notifyAdminChange(CommandSender sender, String path, OfflinePlayer target, BigDecimal amount) {
        EconomyPlaceholders.putTarget(ph, target.getName() != null ? target.getName()
                : plugin.getEconomyManager().getDisplayName(target.getUniqueId()));
        EconomyPlaceholders.putAmount(ph, plugin.getAmountFormatter(), amount);
        plugin.getSendMessage().sendMessage(sender, path, ph);
    }

    private void notifyTarget(OfflinePlayer target, String path, BigDecimal amount) {
        if (!plugin.getConfig().getBoolean("config.notify-target-balance-changes", false)) {
            return;
        }

        if (target.isOnline() && target.getPlayer() != null) {
            EconomyPlaceholders.putAmount(ph, plugin.getAmountFormatter(), amount);
            plugin.getSendMessage().sendMessage(target.getPlayer(), path, ph);
        }
    }

    private BigDecimal parseAmount(CommandSender sender, String rawAmount) {
        try {
            BigDecimal amount = new BigDecimal(rawAmount.replace(',', '.'));
            if (amount.signum() < 0 || amount.compareTo(Money.MAX) > 0) {
                plugin.getSendMessage().sendMessage(sender, "messages.invalid-amount", ph);
                return null;
            }

            BigDecimal truncatedAmount = amount.setScale(Money.SCALE, java.math.RoundingMode.DOWN).stripTrailingZeros();
            if (!Money.isValid(truncatedAmount)) {
                plugin.getSendMessage().sendMessage(sender, "messages.invalid-amount", ph);
                return null;
            }

            return truncatedAmount;
        } catch (NumberFormatException exception) {
            plugin.getSendMessage().sendMessage(sender, "messages.invalid-amount", ph);
            return null;
        }
    }

}
