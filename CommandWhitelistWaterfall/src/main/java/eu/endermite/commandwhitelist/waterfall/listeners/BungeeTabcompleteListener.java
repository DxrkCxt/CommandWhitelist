package eu.endermite.commandwhitelist.waterfall.listeners;

import eu.endermite.commandwhitelist.common.CWPermission;
import eu.endermite.commandwhitelist.common.CommandUtil;
import eu.endermite.commandwhitelist.waterfall.CommandWhitelistWaterfall;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.PluginManager;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;

import java.util.List;

public class BungeeTabcompleteListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTabcomplete(net.md_5.bungee.api.event.TabCompleteEvent event) {
        if (event.isCancelled()) return;
        // the player is the sender of a tab-complete request, its receiver is the backend server
        if (!(event.getSender() instanceof ProxiedPlayer player)) return;
        if (player.hasPermission(CWPermission.BYPASS.permission())) return;

        String cursor = event.getCursor();
        String label = CommandUtil.getTabCompleteLabel(cursor);
        PluginManager pluginManager = ProxyServer.getInstance().getPluginManager();
        // Same lookup as ChatEvent#isProxyCommand: only proxy commands are checked here,
        // everything else is forwarded to the backend server and checked there
        if (label != null && !CommandWhitelistWaterfall.isCommandAllowed(player, label)
                && pluginManager.isExecutableCommand(label, player)) {
            event.setCancelled(true);
            return;
        }

        List<String> suggestions = event.getSuggestions();
        if (suggestions.isEmpty()) return;

        // Legacy 1.12 clients or crafted packets completing a root command ("/bungee" without space)
        // must not leak non-whitelisted proxy command names
        if (label == null && cursor.startsWith("/")) {
            List<String> filteredRoot = CommandUtil.filterProxyRootSuggestions(
                    CommandWhitelistWaterfall.getConfigCache().getGroupList(),
                    suggestions,
                    cmd -> pluginManager.isExecutableCommand(cmd, player),
                    player::hasPermission
            );
            if (filteredRoot != suggestions) {
                suggestions.clear();
                suggestions.addAll(filteredRoot);
            }
            return;
        }

        if (!CommandWhitelistWaterfall.getConfigCache().hasSubCommands) return;
        List<String> filtered = CommandWhitelistWaterfall.filterSuggestions(player, cursor, suggestions);
        if (filtered != suggestions) {
            suggestions.clear();
            suggestions.addAll(filtered);
        }
    }

}
