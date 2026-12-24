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
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PayCommand implements CommandExecutor {

    private static final long PENDING_PAYMENT_TIMEOUT_MILLIS = 10_000L;

    private final Mineconomy plugin;
    private final Map<UUID, PendingPayment> pendingPayments = new ConcurrentHashMap<>();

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

        if ("confirm".equalsIgnoreCase(args[1])) {
            return confirmPendingPayment(player, target, ph);
        }

        BigDecimal amount = parseAmount(sender, ph, args[1]);
        if (amount == null) {
            return true;
        }

        String targetName = getTargetDisplayName(target);
        UUID playerUuid = player.getUniqueId();
        PendingPayment pendingPayment = new PendingPayment(
                target.getUniqueId(), targetName, amount,
                System.currentTimeMillis() + PENDING_PAYMENT_TIMEOUT_MILLIS
        );
        pendingPayments.put(playerUuid, pendingPayment);
        plugin.schedulerCompat.runPlayerLater(
                player,
                () -> expirePendingPayment(player, playerUuid, pendingPayment),
                () -> pendingPayments.remove(playerUuid, pendingPayment),
                PENDING_PAYMENT_TIMEOUT_MILLIS / 50L
        );
        EconomyPlaceholders.putTarget(ph, targetName);
        EconomyPlaceholders.putAmount(ph, plugin.getAmountFormatter(), amount);
        plugin.getSendMessage().sendMessage(sender, "messages.pay.confirmation", ph);
        return true;
    }

    public boolean hasPendingPaymentFor(CommandSender sender, String targetName) {
        if (!(sender instanceof Player) || targetName == null) {
            return false;
        }

        Player player = (Player) sender;
        PendingPayment pendingPayment = pendingPayments.get(player.getUniqueId());
        if (pendingPayment == null) {
            return false;
        }

        if (pendingPayment.expiresAtMillis <= System.currentTimeMillis()) {
            return false;
        }

        return pendingPayment.targetName.equalsIgnoreCase(targetName);
    }

    private boolean confirmPendingPayment(Player player, OfflinePlayer target, Map<String, String> ph) {
        UUID playerUuid = player.getUniqueId();
        PendingPayment pendingPayment = pendingPayments.get(playerUuid);
        if (pendingPayment == null) {
            EconomyPlaceholders.putTarget(ph, getTargetDisplayName(target));
            plugin.getSendMessage().sendMessage(player, "messages.pay.no-pending", ph);
            return true;
        }

        if (pendingPayment.expiresAtMillis <= System.currentTimeMillis()) {
            pendingPayments.remove(playerUuid, pendingPayment);
            plugin.getSendMessage().sendMessage(player, "messages.pay.expired", ph);
            return true;
        }

        if (!pendingPayment.targetUuid.equals(target.getUniqueId())) {
            EconomyPlaceholders.putTarget(ph, getTargetDisplayName(target));
            plugin.getSendMessage().sendMessage(player, "messages.pay.no-pending", ph);
            return true;
        }

        // Remove atomically so concurrent confirmations cannot send the payment twice.
        if (!pendingPayments.remove(playerUuid, pendingPayment)) {
            EconomyPlaceholders.putTarget(ph, getTargetDisplayName(target));
            plugin.getSendMessage().sendMessage(player, "messages.pay.no-pending", ph);
            return true;
        }

        sendPayment(player, target, pendingPayment.amount, ph);
        return true;
    }

    private void expirePendingPayment(Player player, UUID playerUuid, PendingPayment pendingPayment) {
        if (!pendingPayments.remove(playerUuid, pendingPayment)) {
            return;
        }

        Map<String, String> placeholders = EconomyPlaceholders.copyBase(plugin);
        plugin.getSendMessage().sendMessage(player, "messages.pay.expired", placeholders);
    }

    private void sendPayment(Player player, OfflinePlayer target, BigDecimal amount, Map<String, String> ph) {
        BalanceChange result = plugin.getEconomyManager().transfer(player, target, amount);
        if (result == BalanceChange.LIMIT_EXCEEDED) {
            plugin.getSendMessage().sendMessage(player, "messages.invalid-positive-amount", ph);
            return;
        }

        if (result == BalanceChange.INSUFFICIENT_FUNDS) {
            plugin.getSendMessage().sendMessage(player, "messages.balance.insufficient-balance", ph);
            return;
        }

        EconomyPlaceholders.putTarget(ph, getTargetDisplayName(target));
        EconomyPlaceholders.putAmount(ph, plugin.getAmountFormatter(), amount);
        plugin.getSendMessage().sendMessage(player, "messages.pay.sent", ph);

        if (target.isOnline() && target.getPlayer() != null) {
            Map<String, String> targetPlaceholders = EconomyPlaceholders.copyBase(plugin);
            EconomyPlaceholders.putTarget(targetPlaceholders, player.getName());
            EconomyPlaceholders.putAmount(targetPlaceholders, plugin.getAmountFormatter(), amount);
            plugin.getSendMessage().sendMessage(target.getPlayer(), "messages.pay.received", targetPlaceholders);
        }
    }

    private String getTargetDisplayName(OfflinePlayer target) {
        String targetName = target.getName();
        if (targetName == null || targetName.isEmpty()) {
            targetName = plugin.getEconomyManager().getDisplayName(target.getUniqueId());
        }
        return targetName == null || targetName.isEmpty() ? target.getUniqueId().toString() : targetName;
    }

    private BigDecimal parseAmount(CommandSender sender, Map<String, String> ph, String rawAmount) {
        try {
            BigDecimal amount = new BigDecimal(rawAmount.replace(',', '.'));
            if (amount.signum() <= 0 || amount.compareTo(Money.MAX) > 0) {
                plugin.getSendMessage().sendMessage(sender, "messages.invalid-positive-amount", ph);
                return null;
            }

            BigDecimal truncatedAmount = amount.setScale(Money.SCALE, java.math.RoundingMode.DOWN).stripTrailingZeros();
            if (!Money.isValid(truncatedAmount) || truncatedAmount.signum() == 0) {
                plugin.getSendMessage().sendMessage(sender, "messages.invalid-positive-amount", ph);
                return null;
            }

            return truncatedAmount;
        } catch (NumberFormatException exception) {
            plugin.getSendMessage().sendMessage(sender, "messages.invalid-positive-amount", ph);
            return null;
        }
    }

    private static final class PendingPayment {
        private final UUID targetUuid;
        private final String targetName;
        private final BigDecimal amount;
        private final long expiresAtMillis;

        private PendingPayment(UUID targetUuid, String targetName, BigDecimal amount, long expiresAtMillis) {
            this.targetUuid = targetUuid;
            this.targetName = targetName;
            this.amount = amount;
            this.expiresAtMillis = expiresAtMillis;
        }
    }
}
