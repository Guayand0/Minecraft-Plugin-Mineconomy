package dev.guayand0;

import java.math.BigDecimal;
import dev.guayand0.economy.EconomyManager;
import dev.guayand0.economy.backend.sql.MysqlEconomyLookupService;
import dev.guayand0.placeholderapi.PAPIVariables;
import dev.guayand0.placeholders.PluginVariables;
import dev.guayand0.utils.CommandRegister;
import dev.guayand0.utils.EconomyAmountFormatter;
import dev.guayand0.utils.EventRegister;
import dev.guayand0.utils.PluginRuntimeManager;
import dev.guayand0.utils.PluginUpdateManager;
import dev.guayand0.utils.SendMessage;
import dev.guayand0.utils.config.PluginConfigurationManager;
import dev.guayand0.utils.folia.SchedulerCompat;
import dev.guayand0.utils.vault.VaultEconomyProvider;
import dev.guayand0.zlib.MessageUtils;
import dev.guayand0.zlib.UpdateChecker;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

public class Mineconomy extends JavaPlugin {
    public final String prefix = "&4&l[&6&lMineconomy&4&l]&f";
    public final String pluginName = getDescription().getName().toLowerCase();
    public final String currentVersion = getDescription().getVersion();
    public String lastVersion = currentVersion;
    public boolean updateCheckerWork = true;
    public boolean PlaceholderAPIEnable = false;

    private final PluginVariables pluginVariables = new PluginVariables();
    private final EconomyAmountFormatter amountFormatter = new EconomyAmountFormatter();
    private final MessageUtils MU = new MessageUtils();
    private final SendMessage SM = new SendMessage(this);
    private final UpdateChecker UC = new UpdateChecker();
    private final PluginConfigurationManager configurationManager = new PluginConfigurationManager(this);
    private final PluginRuntimeManager runtimeManager = new PluginRuntimeManager(this);
    private final PluginUpdateManager updateManager = new PluginUpdateManager(this, UC);

    public static final int spigotID = 133824;
    public static final int bstatsID = 30394;

    private EconomyManager economyManager;
    private MysqlEconomyLookupService mysqlEconomyLookupService;
    private VaultEconomyProvider vaultEconomyProvider;
    private Economy economy;

    public SchedulerCompat schedulerCompat;
    public FileConfiguration messagesConfig;

    @Override
    public void onEnable() {
        try {
            saveDefaultConfig();
            configurationManager.syncConfigDefaults();
            reloadConfig();
            configurationManager.reloadMessages();
            pluginVariables.refresh(this);

            Bukkit.getConsoleSender().sendMessage(MU.getColoredText("&7<--------------------------------------------------------------------->"));
            Bukkit.getConsoleSender().sendMessage(MU.getColoredText(prefix + " &f- (&aVersion: &b" + currentVersion + "&f), &fBy &dGuayand0 &f- &6Thanks for downloading!"));
            Bukkit.getConsoleSender().sendMessage(MU.getColoredText("&7<--------------------------------------------------------------------->"));

            schedulerCompat = new SchedulerCompat(this);
            economyManager = new EconomyManager(this);
            if (Bukkit.getWorlds().isEmpty()) {
                schedulerCompat.runGlobalLater(economyManager::cacheKnownPlayers, 1L);
            } else {
                economyManager.cacheKnownPlayers();
            }
            pluginVariables.refresh(this);
            mysqlEconomyLookupService = new MysqlEconomyLookupService(economyManager);
            vaultEconomyProvider = new VaultEconomyProvider(this);
            runtimeManager.scheduleLoadedPlayerCacheCleanup();

            if (!setupEconomy()) {
                Bukkit.getConsoleSender().sendMessage(MU.getColoredText(prefix + " &cVault not found!"));
                getServer().getPluginManager().disablePlugin(this);
                return;
            }

            PlaceholderAPIEnable = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
            if (PlaceholderAPIEnable) {
                Bukkit.getConsoleSender().sendMessage(MU.getColoredText(prefix + " &fHooked into &aPlaceholderAPI&f!"));
                schedulerCompat.runGlobalLater(() -> {
                    try {
                        new PAPIVariables(this).register();
                    } catch (Exception e) {
                        Bukkit.getConsoleSender().sendMessage(MU.getColoredText(prefix + " &cError registering internal placeholders: " + e.getMessage()));
                    }
                }, 10L);
            }

            new CommandRegister(this).register();
            new EventRegister(this).register();

            for (Player onlinePlayer : Bukkit.getOnlinePlayers()) {
                economyManager.loadPlayerEconomy(onlinePlayer);
            }

            runtimeManager.registerMetrics();
            updateManager.scheduleUpdateChecks();
        } catch (Exception e) {
            getServer().getPluginManager().disablePlugin(this);
            e.printStackTrace();
            Bukkit.getConsoleSender().sendMessage(MU.getColoredText(prefix + " &cError while enabling plugin!"));
        }
    }

    @Override
    public void onDisable() {
        if (economyManager != null) {
            economyManager.saveOnlinePlayers();
            economyManager.close();
        }
        Bukkit.getConsoleSender().sendMessage(MU.getColoredText(prefix + " &fDisabled, (&aVersion: &b" + currentVersion + "&f)"));
    }

    private boolean setupEconomy() {
        if (getServer().getPluginManager().getPlugin("Vault") == null) {
            return false;
        }

        getServer().getServicesManager().register(Economy.class, vaultEconomyProvider, this, ServicePriority.Highest);
        economy = vaultEconomyProvider;
        return true;
    }

    public Economy getEconomy() {
        return economy;
    }

    public EconomyManager getEconomyManager() {
        return economyManager;
    }

    public MysqlEconomyLookupService getMysqlEconomyLookupService() {
        return mysqlEconomyLookupService;
    }

    public int getActiveMysqlConnectionCount() {
        return economyManager != null ? economyManager.getActiveMysqlConnectionCount() : 0;
    }

    public String formatShortAmount(BigDecimal amount) {
        return amountFormatter.formatShort(amount);
    }

    public String formatAmount(BigDecimal amount) {
        return amountFormatter.format(amount);
    }

    public EconomyAmountFormatter getAmountFormatter() {
        return amountFormatter;
    }

    public boolean getPlaceholderAPI() {
        return PlaceholderAPIEnable;
    }

    public PluginVariables getPluginVariables() {
        return pluginVariables;
    }

    public Map<String, String> getPlaceholders() {
        return pluginVariables.getPlaceholders();
    }

    public MessageUtils getMessageUtils() {
        return MU;
    }

    public SendMessage getSendMessage() {
        return SM;
    }

    public PluginConfigurationManager getConfigurationManager() {
        return configurationManager;
    }

    public PluginRuntimeManager getRuntimeManager() {
        return runtimeManager;
    }

    public PluginUpdateManager getUpdateManager() {
        return updateManager;
    }
}
