package dev.guayand0.commands.subcommands;

import java.math.BigDecimal;
import dev.guayand0.Mineconomy;
import dev.guayand0.economy.EconomyManager;
import dev.guayand0.utils.EconomyPlaceholders;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;

public class TopSubCommand {

    private final Mineconomy plugin;

    public TopSubCommand(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public boolean sendTopBalance(CommandSender sender, int requestedTopSize, Map<String, String> ph) {
        plugin.getSendMessage().sendMessage(sender, "messages.top.title", ph);

        int safeTopSize = Math.max(1, requestedTopSize);
        int position = 1;
        for (EconomyManager.TopEntry entry : plugin.getEconomyManager().getTopEntries(safeTopSize)) {
            Map<String, String> entryPlaceholders = new HashMap<>(ph);
            entryPlaceholders.put("<top>", String.valueOf(position));
            entryPlaceholders.put("%playerTop_" + position + "%", String.valueOf(position));
            entryPlaceholders.put("%playerName%", entry.getPlayerName());
            EconomyPlaceholders.putBalance(entryPlaceholders, plugin.getAmountFormatter(), entry.getBalance());
            entryPlaceholders.put("%playerName_" + position + "%", entry.getPlayerName());
            entryPlaceholders.put("%balance_" + position + "%", plugin.formatAmount(entry.getBalance()));
            entryPlaceholders.put("%balance_short_" + position + "%", plugin.formatShortAmount(entry.getBalance()));
            entryPlaceholders.put("%balance_short_<top>%", plugin.formatShortAmount(entry.getBalance()));
            plugin.getSendMessage().sendMessage(sender, "messages.top.entry", entryPlaceholders);
            position++;
        }

        if (sender instanceof Player) {
            Player player = (Player) sender;
            Map<String, String> playerPlaceholders = new HashMap<>(ph);
            BigDecimal balance = plugin.getEconomyManager().getBalance(player);
            playerPlaceholders.put("%playerTop%", String.valueOf(plugin.getEconomyManager().getTopPosition(player.getUniqueId())));
            playerPlaceholders.put("%playerName%", player.getName());
            EconomyPlaceholders.putBalance(playerPlaceholders, plugin.getAmountFormatter(), balance);
            plugin.getSendMessage().sendMessage(sender, "messages.top.player", playerPlaceholders);
        }

        return true;
    }
}
