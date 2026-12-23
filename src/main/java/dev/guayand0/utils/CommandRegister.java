package dev.guayand0.utils;

import dev.guayand0.Mineconomy;
import dev.guayand0.commands.*;

public class CommandRegister {

    private final Mineconomy plugin;

    public CommandRegister(Mineconomy plugin) {
        this.plugin = plugin;
    }

    public void register() {
        plugin.getCommand(plugin.pluginName).setExecutor(new MineconomyCommand(plugin));
        plugin.getCommand("meco").setExecutor(new MecoCommand(plugin));
        plugin.getCommand("balance").setExecutor(new BalanceCommand(plugin));
        plugin.getCommand("pay").setExecutor(new PayCommand(plugin));

        TabComplete tab = new TabComplete(plugin);
        plugin.getCommand(plugin.pluginName).setTabCompleter(tab);
        plugin.getCommand("meco").setTabCompleter(tab);
        plugin.getCommand("balance").setTabCompleter(tab);
        plugin.getCommand("pay").setTabCompleter(tab);
    }
}