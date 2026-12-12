package eu.endermite.commandwhitelist.bukkit.listeners;

import eu.endermite.commandwhitelist.bukkit.CommandWhitelistBukkit;
import eu.endermite.commandwhitelist.common.CWPermission;
import eu.endermite.commandwhitelist.common.CommandUtil;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.TabCompleteEvent;

import java.util.List;

public class TabCompleteBlockerListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommandTabComplete(TabCompleteEvent event) {
        if (!(event.getSender() instanceof Player player)) return;
        if (player.hasPermission(CWPermission.BYPASS.permission())) return;
        String buffer = event.getBuffer();
        // Only argument completions of whitelisted commands: the client builds root suggestions
        // itself from the filtered command tree, so anything else is a crafted request
        String label = CommandUtil.getTabCompleteLabel(buffer);
        if (label == null || !CommandWhitelistBukkit.isCommandAllowed(player, label)) {
            CommandWhitelistBukkit.getConfigCache().debug("Actively prevented " + player.getName() + "'s tab completion (sus packet)");
            event.setCancelled(true);
            return;
        }
        if (event.getCompletions().isEmpty()) return;
        if (!CommandWhitelistBukkit.getConfigCache().hasSubCommands) return;
        List<String> completions = event.getCompletions();
        List<String> filtered = CommandWhitelistBukkit.filterSuggestions(player, buffer, completions);
        if (filtered != completions)
            event.setCompletions(filtered);
    }
}
