package dev.guayand0.utils;

import java.math.BigDecimal;
import dev.guayand0.Mineconomy;
import dev.guayand0.placeholders.PluginVariables;

import java.util.Map;

public final class EconomyPlaceholders {

    private EconomyPlaceholders() {
    }

    public static Map<String, String> copyBase(Mineconomy plugin) {
        return plugin.getPluginVariables().copyPlaceholders();
    }

    public static void putTarget(Map<String, String> placeholders, String targetName) {
        PluginVariables.putTarget(placeholders, targetName);
    }

    public static void putAmount(Map<String, String> placeholders, EconomyAmountFormatter formatter, BigDecimal amount) {
        PluginVariables.putAmount(placeholders, formatter, amount);
    }

    public static void putBalance(Map<String, String> placeholders, EconomyAmountFormatter formatter, BigDecimal balance) {
        PluginVariables.putBalance(placeholders, formatter, balance);
    }
}
