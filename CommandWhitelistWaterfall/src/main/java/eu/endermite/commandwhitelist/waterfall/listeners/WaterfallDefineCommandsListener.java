package eu.endermite.commandwhitelist.waterfall.listeners;

import eu.endermite.commandwhitelist.common.CWPermission;
import eu.endermite.commandwhitelist.waterfall.CommandWhitelistWaterfall;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;

import java.util.Locale;
import java.util.Set;

public class WaterfallDefineCommandsListener implements Listener {

    @EventHandler
    public void onProxyDefineCommandsEvent(io.github.waterfallmc.waterfall.event.ProxyDefineCommandsEvent event) {
        if (event.getReceiver() instanceof ProxiedPlayer player) {
            if (player.hasPermission(CWPermission.BYPASS.permission())) return;
            Set<String> allowed = CommandWhitelistWaterfall.getCommands(player);
            // Keys are the aliases sent to the client, which is also the label the player types and
            // the execution check sees, so filter by them rather than by the command's primary name
            event.getCommands().keySet().removeIf(alias -> !allowed.contains(alias.toLowerCase(Locale.ROOT)));
        }
    }
}
