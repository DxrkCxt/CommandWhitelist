package eu.endermite.commandwhitelist.common;

import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import io.github.thatsmusic99.configurationmaster.api.ConfigSection;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class ConfigCache {

    private static final String DEFAULT_COMMAND_DENIED_SOUND_KEY = "entity.villager.no";

    private final File configFile;
    private ConfigFile config;
    private final Object logger;
    private final boolean supportsCommandDeniedMessage;
    private volatile HashMap<String, CWGroup> groupList = new LinkedHashMap<>();
    public String prefix, command_denied, no_permission, no_such_subcommand, config_reloaded, added_to_whitelist,
            removed_from_whitelist, group_doesnt_exist, subcommand_denied, command_denied_sound_key = DEFAULT_COMMAND_DENIED_SOUND_KEY;
    public volatile MessageType messageType = MessageType.CHAT;
    public volatile boolean debug = false;
    public volatile boolean hasSubCommands = false;
    public volatile boolean command_denied_sound_enabled = false;
    public volatile float command_denied_sound_volume = 1.0f;
    public volatile float command_denied_sound_pitch = 1.0f;
    private volatile @Nullable Sound commandDeniedSound = null;

    public ConfigCache(File configFile, Object logger) {
        this(configFile, true, logger);
    }

    public ConfigCache(File configFile, boolean supportsCommandDeniedMessage, Object logger) {
        this.configFile = configFile;
        this.supportsCommandDeniedMessage = supportsCommandDeniedMessage;
        this.logger = logger;

        try {
            reloadConfig();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public boolean reloadConfig() {

        createFiles();
        try {
            config = ConfigFile.loadConfig(configFile);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }

        config.addDefault("messages.prefix", "CommandWhitelist > ");
        if (supportsCommandDeniedMessage) {
            config.addDefault("messages.command_denied", "No such command.");
        }
        config.addDefault("messages.subcommand_denied", "You cannot use this subcommand");
        config.addDefault("messages.no_permission", "<red>You don't have permission to do this.");
        config.addDefault("messages.no_such_subcommand", "<red>No subcommand by that name.");
        config.addDefault("messages.config_reloaded", "<yellow>Configuration reloaded.");
        config.addDefault("messages.added_to_whitelist", "<yellow>Whitelisted command <gold>%s <yellow>for permission <gold>%s");
        config.addDefault("messages.removed_from_whitelist", "<yellow>Removed command <gold>%s <yellow>from permission <gold>%s");
        config.addDefault("messages.group_doesnt_exist", "<red>Group doesn't exist or error occured");

        config.addComment("messages", "Messages use MiniMessage formatting (https://docs.adventure.kyori.net/minimessage/format)");

        if (supportsCommandDeniedMessage) {
            config.addDefault("message_type", MessageType.CHAT.toString(), "Valid message types are CHAT, ACTIONBAR and CHAT_AND_ACTIONBAR.");
            config.addDefault("command_denied_sound.enabled", false);
            config.addDefault("command_denied_sound.key", DEFAULT_COMMAND_DENIED_SOUND_KEY);
            config.addDefault("command_denied_sound.volume", 1.0f);
            config.addDefault("command_denied_sound.pitch", 1.0f);
        }

        if (config.isNew()) {
            List<String> exampleCommands = new ArrayList<>();
            exampleCommands.add("example");
            List<String> exampleSubCommands = new ArrayList<>();
            exampleSubCommands.add("example of");
            String exampleCustomCommandDeniedMessage = "You don't have commandwhitelist.group.example permission.";

            config.addExample("groups.example.commands", exampleCommands, "This is the WHITELIST of commands that players will be able to see/use in the group \"example\"");
            config.addExample("groups.example.subcommands", exampleSubCommands, "This is the BLACKLIST of subcommands that players will NOT be able to see/use in the group \"example\"");
            config.addExample("groups.example.custom_command_denied_message", exampleCustomCommandDeniedMessage, "This is a custom message that players will see if they do not have commandwhitelist.group.<group_name> permission.\ncommandwhitelist.group.example in this case\nIf you don't want to use a custom message, set custom_command_denid_message: \"\"");
            config.addComment("groups.example", "All groups except from default require commandwhitelist.group.<group_name> permission\ncommandwhitelist.group.example in this case\n If you wish to leave the list empty, put \"commands: []\" or \"subcommands: []\"");
        }

        config.makeSectionLenient("groups");
        List<String> defaultCommands = new ArrayList<>();
        defaultCommands.add("help");
        defaultCommands.add("spawn");
        defaultCommands.add("bal");
        defaultCommands.add("balance");
        defaultCommands.add("baltop");
        defaultCommands.add("pay");
        defaultCommands.add("r");
        defaultCommands.add("msg");
        defaultCommands.add("tpa");
        defaultCommands.add("tpahere");
        defaultCommands.add("tpaccept");
        defaultCommands.add("tpdeny");
        defaultCommands.add("warp");
        List<String> defaultSubcommands = new ArrayList<>();
        defaultSubcommands.add("help about");

        String defaultCustomCommandDeniedMessage = "";

        config.addDefault("groups.default", new CWGroup("default", defaultCommands, defaultSubcommands, defaultCustomCommandDeniedMessage).serialize());

        prefix = config.getString("messages.prefix");
        command_denied = config.getString("messages.command_denied", "No such command.");
        subcommand_denied = config.getString("messages.subcommand_denied", "You cannot use this subcommand");
        no_permission = config.getString("messages.no_permission");
        no_such_subcommand = config.getString("messages.no_such_subcommand");
        config_reloaded = config.getString("messages.config_reloaded");
        added_to_whitelist = config.getString("messages.added_to_whitelist");
        removed_from_whitelist = config.getString("messages.removed_from_whitelist");
        group_doesnt_exist = config.getString("messages.group_doesnt_exist");
        debug = config.getBoolean("debug", false);
        if (supportsCommandDeniedMessage) {
            try {
                String chatTypeId = config.getString("message_type");
                if (chatTypeId == null) {
                    warn("Invalid message type. Using CHAT.");
                    messageType = MessageType.CHAT;
                } else {
                    messageType = MessageType.valueOf(chatTypeId.toUpperCase(Locale.ROOT));
                }
            } catch (IllegalArgumentException e) {
                warn("Invalid message type. Using CHAT.");
                messageType = MessageType.CHAT;
            }
            command_denied_sound_enabled = config.getBoolean("command_denied_sound.enabled", false);
            if (command_denied_sound_enabled) {
                String keyStr = config.getString("command_denied_sound.key", DEFAULT_COMMAND_DENIED_SOUND_KEY);
                Key soundKey;
                try {
                    soundKey = Key.key(keyStr == null ? DEFAULT_COMMAND_DENIED_SOUND_KEY : keyStr.toLowerCase(Locale.ROOT));
                } catch (Exception e) {
                    warn("Invalid sound key. Using " + DEFAULT_COMMAND_DENIED_SOUND_KEY);
                    soundKey = Key.key(DEFAULT_COMMAND_DENIED_SOUND_KEY);
                }
                command_denied_sound_key = soundKey.asString();
                try {
                    command_denied_sound_volume = config.getFloat("command_denied_sound.volume", 1.0f);
                    command_denied_sound_pitch = config.getFloat("command_denied_sound.pitch", 1.0f);
                } catch (Exception e) {
                    warn("Invalid sound volume/pitch. Using defaults (1.0).");
                    command_denied_sound_volume = 1.0f;
                    command_denied_sound_pitch = 1.0f;
                }
                commandDeniedSound = Sound.sound(soundKey, Sound.Source.UI, command_denied_sound_volume, command_denied_sound_pitch);
            } else {
                commandDeniedSound = null;
            }
        } else {
            command_denied_sound_enabled = false;
            commandDeniedSound = null;
        }

        ConfigSection groupSection = config.getConfigSection("groups");
        LinkedHashMap<String, CWGroup> newGroups = new LinkedHashMap<>();
        for (String key : groupSection.getKeys(false)) {
            newGroups.put(key, loadCWGroup(key, groupSection));
        }

        boolean anySubCommands = false;
        for (CWGroup group : newGroups.values()) {
            if (!group.getSubCommands().isEmpty()) {
                anySubCommands = true;
                break;
            }
        }

        // Atomically publish the freshly built group list: concurrent readers
        // (command/tab listeners run async to this reload) never see a cleared or
        // half-populated map, and groups removed from the config stop applying
        // after a reload instead of lingering in memory.
        groupList = newGroups;
        hasSubCommands = anySubCommands;

        return saveConfig();
    }

    private boolean saveConfig() {
        try {
            config.save();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void createFiles() {
        try {
            File parent = new File(configFile.getParent());
            if (!parent.exists())
                parent.mkdir();
            if (!configFile.exists())
                configFile.createNewFile();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public CWGroup loadCWGroup(String id, ConfigSection section) {
        HashSet<String> commands = new HashSet<>();
        for (String cmd : section.getStringList(id + ".commands")) {
            if (cmd.contains(" ")) {
                String[] cmdSplit = cmd.split(" ");
                warn("CommandWhitelist - \"" + cmd + "\" is not a command. Loading it as \"" + cmdSplit[0] + "\".");
                cmd = cmdSplit[0];
            }
            if (commands.contains(cmd)) continue;
            commands.add(cmd);
        }
        List<String> subCommands = new ArrayList<>();
        for (String subCmd : section.getStringList(id + ".subcommands")) {
            if (!subCmd.contains(" ")) {
                warn("CommandWhitelist - \"" + subCmd + "\" is not a subcommand. Skipping it.");
                continue;
            }
            subCommands.add(subCmd);
        }
        String customCommandDeniedMessage = section.getString(id + ".custom_command_denied_message");
        return new CWGroup(id, commands, subCommands, customCommandDeniedMessage);
    }

    public void saveCWGroup(String id, CWGroup group) {
        config.set("groups." + id, group.serialize());
        saveConfig();
    }

    public @Nullable Sound getCommandDeniedSound() {
        return commandDeniedSound;
    }

    public HashMap<String, CWGroup> getGroupList() {
        return groupList;
    }

    public void warn(String log) {
        if (logger == null) {
            System.out.println("WARNING: "+log);
            return;
        }
        if (logger instanceof org.slf4j.Logger) {
            ((org.slf4j.Logger) logger).warn(log);
            return;
        }
        if (logger instanceof java.util.logging.Logger) {
            ((java.util.logging.Logger) logger).warning(log);
            return;
        }
    }

    public void debug(String log) {
        if (!debug) return;
        if (logger == null) {
            System.out.println("DEBUG: "+log);
            return;
        }
        if (logger instanceof org.slf4j.Logger) {
            ((org.slf4j.Logger) logger).info(log);
            return;
        }
        if (logger instanceof java.util.logging.Logger) {
            ((java.util.logging.Logger) logger).info(log);
            return;
        }
    }

}
