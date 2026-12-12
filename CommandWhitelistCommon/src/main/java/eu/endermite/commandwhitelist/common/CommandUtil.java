package eu.endermite.commandwhitelist.common;

import io.github.thatsmusic99.configurationmaster.api.ConfigFile;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public class CommandUtil {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /**
     * Removes suggestions blocked by a subcommand of a group available to the user: a blocked
     * "warp vip" removes the suggestion "vip" once the buffer's leading tokens are "warp",
     * normalized like {@link #tokenizeCommand(String)} (case, repeated spaces, namespace).
     * <p>
     * Runs on every tab-complete request, i.e. on every keystroke. It therefore matches against the
     * precomputed {@link CWGroup#getSubCommandTokens()}, only asks for a group's permission once one
     * of its subcommands would actually remove a suggestion, and copies the list only when it does.
     *
     * @param groupList     the currently active groups, see {@link ConfigCache#getGroupList()}
     * @param buffer        tab-complete buffer (with or without leading slash)
     * @param suggestions   suggestions for the buffer, never mutated
     * @param hasPermission tests whether the user holds a given permission node
     * @return {@code suggestions} itself if nothing was removed, otherwise a filtered copy
     */
    public static List<String> filterSuggestions(Map<String, CWGroup> groupList, String buffer, List<String> suggestions, Predicate<String> hasPermission) {
        return filterSuggestions(groupList, buffer, suggestions, Function.identity(), hasPermission);
    }

    /**
     * Generic overload of {@link #filterSuggestions(Map, String, List, Predicate)} so Paper's rich
     * {@code AsyncTabCompleteEvent.Completion} entries can be filtered without stripping tooltips.
     *
     * @param textExtractor extracts the suggestion string from each element
     * @return {@code suggestions} itself if nothing was removed, otherwise a filtered copy
     */
    public static <T> List<T> filterSuggestions(
            Map<String, CWGroup> groupList,
            String buffer,
            List<T> suggestions,
            Function<T, String> textExtractor,
            Predicate<String> hasPermission
    ) {
        if (suggestions.isEmpty()) return suggestions;
        String[] bufferTokens = null;
        int typedTokens = 0;
        List<T> filtered = suggestions;
        for (Map.Entry<String, CWGroup> group : groupList.entrySet()) {
            List<String[]> groupSubCommands = group.getValue().getSubCommandTokens();
            if (groupSubCommands.isEmpty()) continue;
            if (bufferTokens == null) {
                bufferTokens = tokenizeCommand(buffer);
                // the token under the cursor is still being typed, so it can't be part of a matched prefix
                typedTokens = endsWithWhitespace(buffer) ? bufferTokens.length : bufferTokens.length - 1;
            }
            boolean groupApplies = false;
            for (String[] subTokens : groupSubCommands) {
                int last = subTokens.length - 1;
                if (last > typedTokens || !prefixEquals(bufferTokens, subTokens, last) || !containsIgnoreCase(filtered, textExtractor, subTokens[last]))
                    continue;
                if (!groupApplies) {
                    if (!appliesTo(group, hasPermission)) break;
                    groupApplies = true;
                }
                if (filtered == suggestions)
                    filtered = new ArrayList<>(suggestions);
                String blocked = subTokens[last];
                filtered.removeIf(item -> textExtractor.apply(item).equalsIgnoreCase(blocked));
            }
        }
        return filtered;
    }

    /**
     * Filters root-level command suggestions on Waterfall/Bungee (cursor like {@code "/pl"} with no
     * space yet, e.g. from legacy 1.12 clients or crafted tab-complete packets). Removes any
     * suggestion that corresponds to a registered proxy command the player is not allowed to run,
     * while leaving backend command suggestions untouched.
     *
     * @return {@code suggestions} itself if nothing was removed, otherwise a filtered copy
     */
    public static List<String> filterProxyRootSuggestions(
            Map<String, CWGroup> groupList,
            List<String> suggestions,
            Predicate<String> isProxyCommand,
            Predicate<String> hasPermission
    ) {
        if (suggestions.isEmpty()) return suggestions;
        List<String> filtered = suggestions;
        for (int i = 0; i < suggestions.size(); i++) {
            String raw = suggestions.get(i);
            String label = (raw.startsWith("/") ? raw.substring(1) : raw).toLowerCase(Locale.ROOT);
            if (!label.isEmpty() && isProxyCommand.test(label) && !isCommandAllowed(groupList, label, hasPermission)) {
                if (filtered == suggestions) {
                    filtered = new ArrayList<>(suggestions.subList(0, i));
                }
            } else if (filtered != suggestions) {
                filtered.add(raw);
            }
        }
        return filtered;
    }

    /**
     * The whitelist label a tab-complete request asks argument suggestions for, normalized exactly
     * like on the command execution path ({@link #getCommandLabel(String)}, lowercased), so that
     * tab-complete never exposes arguments of a command the player isn't allowed to run.
     *
     * @param buffer tab-complete buffer as sent by the client
     * @return lowercase label, or null if the buffer is not an argument completion of a slash command
     * (no leading slash, label still being typed, or empty label)
     */
    public static @Nullable String getTabCompleteLabel(String buffer) {
        if (!buffer.startsWith("/") || buffer.indexOf(' ') == -1)
            return null;
        String label = getCommandLabel(buffer).toLowerCase(Locale.ROOT);
        return label.isEmpty() ? null : label;
    }

    /**
     * Command label for the whitelist (allow-path) check. Keeps a namespace (e.g. "essentials:"):
     * "/other:warp" runs a different plugin's command than "/warp", so whitelisting "warp" must
     * not allow it. The subcommand blacklist (block-path) deliberately strips the namespace
     * instead, see {@link #tokenizeCommand(String)}. Both directions fail closed.
     *
     * @param cmd The command
     * @return Command label without the leading slash
     */
    public static String getCommandLabel(String cmd) {
        int space = cmd.indexOf(' ');
        String label = space == -1 ? cmd : cmd.substring(0, space);
        if (label.startsWith("/"))
            label = label.substring(1);
        return label;
    }

    /**
     * Splits a command into lowercase tokens for robust subcommand matching.
     * Drops a leading slash, collapses repeated whitespace, and strips a leading
     * "namespace:" from the command label so a blocked subcommand cannot be
     * bypassed with letter case, extra spaces, or a namespaced command
     * (e.g. "essentials:warp").
     *
     * @param command command string (with or without leading slash)
     * @return normalized tokens, empty array if the command is blank
     */
    public static String[] tokenizeCommand(String command) {
        String trimmed = command.trim();
        if (trimmed.startsWith("/"))
            trimmed = trimmed.substring(1);
        trimmed = trimmed.toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty())
            return new String[0];
        String[] tokens = WHITESPACE.split(trimmed);
        int colon = tokens[0].indexOf(':');
        if (colon >= 0)
            tokens[0] = tokens[0].substring(colon + 1);
        return tokens;
    }

    /**
     * Token-based match of an executed command against a configured blocked
     * subcommand. The message is blocked when its leading tokens equal the
     * subcommand's tokens (so "warp vip" matches "/warp vip", "/Warp vip",
     * "/warp  vip" and "/essentials:warp vip", but not "/warp vipfoo").
     *
     * @param messageTokens tokens of the executed command, from {@link #tokenizeCommand(String)}
     * @param subCommand    a configured blocked subcommand
     * @return true if the subcommand matches
     */
    public static boolean subCommandMatches(String[] messageTokens, String subCommand) {
        return tokensMatch(messageTokens, tokenizeCommand(subCommand));
    }

    /**
     * Token-prefix match against an already tokenized subcommand. Lets callers
     * reuse precomputed subcommand tokens instead of re-tokenizing on every call.
     *
     * @param messageTokens tokens of the executed command, from {@link #tokenizeCommand(String)}
     * @param subTokens     pre-tokenized blocked subcommand, see {@link CWGroup#getSubCommandTokens()}
     * @return true if the message's leading tokens equal the subcommand's tokens
     */
    public static boolean tokensMatch(String[] messageTokens, String[] subTokens) {
        if (subTokens.length == 0 || messageTokens.length < subTokens.length)
            return false;
        return prefixEquals(messageTokens, subTokens, subTokens.length);
    }

    /**
     * Allocation-free check whether a user may run the given command label. Shared by all
     * three platforms (Bukkit/Velocity/Waterfall) so the whitelist-check logic, and its
     * normalization requirements, only has to be correct in one place instead of being
     * copy-pasted per platform. Also runs on every tab-complete request, so a group's
     * permission is only looked up when the group whitelists the label at all.
     *
     * @param groupList     the currently active groups, see {@link ConfigCache#getGroupList()}
     * @param label         lowercase command label including its namespace, if any,
     *                      see {@link #getCommandLabel(String)}
     * @param hasPermission tests whether the user holds a given permission node
     * @return true if any group available to the user whitelists the command
     */
    public static boolean isCommandAllowed(Map<String, CWGroup> groupList, String label, Predicate<String> hasPermission) {
        for (Map.Entry<String, CWGroup> group : groupList.entrySet()) {
            if (group.getValue().getCommands().contains(label) && appliesTo(group, hasPermission))
                return true;
        }
        return false;
    }

    /**
     * Allocation-free check whether the given command starts with a subcommand blocked for
     * the user. Shared by all three platforms, see {@link #isCommandAllowed}. A group's
     * permission is only looked up when one of its subcommands matches.
     *
     * @param groupList     the currently active groups, see {@link ConfigCache#getGroupList()}
     * @param command       command message (with or without leading slash), see {@link #tokenizeCommand(String)}
     * @param hasPermission tests whether the user holds a given permission node
     * @return true if a blocked subcommand matches
     */
    public static boolean isSubCommandBlocked(Map<String, CWGroup> groupList, String command, Predicate<String> hasPermission) {
        String[] messageTokens = tokenizeCommand(command);
        if (messageTokens.length == 0) return false;
        for (Map.Entry<String, CWGroup> group : groupList.entrySet()) {
            for (String[] subTokens : group.getValue().getSubCommandTokens()) {
                if (tokensMatch(messageTokens, subTokens)) {
                    if (appliesTo(group, hasPermission))
                        return true;
                    break; // the group's other subcommands need the same permission
                }
            }
        }
        return false;
    }

    /**
     * All command labels whitelisted for the user. Meant for filtering a whole command tree
     * at once (one permission lookup per group); single commands should be checked with the
     * allocation-free {@link #isCommandAllowed} instead.
     *
     * @param groupList     the currently active groups, see {@link ConfigCache#getGroupList()}
     * @param hasPermission tests whether the user holds a given permission node
     * @return new mutable set of lowercase command labels
     */
    public static Set<String> getAllowedCommands(Map<String, CWGroup> groupList, Predicate<String> hasPermission) {
        Set<String> commands = new HashSet<>();
        for (Map.Entry<String, CWGroup> group : groupList.entrySet()) {
            if (appliesTo(group, hasPermission))
                commands.addAll(group.getValue().getCommands());
        }
        return commands;
    }

    /**
     * The "default" group applies to everyone, every other group requires its permission node.
     */
    private static boolean appliesTo(Map.Entry<String, CWGroup> group, Predicate<String> hasPermission) {
        return group.getKey().equalsIgnoreCase("default") || hasPermission.test(group.getValue().getPermission());
    }

    private static boolean prefixEquals(String[] tokens, String[] prefix, int length) {
        for (int i = 0; i < length; i++) {
            if (!tokens[i].equals(prefix[i]))
                return false;
        }
        return true;
    }

    private static boolean endsWithWhitespace(String string) {
        return !string.isEmpty() && Character.isWhitespace(string.charAt(string.length() - 1));
    }

    private static <T> boolean containsIgnoreCase(List<T> items, Function<T, String> textExtractor, String value) {
        for (T item : items) {
            if (textExtractor.apply(item).equalsIgnoreCase(value))
                return true;
        }
        return false;
    }

    /**
     * Dumps command list to a file
     *
     * @param serverCommands Commands to dump
     * @return True on successful file save
     */
    public static boolean dumpAllBukkitCommands(ArrayList<String> serverCommands, File file) {
        try {
            File parent = new File(file.getParent());
            if (!parent.exists())
                parent.mkdir();
            if (!file.exists())
                file.createNewFile();
        } catch (IOException e) {
            return false;
        }


        try {
            ConfigFile dumpFile = ConfigFile.loadConfig(file);
            dumpFile.set("commands", serverCommands);
            dumpFile.save();
        } catch (Exception e) {
            return false;
        }
        return true;
    }

}
