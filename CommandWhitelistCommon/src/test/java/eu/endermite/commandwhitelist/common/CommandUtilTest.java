package eu.endermite.commandwhitelist.common;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandUtilTest {

    // --- tokenizeCommand: normalization (slash, case, spaces, namespace) ---

    @Test
    void tokenizeBasic() {
        assertArrayEquals(new String[]{"warp", "vip"}, CommandUtil.tokenizeCommand("warp vip"));
    }

    @Test
    void tokenizeStripsLeadingSlash() {
        assertArrayEquals(new String[]{"warp", "vip"}, CommandUtil.tokenizeCommand("/warp vip"));
    }

    @Test
    void tokenizeLowercases() {
        assertArrayEquals(new String[]{"warp", "vip"}, CommandUtil.tokenizeCommand("Warp VIP"));
    }

    @Test
    void tokenizeCollapsesRepeatedSpaces() {
        assertArrayEquals(new String[]{"warp", "vip"}, CommandUtil.tokenizeCommand("warp   vip"));
    }

    @Test
    void tokenizeStripsNamespaceFromLabelOnly() {
        assertArrayEquals(new String[]{"warp", "vip"}, CommandUtil.tokenizeCommand("essentials:warp vip"));
    }

    @Test
    void tokenizeHandlesEverythingAtOnce() {
        assertArrayEquals(new String[]{"gamemode", "creative"},
                CommandUtil.tokenizeCommand("  /Minecraft:Gamemode   Creative "));
    }

    @Test
    void tokenizeBlankIsEmpty() {
        assertEquals(0, CommandUtil.tokenizeCommand("   ").length);
        assertEquals(0, CommandUtil.tokenizeCommand("/").length);
    }

    // --- subCommandMatches: the chosen "token-based" semantics ---

    @Test
    void blocksExactSubCommand() {
        assertTrue(matches("warp vip", "warp vip"));
    }

    @Test
    void blocksBypassAttempts() {
        assertTrue(matches("Warp vip", "warp vip"), "case");
        assertTrue(matches("warp  vip", "warp vip"), "double space");
        assertTrue(matches("essentials:warp vip", "warp vip"), "namespace");
        assertTrue(matches("warp vip now please", "warp vip"), "extra trailing args");
    }

    @Test
    void doesNotBlockPartialWordPrefix() {
        // intended trade-off of token matching: "vipfoo" is a different word than "vip"
        assertFalse(matches("warp vipfoo", "warp vip"));
    }

    @Test
    void doesNotBlockShorterOrDifferentCommand() {
        assertFalse(matches("warp", "warp vip"), "fewer tokens than the subcommand");
        assertFalse(matches("warpx vip", "warp vip"), "different label");
        assertFalse(matches("home vip", "warp vip"), "different command");
    }

    private static boolean matches(String message, String subCommand) {
        return CommandUtil.subCommandMatches(CommandUtil.tokenizeCommand(message), subCommand);
    }

    // --- getCommandLabel (PERF-007) ---

    @Test
    void commandLabel() {
        assertEquals("warp", CommandUtil.getCommandLabel("warp vip"));
        assertEquals("warp", CommandUtil.getCommandLabel("/warp vip"));
        assertEquals("warp", CommandUtil.getCommandLabel("warp"));
        assertEquals("warp", CommandUtil.getCommandLabel("/warp"));
    }

    @Test
    void commandLabelKeepsNamespace() {
        // allow-path: "/other:warp" runs a different plugin's command than "/warp", so the
        // namespace is part of the label (unlike tokenizeCommand's block-path normalization)
        assertEquals("essentials:warp", CommandUtil.getCommandLabel("essentials:warp"));
        assertEquals("minecraft:help", CommandUtil.getCommandLabel("minecraft:help"));
        assertEquals("essentials:warp", CommandUtil.getCommandLabel("/essentials:warp vip"));
    }

    @Test
    void namespacedCommandNeedsItsOwnWhitelistEntry() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("default", new CWGroup("default", List.of("warp", "Minecraft:Help"), List.of(), ""));
        assertFalse(CommandUtil.isCommandAllowed(groups, label("/essentials:warp vip"), permission -> false));
        assertFalse(CommandUtil.isCommandAllowed(groups, label("/help"), permission -> false));
        assertTrue(CommandUtil.isCommandAllowed(groups, label("/warp vip"), permission -> false));
        assertTrue(CommandUtil.isCommandAllowed(groups, label("/MINECRAFT:help"), permission -> false));
    }

    @Test
    void blockedSubCommandStillAppliesToNamespacedCommand() {
        // block-path stays namespace-insensitive, even for an explicitly whitelisted namespaced label
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("default", new CWGroup("default", List.of("essentials:warp"), List.of("warp vip"), ""));
        assertTrue(CommandUtil.isCommandAllowed(groups, label("/essentials:warp vip"), permission -> false));
        assertTrue(CommandUtil.isSubCommandBlocked(groups, "/essentials:warp vip", permission -> false));
    }

    /** Label as the execution listeners compute it. */
    private static String label(String message) {
        return CommandUtil.getCommandLabel(message).toLowerCase(Locale.ROOT);
    }

    // --- filterSuggestions (PERF-002) ---

    @Test
    void filterRemovesBlockedSuggestion() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "home", "spawn"));
        List<String> result = filter("/warp ", suggestions, "warp vip");
        assertEquals(Arrays.asList("home", "spawn"), result);
        // input list is not mutated when filtering happens
        assertEquals(Arrays.asList("vip", "home", "spawn"), suggestions);
    }

    @Test
    void filterReturnsInputWhenNothingToFilter() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "home"));
        // no copy is allocated when there are no blocked subcommands...
        assertSame(suggestions, filter("/warp ", suggestions));
        // ...or when none of them applies to the buffer / suggestions
        assertSame(suggestions, filter("/warp ", suggestions, "warp admin", "home vip"));
    }

    @Test
    void filterIgnoresCaseOfBufferAndBlockedSubCommand() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "home"));
        assertEquals(List.of("home"), filter("/WARP ", suggestions, "Warp VIP"));
    }

    @Test
    void filterCollapsesRepeatedSpacesInBuffer() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "home"));
        assertEquals(List.of("home"), filter("/warp   ", suggestions, "warp vip"));
    }

    @Test
    void filterStripsNamespaceFromBuffer() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "home"));
        assertEquals(List.of("home"), filter("/essentials:warp ", suggestions, "warp vip"));
    }

    @Test
    void filterRemovesSuggestionRegardlessOfItsOwnCase() {
        // the blocked "last argument" is matched case-insensitively against the actual
        // server-supplied suggestion strings too, not just exact-case List.remove
        List<String> suggestions = new ArrayList<>(Arrays.asList("VIP", "home"));
        assertEquals(List.of("home"), filter("/warp ", suggestions, "warp vip"));
    }

    @Test
    void filterAppliesWhileTypingTheBlockedArgument() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "vault"));
        assertEquals(List.of("vault"), filter("/warp v", suggestions, "warp vip"));
    }

    @Test
    void filterWaitsUntilThePrefixIsFullyTyped() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "admin"));
        // still typing the label: "vip" is not an argument of "warp" yet
        assertSame(suggestions, filter("/warp", suggestions, "warp vip"));
        // only the first token of a 3-token subcommand is typed
        assertSame(suggestions, filter("/lp ", suggestions, "lp user admin"));
        assertSame(suggestions, filter("/lp user", suggestions, "lp user admin"));
        assertEquals(List.of("vip"), filter("/lp user ", suggestions, "lp user admin"));
    }

    @Test
    void filterDoesNotApplyToAnotherLabelSharingThePrefix() {
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "home"));
        assertSame(suggestions, filter("/warpx ", suggestions, "warp vip"));
    }

    @Test
    void filterAppliesNonDefaultGroupOnlyWithPermission() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        CWGroup restricted = new CWGroup("restricted", List.of(), List.of("warp vip"), "");
        groups.put("restricted", restricted);
        List<String> suggestions = new ArrayList<>(Arrays.asList("vip", "home"));
        assertSame(suggestions, CommandUtil.filterSuggestions(groups, "/warp ", suggestions, permission -> false));
        assertEquals(List.of("home"),
                CommandUtil.filterSuggestions(groups, "/warp ", suggestions, restricted.getPermission()::equals));
    }

    @Test
    void filterQueriesPermissionsOnlyWhenSomethingWouldBeRemoved() {
        // every keystroke triggers a tab-complete request: groups whose subcommands don't
        // apply to the buffer must not cost a permission lookup
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("restricted", new CWGroup("restricted", List.of(), List.of("warp vip"), ""));
        List<String> queried = new ArrayList<>();
        Predicate<String> hasPermission = permission -> queried.add(permission) && false;
        CommandUtil.filterSuggestions(groups, "/home ", new ArrayList<>(List.of("vip")), hasPermission);
        CommandUtil.filterSuggestions(groups, "/warp ", new ArrayList<>(List.of("home")), hasPermission);
        assertEquals(List.of(), queried);
    }

    private static List<String> filter(String buffer, List<String> suggestions, String... blockedSubCommands) {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("default", new CWGroup("default", List.of(), List.of(blockedSubCommands), ""));
        return CommandUtil.filterSuggestions(groups, buffer, suggestions, permission -> false);
    }

    // --- getTabCompleteLabel: the whitelist check for argument tab-completion ---

    @Test
    void tabCompleteLabelOfArgumentCompletion() {
        assertEquals("warp", CommandUtil.getTabCompleteLabel("/warp "));
        assertEquals("warp", CommandUtil.getTabCompleteLabel("/warp vi"));
        assertEquals("warp", CommandUtil.getTabCompleteLabel("/warp vip "));
    }

    @Test
    void tabCompleteLabelIsNormalizedLikeTheExecutionPath() {
        // must agree with PlayerCommandPreProcessListener / BungeeChatEventListener, otherwise
        // tab-complete would expose (or hide) arguments of commands the player can(not) run
        for (String buffer : List.of("/Warp vip", "/essentials:warp vip", "/Essentials:WARP "))
            assertEquals(label(buffer), CommandUtil.getTabCompleteLabel(buffer), buffer);
        assertEquals("warp", CommandUtil.getTabCompleteLabel("/Warp vip"));
        assertEquals("essentials:warp", CommandUtil.getTabCompleteLabel("/Essentials:WARP "));
    }

    @Test
    void tabCompleteLabelIsNullWhileTypingTheLabel() {
        assertNull(CommandUtil.getTabCompleteLabel("/warp"));
        assertNull(CommandUtil.getTabCompleteLabel("/"));
    }

    @Test
    void tabCompleteLabelIsNullWithoutSlash() {
        assertNull(CommandUtil.getTabCompleteLabel("warp vip"));
        assertNull(CommandUtil.getTabCompleteLabel(""));
    }

    @Test
    void tabCompleteLabelIsNullForEmptyLabel() {
        assertNull(CommandUtil.getTabCompleteLabel("/ warp"));
    }

    // --- isCommandAllowed / isSubCommandBlocked: shared across Bukkit/Velocity/Waterfall,
    // so the whitelist-check logic can be exercised here without any platform Player mock ---

    @Test
    void commandAllowedForDefaultGroupRegardlessOfPermission() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("default", new CWGroup("default", List.of("spawn"), List.of(), ""));
        assertTrue(CommandUtil.isCommandAllowed(groups, "spawn", permission -> false));
    }

    @Test
    void commandAllowedOnlyWithGroupPermission() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        CWGroup vip = new CWGroup("vip", List.of("fly"), List.of(), "");
        groups.put("vip", vip);
        assertFalse(CommandUtil.isCommandAllowed(groups, "fly", permission -> false));
        assertTrue(CommandUtil.isCommandAllowed(groups, "fly", vip.getPermission()::equals));
    }

    @Test
    void commandNotAllowedWhenNotWhitelistedAnywhere() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("default", new CWGroup("default", List.of("spawn"), List.of(), ""));
        assertFalse(CommandUtil.isCommandAllowed(groups, "ban", permission -> true));
    }

    @Test
    void subCommandBlockedForDefaultGroupRegardlessOfPermission() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("default", new CWGroup("default", List.of(), List.of("warp vip"), ""));
        assertTrue(CommandUtil.isSubCommandBlocked(groups, "/Warp  vip", permission -> false));
    }

    @Test
    void subCommandBlockedOnlyWithGroupPermission() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        CWGroup vip = new CWGroup("vip", List.of(), List.of("warp vip"), "");
        groups.put("vip", vip);
        assertFalse(CommandUtil.isSubCommandBlocked(groups, "/warp vip", permission -> false));
        assertTrue(CommandUtil.isSubCommandBlocked(groups, "/warp vip", vip.getPermission()::equals));
    }

    @Test
    void commandAllowedQueriesPermissionOnlyOfGroupsWhitelistingTheLabel() {
        // runs on every tab-complete request: a permission lookup per configured group is wasted
        // work when the group doesn't whitelist the command anyway
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("admin", new CWGroup("admin", List.of("ban"), List.of(), ""));
        CWGroup vip = new CWGroup("vip", List.of("fly"), List.of(), "");
        groups.put("vip", vip);
        List<String> queried = new ArrayList<>();
        assertTrue(CommandUtil.isCommandAllowed(groups, "fly", permission -> queried.add(permission)));
        assertEquals(List.of(vip.getPermission()), queried);
    }

    @Test
    void subCommandBlockedQueriesPermissionOnlyWhenASubCommandMatches() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        CWGroup vip = new CWGroup("vip", List.of(), List.of("warp vip"), "");
        groups.put("vip", vip);
        List<String> queried = new ArrayList<>();
        assertFalse(CommandUtil.isSubCommandBlocked(groups, "/home vip", permission -> queried.add(permission)));
        assertEquals(List.of(), queried);
        assertTrue(CommandUtil.isSubCommandBlocked(groups, "/warp vip", permission -> queried.add(permission)));
        assertEquals(List.of(vip.getPermission()), queried);
    }

    // --- getAllowedCommands: the command set sent to the client's command tree ---

    @Test
    void allowedCommandsUnionOfDefaultAndPermittedGroups() {
        Map<String, CWGroup> groups = new LinkedHashMap<>();
        groups.put("default", new CWGroup("default", List.of("spawn", "Warp"), List.of(), ""));
        CWGroup vip = new CWGroup("vip", List.of("fly", "spawn"), List.of(), "");
        groups.put("vip", vip);
        groups.put("admin", new CWGroup("admin", List.of("ban"), List.of(), ""));
        assertEquals(Set.of("spawn", "warp"), CommandUtil.getAllowedCommands(groups, permission -> false));
        assertEquals(Set.of("spawn", "warp", "fly"), CommandUtil.getAllowedCommands(groups, vip.getPermission()::equals));
    }
}
