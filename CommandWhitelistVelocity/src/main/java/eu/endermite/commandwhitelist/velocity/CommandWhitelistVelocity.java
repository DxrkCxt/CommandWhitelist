package eu.endermite.commandwhitelist.velocity;

import com.google.inject.Inject;
import com.google.inject.Injector;
import com.mojang.brigadier.Command;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.event.PostOrder;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.command.CommandExecuteEvent;
import com.velocitypowered.api.event.command.PlayerAvailableCommandsEvent;
import com.velocitypowered.api.event.player.TabCompleteEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import eu.endermite.commandwhitelist.common.CWPermission;
import eu.endermite.commandwhitelist.common.CommandUtil;
import eu.endermite.commandwhitelist.common.ConfigCache;
import eu.endermite.commandwhitelist.common.commands.CWCommand;
import eu.endermite.commandwhitelist.velocity.command.VelocityMainCommand;
import org.bstats.charts.SimplePie;
import org.bstats.velocity.Metrics;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.*;

public class CommandWhitelistVelocity {

    private final ProxyServer server;
    private ConfigCache configCache;
    private final Path folder;
    private final Logger logger;
    private final Metrics.Factory metricsFactory;
    private final Injector injector;

    @Inject
    public CommandWhitelistVelocity(
            ProxyServer server,
            Logger logger,
            @DataDirectory final Path folder,
            Metrics.Factory metricsFactory,
            Injector injector
    ) {
        this.server = server;
        this.folder = folder;
        this.logger = logger;
        this.metricsFactory = metricsFactory;
        this.injector = injector;
    }

    private void reloadConfig() {
        if (configCache == null)
            configCache = new ConfigCache(folder.resolve("config.yml").toFile(), false, logger);
        else
            configCache.reloadConfig();
    }

    public int reloadConfig(CommandSource source) {
        server.getScheduler().buildTask(this, () -> {
            reloadConfig();
            source.sendMessage(CWCommand.miniMessage.deserialize(getConfigCache().prefix + getConfigCache().config_reloaded));
        }).schedule();
        return Command.SINGLE_SUCCESS;
    }

    @Subscribe
    public void onProxyInitialization(ProxyInitializeEvent event) {
        reloadConfig();
        injector.getInstance(VelocityMainCommand.class).register();
        Metrics metrics = metricsFactory.make(this, 8704);
        metrics.addCustomChart(new SimplePie("proxy", () -> "Velocity"));
    }

    @Subscribe(order = PostOrder.LAST)
    @SuppressWarnings("UnstableApiUsage")
    public void onUserCommandSendEvent(PlayerAvailableCommandsEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(CWPermission.BYPASS.permission())) return;
        Set<String> allowedCommands = getCommands(player);
        event.getRootNode().getChildren().removeIf((commandNode) ->
                server.getCommandManager().hasCommand(commandNode.getName())
                        && !allowedCommands.contains(commandNode.getName().toLowerCase(Locale.ROOT))
        );
    }

    @Subscribe
    public void onUserCommandExecuteEvent(CommandExecuteEvent event) {
        if (!(event.getCommandSource() instanceof Player)) return;
        Player player = (Player) event.getCommandSource();

        if (player.hasPermission(CWPermission.BYPASS.permission())) return;

        // Workaround for velocity executing "/ command" as valid command
        String command = event.getCommand().trim();
        if (command.startsWith("/")) command = command.substring(1);

        String label = CommandUtil.getCommandLabel(command).toLowerCase(Locale.ROOT);
        if (server.getCommandManager().hasCommand(label) && !isCommandAllowed(player, label)) {
            event.setResult(CommandExecuteEvent.CommandResult.forwardToServer());
            return;
        }

        if (isSubCommandBlocked(player, command)) {
            event.setResult(CommandExecuteEvent.CommandResult.denied());
            player.sendMessage(CWCommand.miniMessage.deserialize(configCache.prefix + configCache.subcommand_denied));
        }
    }

    /**
     * THIS IS FOR CLIENTS ON 1.12 AND BELOW, NOT GUARANTEED TO WORK, IF IT DOESN'T, PR OF GTFO
     */
    @Subscribe
    public void onUserTabCompleteEvent(TabCompleteEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission(CWPermission.BYPASS.permission())) return;
        String buffer = event.getPartialMessage();

        List<String> suggestions = event.getSuggestions();
        if (suggestions.isEmpty()) return;
        if (!configCache.hasSubCommands) return;

        List<String> filtered = CommandUtil.filterSuggestions(configCache.getGroupList(), buffer, suggestions, player::hasPermission);
        if (filtered != suggestions) {
            suggestions.clear();
            suggestions.addAll(filtered);
        }
    }

    public ConfigCache getConfigCache() {
        return configCache;
    }

    /**
     * Builds a new set on every call, use {@link #isCommandAllowed} to check a single command.
     *
     * @param player Velocity Player
     * @return commands available to the player
     */
    public Set<String> getCommands(Player player) {
        return CommandUtil.getAllowedCommands(configCache.getGroupList(), player::hasPermission);
    }

    /**
     * Allocation-free check whether the player may use the given command label.
     */
    public boolean isCommandAllowed(Player player, String label) {
        return CommandUtil.isCommandAllowed(configCache.getGroupList(), label, player::hasPermission);
    }

    /**
     * Allocation-free check whether the command starts with a subcommand blocked for the player.
     */
    public boolean isSubCommandBlocked(Player player, String command) {
        return CommandUtil.isSubCommandBlocked(configCache.getGroupList(), command, player::hasPermission);
    }

    public ArrayList<String> getServerCommands() {
        return new ArrayList<>(server.getCommandManager().getAliases());
    }

}
