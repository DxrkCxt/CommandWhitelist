package eu.endermite.commandwhitelist.waterfall.listeners;

import eu.endermite.commandwhitelist.common.CWPermission;
import eu.endermite.commandwhitelist.common.CommandUtil;
import eu.endermite.commandwhitelist.waterfall.CommandWhitelistWaterfall;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;

import java.util.List;

public class BungeeTabcompleteListener implements Listener {

    @EventHandler
    public void onTabcomplete(net.md_5.bungee.api.event.TabCompleteEvent event) {
        // the player is the sender of a tab-complete request, its receiver is the backend server
        if (!(event.getSender() instanceof ProxiedPlayer player)) return;
        if (player.hasPermission(CWPermission.BYPASS.permission())) return;

        String cursor = event.getCursor();
        String label = CommandUtil.getTabCompleteLabel(cursor);
        if (label != null && !CommandWhitelistWaterfall.isCommandAllowed(player, label) && isProxyCommand(cursor, player)) {
            event.setCancelled(true);
            return;
        }

        List<String> suggestions = event.getSuggestions();
        if (suggestions.isEmpty()) return;
        if (!CommandWhitelistWaterfall.getConfigCache().hasSubCommands) return;
        List<String> filtered = CommandWhitelistWaterfall.filterSuggestions(player, cursor, suggestions);
        if (filtered != suggestions) {
            suggestions.clear();
            suggestions.addAll(filtered);
        }
    }

    /**
     * Same lookup as {@link net.md_5.bungee.api.event.ChatEvent#isProxyCommand()}: only proxy commands
     * are checked here, everything else is forwarded to the backend server and checked there.
     *
     * @param cursor tab-complete cursor, known to start with "/" and contain a space
     */
    private static boolean isProxyCommand(String cursor, ProxiedPlayer player) {
        String commandName = cursor.substring(1, cursor.indexOf(' '));
        return ProxyServer.getInstance().getPluginManager().isExecutableCommand(commandName, player);
    }

}
