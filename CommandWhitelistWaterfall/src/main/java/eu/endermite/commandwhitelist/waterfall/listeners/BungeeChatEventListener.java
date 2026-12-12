package eu.endermite.commandwhitelist.waterfall.listeners;

import eu.endermite.commandwhitelist.common.CWPermission;
import eu.endermite.commandwhitelist.common.CommandUtil;
import eu.endermite.commandwhitelist.common.ConfigCache;
import eu.endermite.commandwhitelist.common.commands.CWCommand;
import eu.endermite.commandwhitelist.waterfall.CommandWhitelistWaterfall;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.platform.bungeecord.BungeeAudiences;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.ChatEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;
import net.md_5.bungee.event.EventPriority;

import java.util.Locale;

public class BungeeChatEventListener implements Listener {

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChatEvent(ChatEvent event) {
        if (event.isCancelled()) return;
        if (!(event.getSender() instanceof ProxiedPlayer)) return;
        if (!event.isProxyCommand()) return;
        ProxiedPlayer player = (ProxiedPlayer) event.getSender();
        if (player.hasPermission(CWPermission.BYPASS.permission())) return;

        String command = event.getMessage().toLowerCase(Locale.ROOT);
        if (command.startsWith("/"))
            command = command.substring(1);
        ConfigCache configCache = CommandWhitelistWaterfall.getConfigCache();
        BungeeAudiences audiences = CommandWhitelistWaterfall.getAudiences();

        String label = CommandUtil.getCommandLabel(command);
        if (!CommandWhitelistWaterfall.isCommandAllowed(player, label)) {
            event.setCancelled(true);
            Component message = CWCommand.getParsedErrorMessage(
                    command,
                    configCache.prefix + CommandWhitelistWaterfall.getCommandDeniedMessage(label)
            );
            sendDeniedFeedback(audiences.player(player), configCache, message);
            return;
        }

        if (CommandWhitelistWaterfall.isSubCommandBlocked(player, command)) {
            event.setCancelled(true);
            Component message = CWCommand.miniMessage.deserialize(configCache.prefix + configCache.subcommand_denied);
            sendDeniedFeedback(audiences.player(player), configCache, message);
        }
    }

    private static void sendDeniedFeedback(Audience audience, ConfigCache configCache, Component message) {
        switch (configCache.messageType) {
            case CHAT:
                audience.sendMessage(message);
                break;
            case ACTIONBAR:
                audience.sendActionBar(message);
                break;
            case CHAT_AND_ACTIONBAR:
                audience.sendMessage(message);
                audience.sendActionBar(message);
                break;
        }
        Sound sound = configCache.getCommandDeniedSound();
        if (sound != null) {
            audience.playSound(sound);
        }
    }
}
