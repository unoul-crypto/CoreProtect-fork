package net.coreprotect.command;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;

import net.coreprotect.model.action.EntityActionFilter;
import net.coreprotect.model.action.LookupActions;

class LookupPermissionsTest {

    @Test
    void requiresAllCategoriesForDefaultMultiTableLookup() {
        Set<String> permissions = new HashSet<>(Set.of("coreprotect.lookup", "coreprotect.lookup.block",
                "coreprotect.lookup.container", "coreprotect.lookup.item", "coreprotect.lookup.click",
                "coreprotect.lookup.kill"));
        CommandSender sender = senderWith(permissions);

        assertFalse(LookupCommand.canRunStandardLookup(sender, List.of(), EntityActionFilter.DEFAULT, false));
        assertTrue(LookupCommand.canRunStandardLookup(sender, List.of(LookupActions.BLOCK_BREAK, LookupActions.BLOCK_PLACE), EntityActionFilter.NONE, false));
        permissions.add("coreprotect.lookup.spawn");
        assertTrue(LookupCommand.canRunStandardLookup(sender, List.of(), EntityActionFilter.DEFAULT, false));
    }

    @Test
    void checksCurrentPermissionsForStoredActionsAndLookupEntryPoint() {
        Set<String> permissions = new HashSet<>(Set.of("coreprotect.lookup", "coreprotect.lookup.container", "coreprotect.inspect"));
        CommandSender sender = senderWith(permissions);
        List<Integer> savedActions = List.of(LookupActions.INSPECT_CONTAINER);

        assertTrue(LookupCommand.canRunStandardLookup(sender, savedActions, EntityActionFilter.NONE, false));
        permissions.remove("coreprotect.lookup.container");
        assertFalse(LookupCommand.canRunStandardLookup(sender, savedActions, EntityActionFilter.NONE, false));
        permissions.add("coreprotect.lookup.container");
        permissions.remove("coreprotect.lookup");
        assertFalse(LookupCommand.canRunStandardLookup(sender, savedActions, EntityActionFilter.NONE, false));
    }

    @Test
    void nearPermissionAllowsBoundedBlockHistoryAndRespectsAnExplicitDenial() {
        Set<String> permissions = new HashSet<>(Set.of("coreprotect.lookup.near"));
        CommandSender sender = senderWith(permissions);
        List<Integer> blocks = List.of(LookupActions.BLOCK_BREAK, LookupActions.BLOCK_PLACE);

        assertTrue(LookupCommand.canRunStandardLookup(sender, blocks, EntityActionFilter.NONE, true));
        assertFalse(LookupCommand.canRunStandardLookup(sender, List.of(LookupActions.CONTAINER), EntityActionFilter.NONE, true));
        when(sender.isPermissionSet("coreprotect.lookup.block")).thenReturn(true);
        assertFalse(LookupCommand.canRunStandardLookup(sender, blocks, EntityActionFilter.NONE, true));
    }

    private static CommandSender senderWith(Set<String> permissions) {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission(anyString())).thenAnswer(call -> permissions.contains(call.getArgument(0)));
        return sender;
    }
}
