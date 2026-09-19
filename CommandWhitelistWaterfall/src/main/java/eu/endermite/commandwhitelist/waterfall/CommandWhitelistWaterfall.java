package eu.endermite.commandwhitelist.waterfall;

import eu.endermite.commandwhitelist.common.CWGroup;
import eu.endermite.commandwhitelist.common.CommandUtil;
import eu.endermite.commandwhitelist.common.ConfigCache;
import eu.endermite.commandwhitelist.common.commands.CWCommand;
import eu.endermite.commandwhitelist.waterfall.command.BungeeMainCommand;
import eu.endermite.commandwhitelist.waterfall.listeners.BungeeChatEventListener;
import eu.endermite.commandwhitelist.waterfall.listeners.BungeeTabcompleteListener;
import eu.endermite.commandwhitelist.waterfall.listeners.WaterfallDefineCommandsListener;
import net.kyori.adventure.platform.bungeecord.BungeeAudiences;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.Plugin;
import org.bstats.bungeecord.Metrics;
import org.bstats.charts.SimplePie;

import java.io.File;
import java.util.*;

public final class CommandWhitelistWaterfall extends Plugin {

    private static CommandWhitelistWaterfall plugin;
    private static ConfigCache configCache;
    private static BungeeAudiences audiences;

    @Override
    public void onEnable() {
        plugin = this;
        getLogger().info("Running on " + ChatColor.DARK_AQUA + getProxy().getName());
        loadConfig();
        audiences = BungeeAudiences.create(this);
        Metrics metrics = new Metrics(this, 8704);

        this.getProxy().getPluginManager().registerListener(this, new BungeeChatEventListener());
        try {
            Class.forName("io.github.waterfallmc.waterfall.event.ProxyDefineCommandsEvent");
            metrics.addCustomChart(new SimplePie("proxy", () -> "Waterfall"));
            this.getProxy().getPluginManager().registerListener(this, new WaterfallDefineCommandsListener());
        } catch (ClassNotFoundException e) {
            metrics.addCustomChart(new SimplePie("proxy", () -> "Bungee"));
            getLogger().severe("Bungee command completion blocker requires Waterfall other Waterfall fork.");
        }
        this.getProxy().getPluginManager().registerListener(this, new BungeeTabcompleteListener());
        getProxy().getPluginManager().registerCommand(this, new BungeeMainCommand("bcw"));


    }

    public static CommandWhitelistWaterfall getPlugin() {
        return plugin;
    }

    public static ConfigCache getConfigCache() {
        return configCache;
    }

    public static BungeeAudiences getAudiences() {
        return audiences;
    }

    public void loadConfig() {
        if (configCache == null)
            configCache = new ConfigCache(new File(getDataFolder(), "config.yml"), getLogger());
        else
            configCache.reloadConfig();
    }

    public void loadConfigAsync(CommandSender sender) {
        getProxy().getScheduler().runAsync(this, () -> {
            loadConfig();
            audiences.sender(sender).sendMessage(CWCommand.miniMessage.deserialize(CommandWhitelistWaterfall.getConfigCache().prefix + CommandWhitelistWaterfall.getConfigCache().config_reloaded));
        });
    }

    /**
     * Builds a new set on every call, use {@link #isCommandAllowed} to check a single command.
     *
     * @param player Bungee Player
     * @return commands available to the player
     */
    public static Set<String> getCommands(ProxiedPlayer player) {
        return CommandUtil.getAllowedCommands(configCache.getGroupList(), player::hasPermission);
    }

    /**
     * @return {@code suggestions} itself if no subcommand blocked for the player applies, otherwise a filtered copy
     */
    public static List<String> filterSuggestions(ProxiedPlayer player, String cursor, List<String> suggestions) {
        return CommandUtil.filterSuggestions(configCache.getGroupList(), cursor, suggestions, player::hasPermission);
    }

    /**
     * Allocation-free check whether the player may use the given command label.
     */
    public static boolean isCommandAllowed(ProxiedPlayer player, String label) {
        return CommandUtil.isCommandAllowed(configCache.getGroupList(), label, player::hasPermission);
    }

    /**
     * Allocation-free check whether the command starts with a subcommand blocked for the player.
     */
    public static boolean isSubCommandBlocked(ProxiedPlayer player, String command) {
        return CommandUtil.isSubCommandBlocked(configCache.getGroupList(), command, player::hasPermission);
    }

    /**
     * @return Command denied message. Will use custom if command exists in any group.
     */
    public static String getCommandDeniedMessage(String command) {
        String commandDeniedMessage = configCache.command_denied;
        HashMap<String, CWGroup> groups = configCache.getGroupList();
        for (CWGroup group : groups.values()) {
            if (group.getCommands().contains(command)) {
                if (group.getCommandDeniedMessage() == null || group.getCommandDeniedMessage().isEmpty()) continue;
                commandDeniedMessage = group.getCommandDeniedMessage();
                break; // get first message we find
            }
        }
        return commandDeniedMessage;
    }

    public static ArrayList<String> getServerCommands() {
        ArrayList<String> serverCommands = new ArrayList<>();
        for (Map.Entry<String, Command> command : CommandWhitelistWaterfall.getPlugin().getProxy().getPluginManager().getCommands()) {
            serverCommands.add(command.getValue().getName());
        }
        return serverCommands;
    }
}
