package dev.guayand0.utils;

import dev.guayand0.Mineconomy;
import dev.guayand0.commands.*;
import dev.guayand0.commands.subcommands.ImportCommand;

public class CommandRegister {

    private final Mineconomy plugin;

    public CommandRegister(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public void register() {
        ImportCommand importCommand = new ImportCommand(plugin);
        plugin.getCommand(plugin.pluginName).setExecutor(new MineconomyCommand(plugin, importCommand));
        plugin.getCommand("meco").setExecutor(new MecoCommand(plugin));
        plugin.getCommand("balance").setExecutor(new BalanceCommand(plugin));
        PayCommand payCommand = new PayCommand(plugin);
        plugin.getCommand("pay").setExecutor(payCommand);

        TabComplete tab = new TabComplete(plugin, payCommand, importCommand);
        plugin.getCommand(plugin.pluginName).setTabCompleter(tab);
        plugin.getCommand("meco").setTabCompleter(tab);
        plugin.getCommand("balance").setTabCompleter(tab);
        plugin.getCommand("pay").setTabCompleter(tab);
    }
}
