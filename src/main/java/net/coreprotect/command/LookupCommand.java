package net.coreprotect.command;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;

import net.coreprotect.command.lookup.BlockLookupThread;
import net.coreprotect.command.lookup.ChestTransactionLookupThread;
import net.coreprotect.command.lookup.EntityInteractionLookupThread;
import net.coreprotect.command.lookup.LogicalLookupThread;
import net.coreprotect.command.lookup.StandardLookupThread;
import net.coreprotect.command.parser.ActionParser;
import net.coreprotect.command.parser.MessageFilterParser;
import net.coreprotect.command.parser.RollbackStateParser;
import net.coreprotect.command.logical.LogicalQuery;
import net.coreprotect.command.logical.LogicalQueryRegistry;
import net.coreprotect.config.Config;
import net.coreprotect.config.ConfigHandler;
import net.coreprotect.language.Phrase;
import net.coreprotect.language.Selector;
import net.coreprotect.model.action.EntityActionFilter;
import net.coreprotect.model.action.LookupActions;
import net.coreprotect.model.lookup.LookupOutputMode;
import net.coreprotect.model.lookup.LookupRollbackState;
import net.coreprotect.utility.Chat;
import net.coreprotect.utility.ChatMessage;
import net.coreprotect.utility.Color;
import net.coreprotect.utility.WorldUtils;
import net.coreprotect.utility.ErrorReporter;

public class LookupCommand {
    public static void runCommand(CommandSender player, Command command, boolean permission, String[] args) {
        boolean near = args[0].equalsIgnoreCase("near");
        if (!near && Config.getGlobal().LOGICAL_QUERY_MODE && runLogicalLookup(player, command, permission, args)) {
            return;
        }

        int resultc = args.length;
        MessageFilterParser.ParseResult messageFilterResult = CommandParser.parseMessageFilters(args);
        args = messageFilterResult.getArguments();
        List<String> argFilters = messageFilterResult.getFilters();
        args = CommandParser.parsePage(args);
        Location lo = CommandParser.parseLocation(player, args);
        // List<String> arg_uuids = new ArrayList<String>();
        List<String> argUsers = CommandParser.parseUsers(args);
        Integer[] argRadius = CommandParser.parseRadius(args, player, lo);
        int argNoisy = CommandParser.parseNoisy(args);
        ActionParser.ParseResult actionResult = CommandParser.parseActions(args, true);
        List<Integer> argAction = actionResult.getActions();
        EntityActionFilter argEntityActionFilter = actionResult.getEntityActionFilter();
        List<Object> argBlocks = CommandParser.parseRestricted(player, args, argAction);
        Map<Object, Boolean> argExclude = CommandParser.parseExcluded(player, args, argAction);
        List<String> argExcludeUsers = CommandParser.parseExcludedUsers(player, args);
        String ts = CommandParser.parseTimeString(args);
        long[] argTime = CommandParser.parseTime(args);
        long startTime = argTime[0];
        long endTime = argTime[1];
        int argWid = CommandParser.parseWorld(args, true, true);
        int parseRows = CommandParser.parseRows(args);
        boolean summary = CommandParser.parseSummary(args);
        LookupOutputMode outputMode = summary ? LookupOutputMode.SUMMARY
                : CommandParser.parseCount(args) ? LookupOutputMode.COUNT : LookupOutputMode.DETAIL;
        RollbackStateParser.ParseResult rollbackStateResult = CommandParser.parseRollbackState(args);
        LookupRollbackState rollbackState = rollbackStateResult.getState();
        boolean worldedit = CommandParser.parseWorldEdit(args);
        boolean forceglobal = CommandParser.parseForceGlobal(args);
        boolean pageLookup = isPageLookup(args);

        if (argBlocks == null || argExclude == null || argExcludeUsers == null) {
            return;
        }

        if (rollbackStateResult.isConflicting()) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_PARAMETER, "#rolledback + #restored"));
            return;
        }

        if (args[0].toLowerCase(Locale.ROOT).equals("page") && (args.length != 2 || !isAsciiDigits(args[1]))) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_PARAMETERS, Color.WHITE, "/co page <page>"));
            return;
        }

        int argExcluded = argExclude.size();
        int argRestricted = argBlocks.size();

        if (!CommandParser.validateTargetCombination(player, argBlocks, argExclude.keySet(), argAction, argEntityActionFilter, true)) {
            return;
        }

        if (argWid == -1) {
            String worldName = CommandParser.parseWorldName(args, true);
            Chat.sendMessage(player, new ChatMessage(Phrase.build(Phrase.WORLD_NOT_FOUND, worldName)).build());
            return;
        }

        String playerName = player.getName();
        int type = pageLookup ? ConfigHandler.lookupType.getOrDefault(playerName, 0) : 4;
        String savedCommand = pageLookup ? ConfigHandler.lookupCommand.get(playerName) : null;
        if (pageLookup && (type == 0 || savedCommand == null)) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.NO_RESULTS_PAGE, Selector.FIRST));
            return;
        }

        boolean inspectorPage = pageLookup && type != 5;
        if ((!pageLookup && !permission) || (inspectorPage && !player.hasPermission("coreprotect.inspect"))) {
            Chat.sendMessage(player, new ChatMessage(Phrase.build(Phrase.NO_PERMISSION)).build());
            return;
        }
        if (ConfigHandler.converterRunning) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.UPGRADE_IN_PROGRESS));
            return;
        }
        if (ConfigHandler.purgeRunning) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.PURGE_IN_PROGRESS));
            return;
        }
        if (resultc < 2) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_PARAMETERS, "/co l <params>"));
            return;
        }
        if (argAction.contains(-1)) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_ACTION));
            return;
        }
        if (rollbackState != LookupRollbackState.ANY && (argAction.contains(LookupActions.CHAT) || argAction.contains(LookupActions.COMMAND) || argAction.contains(LookupActions.SESSION) || argAction.contains(LookupActions.USERNAME) || argAction.contains(LookupActions.SIGN))) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INCOMPATIBLE_ACTION, rollbackState == LookupRollbackState.ROLLED_BACK ? "#rolledback" : "#restored"));
            return;
        }
        if (messageFilterResult.isSpecified()) {
            if (messageFilterResult.hasInvalidLength()) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MESSAGE_FILTER_TOO_SHORT, Integer.toString(MessageFilterParser.MINIMUM_FILTER_CODE_POINTS)));
                return;
            }
            boolean messageLookup = !argAction.isEmpty() && argAction.stream().allMatch(action -> action == LookupActions.CHAT || action == LookupActions.COMMAND);
            boolean signLookup = !argAction.isEmpty() && argAction.stream().allMatch(action -> action == LookupActions.SIGN);
            if (!messageLookup && !signLookup) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INCOMPATIBLE_ACTION, "f:<filter>"));
                return;
            }
        }
        if (worldedit && argRadius == null) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_SELECTION, "WorldEdit"));
            return;
        }
        if (argRadius != null && argRadius[0] == -1) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_RADIUS));
            return;
        }
        if (isLookupBusy(playerName)) {
            Chat.sendMessage(player, new ChatMessage(Phrase.build(Phrase.DATABASE_BUSY)).build());
            return;
        }
        boolean textLookup = argAction.contains(LookupActions.CHAT) || argAction.contains(LookupActions.COMMAND)
                || argAction.contains(LookupActions.SESSION) || argAction.contains(LookupActions.USERNAME) || argAction.contains(LookupActions.SIGN);
        if (textLookup) {
            if (argAction.contains(LookupActions.USERNAME) && !player.hasPermission("coreprotect.lookup.username")) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.NO_PERMISSION));
                return;
            }
            if (argAction.contains(LookupActions.SIGN) && !player.hasPermission("coreprotect.lookup.sign")) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.NO_PERMISSION));
                return;
            }
            if (argAction.contains(LookupActions.ITEM) && !argAction.contains(LookupActions.CONTAINER) && !player.hasPermission("coreprotect.lookup.item")) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.NO_PERMISSION));
                return;
            }
            if (LookupActions.isInventoryLookup(argAction) && !player.hasPermission("coreprotect.lookup.inventory")) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.NO_PERMISSION));
                return;
            }
        }
        if (argAction.contains(LookupActions.CHAT) || argAction.contains(LookupActions.COMMAND) || argAction.contains(LookupActions.SESSION) || argAction.contains(LookupActions.USERNAME) || argAction.contains(LookupActions.SIGN)) {
            if (argAction.contains(LookupActions.USERNAME) && (argRadius != null || argWid > 0 || worldedit)) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INCOMPATIBLE_ACTION, "r:"));
                return;
            }
            if (argBlocks.size() > 0) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INCOMPATIBLE_ACTION, "i:"));
                return;
            }
            if (argExclude.size() > 0) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INCOMPATIBLE_ACTION, "e:"));
                return;
            }
        }

        if (startTime <= 0 && argRadius == null && !pageLookup && !textLookup && type == 4 && (argBlocks.size() > 0 || argUsers.size() > 0 || forceglobal)) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_LOOKUP_TIME, Selector.FIRST));
            return;
        }

        if (LookupActions.isInventoryLookup(argAction)) {
            if (argUsers.size() == 0 && LookupActions.requiresInventoryUser(argAction)) {
                Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_ACTION_USER));
                return;
            }

            argExclude.put(Material.FIRE, false);
            argExclude.put(Material.WATER, false);
            argExclude.put(Material.FARMLAND, false);
            argExcludeUsers.add("#hopper");
        }

        if (type == 1) {
            PageSelection pageSelection = parsePageSelection(player, args, 7, parseRows, true);
            boolean defaultRe = pageSelection.defaultRows;
            int p = pageSelection.page;
            int re = pageSelection.rows;

            String[] data = savedCommand.split("\\.");
            int x = Integer.parseInt(data[0]);
            int y = Integer.parseInt(data[1]);
            int z = Integer.parseInt(data[2]);
            int wid = Integer.parseInt(data[3]);
            int x2 = Integer.parseInt(data[4]);
            int y2 = Integer.parseInt(data[5]);
            int z2 = Integer.parseInt(data[6]);
            if (defaultRe) {
                re = Integer.parseInt(data[7]);
            }

            String bc = x + "." + y + "." + z + "." + wid + "." + x2 + "." + y2 + "." + z2 + "." + re;
            ConfigHandler.lookupCommand.put(player.getName(), bc);

            String world = WorldUtils.getWorldName(wid);
            World bukkitWorld = Bukkit.getServer().getWorld(world);
            if (bukkitWorld == null) {
                Chat.sendMessage(player, new ChatMessage(Phrase.build(Phrase.WORLD_NOT_FOUND, world)).build());
                return;
            }
            double dx = 0.5 * (x + x2);
            double dy = 0.5 * (y + y2);
            double dz = 0.5 * (z + z2);
            final Location location = new Location(bukkitWorld, dx, dy, dz);

            Runnable runnable = new ChestTransactionLookupThread(player, command, location, p, re);
            Thread thread = new Thread(runnable);
            thread.start();
        }
        else if (type == 2 || type == 3 || type == 7 || type == 8 || type == 9) {
            PageSelection pageSelection = parsePageSelection(player, args, 7, parseRows, true);
            boolean defaultRe = pageSelection.defaultRows;
            int page = pageSelection.page;
            int re = pageSelection.rows;

            if (type == 9) {
                Runnable runnable = new EntityInteractionLookupThread(player, command, page, re);
                Thread thread = new Thread(runnable);
                thread.start();
                return;
            }

            String[] data = savedCommand.split("\\.");
            int x = Integer.parseInt(data[0]);
            int y = Integer.parseInt(data[1]);
            int z = Integer.parseInt(data[2]);
            int wid = Integer.parseInt(data[3]);
            int lookupType = Integer.parseInt(data[4]);
            if (defaultRe) {
                re = Integer.parseInt(data[5]);
            }

            String bc = x + "." + y + "." + z + "." + wid + "." + lookupType + "." + re;
            Integer entitySpawnRowId = type == 2 && data.length > 6 ? Integer.valueOf(data[6]) : null;
            if (entitySpawnRowId != null) {
                bc += "." + entitySpawnRowId;
            }
            ConfigHandler.lookupCommand.put(player.getName(), bc);

            String world = WorldUtils.getWorldName(wid);
            World bukkitWorld = Bukkit.getServer().getWorld(world);
            if (bukkitWorld == null) {
                Chat.sendMessage(player, new ChatMessage(Phrase.build(Phrase.WORLD_NOT_FOUND, world)).build());
                return;
            }
            final Block block = bukkitWorld.getBlockAt(x, y, z);
            final BlockState blockState = block.getState();

            Runnable runnable = new BlockLookupThread(player, command, block, blockState, page, re, type, entitySpawnRowId);
            Thread thread = new Thread(runnable);
            thread.start();
        }
        else if (type == 4 || type == 5) {
            int defaultRowCount = outputMode == LookupOutputMode.SUMMARY ? 8 : 4;
            if (outputMode != LookupOutputMode.SUMMARY && (argAction.contains(LookupActions.CHAT) || argAction.contains(LookupActions.COMMAND) || argAction.contains(LookupActions.USERNAME) || LookupActions.isInventoryLookup(argAction))) {
                defaultRowCount = 7;
            }
            PageSelection pageSelection = parsePageSelection(player, args, defaultRowCount, parseRows, type == 5);
            boolean defaultRe = pageSelection.defaultRows;
            int pa = pageSelection.page;
            int re = pageSelection.rows;

            int g = 1;
            if (argUsers.contains("#global")) {
                if (argRadius == null) {
                    g = 0;
                }
            }

            if (g == 1 && hasLookupScope(pageLookup || textLookup, argBlocks.size(), argUsers.size(), argRadius, forceglobal)) {
                Integer MAX_RADIUS = Config.getGlobal().MAX_RADIUS;
                if (argRadius != null) {
                    int radiusValue = argRadius[0];
                    if (radiusValue > MAX_RADIUS && MAX_RADIUS > 0) {
                        Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MAXIMUM_RADIUS, MAX_RADIUS.toString(), Selector.FIRST));
                        Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.GLOBAL_LOOKUP));
                        return;
                    }
                }

                if (argUsers.size() == 0) {
                    argUsers.add("#global");
                }
                List<String> rollbackusers = argUsers;
                int c = 0;
                for (String ruser : rollbackusers) {
                    if (Bukkit.getServer() != null) {
                        List<Player> players = Bukkit.getServer().matchPlayer(ruser);
                        for (Player p : players) {
                            if (p.getName().equalsIgnoreCase(ruser)) {
                                rollbackusers.set(c, p.getName());
                            }
                        }
                    }
                    c++;

                    if (LookupActions.requiresInventoryUser(argAction)) {
                        if (ruser.startsWith("#")) {
                            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_USERNAME, ruser));
                            return;
                        }
                    }
                }

                long timeStart = -1;
                long timeEnd = 0;
                int x = 0;
                int y = 0;
                int z = 0;
                int wid = 0;

                if (type == 5) {
                    // The lookup worker acquires this monitor before publishing a new page's state.
                    synchronized (ConfigHandler.lookupThrottle) {
                        if (isLookupBusy(playerName) || ConfigHandler.lookupType.getOrDefault(playerName, 0) != 5
                                || savedCommand != ConfigHandler.lookupCommand.get(playerName)) {
                            Chat.sendMessage(player, new ChatMessage(Phrase.build(Phrase.DATABASE_BUSY)).build());
                            return;
                        }
                        String[] data = savedCommand.split("\\.");
                        near = data.length > 11 && Boolean.parseBoolean(data[11]);
                        x = Integer.parseInt(data[0]);
                        y = Integer.parseInt(data[1]);
                        z = Integer.parseInt(data[2]);
                        wid = Integer.parseInt(data[3]);
                        timeStart = Long.parseLong(data[4]);
                        timeEnd = Long.parseLong(data[5]);
                        argNoisy = Integer.parseInt(data[6]);
                        argExcluded = Integer.parseInt(data[7]);
                        argRestricted = Integer.parseInt(data[8]);
                        argWid = Integer.parseInt(data[9]);
                        if (defaultRe) {
                            re = Integer.parseInt(data[10]);
                        }

                        rollbackusers = ConfigHandler.lookupUlist.get(player.getName());
                        argBlocks = ConfigHandler.lookupBlist.get(player.getName());
                        argExclude = ConfigHandler.lookupElist.get(player.getName());
                        argExcludeUsers = ConfigHandler.lookupEUserlist.get(player.getName());
                        argAction = ConfigHandler.lookupAlist.get(player.getName());
                        argEntityActionFilter = ConfigHandler.lookupEntityActionFilter.getOrDefault(player.getName(), EntityActionFilter.DEFAULT);
                        argFilters = ConfigHandler.lookupFlist.getOrDefault(player.getName(), Collections.emptyList());
                        argRadius = ConfigHandler.lookupRadius.get(player.getName());
                        ts = ConfigHandler.lookupTime.get(player.getName());
                        outputMode = ConfigHandler.lookupOutputMode.getOrDefault(player.getName(), LookupOutputMode.DETAIL);
                        rollbackState = ConfigHandler.lookupRollbackState.getOrDefault(player.getName(), LookupRollbackState.ANY);
                        startTime = 1;
                        endTime = 0;
                    }
                }
                else {
                    if (lo != null) {
                        x = lo.getBlockX();
                        z = lo.getBlockZ();
                        if (lo.getWorld() != null) {
                            wid = WorldUtils.getWorldId(lo.getWorld().getName());
                        }
                    }

                    if (rollbackusers.size() == 1 && rollbackusers.contains("#global") && argAction.contains(LookupActions.USERNAME)) {
                        Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_PARAMETERS, "/co l a:username u:<user>"));
                        return;
                    }

                    if (rollbackusers.contains("#container")) {
                        if (argAction.contains(LookupActions.CHAT) || argAction.contains(LookupActions.COMMAND) || argAction.contains(LookupActions.SESSION) || argAction.contains(LookupActions.USERNAME) || argAction.contains(LookupActions.SIGN) || argAction.contains(LookupActions.ITEM)) {
                            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_USERNAME, "#container"));
                            return;
                        }

                        boolean valid = false;
                        if (ConfigHandler.lookupType.get(player.getName()) != null) {
                            int lookupType = ConfigHandler.lookupType.get(player.getName());
                            if (lookupType == 1) {
                                valid = true;
                            }
                            else if (lookupType == 5) {
                                List<String> lookupUsers = ConfigHandler.lookupUlist.get(player.getName());
                                if (lookupUsers != null && lookupUsers.contains("#container")) {
                                    valid = true;
                                }
                            }
                        }

                        if (valid) {
                            String lcommand = ConfigHandler.lookupCommand.get(player.getName());
                            String[] data = lcommand.split("\\.");
                            x = Integer.parseInt(data[0]);
                            y = Integer.parseInt(data[1]);
                            z = Integer.parseInt(data[2]);
                            wid = Integer.parseInt(data[3]);
                            argAction.add(LookupActions.INSPECT_CONTAINER);
                            argRadius = null;
                            argWid = 0;
                        }
                        else {
                            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_CONTAINER));
                            return;
                        }
                    }
                }

                if (type == 4 && argAction.isEmpty() && !hasDefaultLookupPermissions(player)) {
                    argAction.add(LookupActions.BLOCK_BREAK);
                    argAction.add(LookupActions.BLOCK_PLACE);
                    argEntityActionFilter = EntityActionFilter.NONE;
                }

                if (!canRunStandardLookup(player, argAction, argEntityActionFilter, near)) {
                    Chat.sendMessage(player, new ChatMessage(Phrase.build(Phrase.NO_PERMISSION)).build());
                    return;
                }

                try {
                    if (timeStart == -1) {
                        if (startTime <= 0) {
                            timeStart = 0;
                        }
                        else {
                            timeStart = (System.currentTimeMillis() / 1000L) - startTime;
                        }
                        if (endTime <= 0) {
                            timeEnd = 0;
                        }
                        else {
                            timeEnd = (System.currentTimeMillis() / 1000L) - endTime;
                        }
                    }

                    Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Color.ITALIC + Phrase.build(Phrase.LOOKUP_SEARCHING));

                    Runnable runnable = new StandardLookupThread(player, command, rollbackusers, argBlocks, argExclude, argExcludeUsers, argAction, argEntityActionFilter, argFilters, argRadius, lo, x, y, z, wid, argWid, timeStart, timeEnd, argNoisy, argExcluded, argRestricted, pa, re, type, ts, outputMode, rollbackState, near);
                    Thread thread = new Thread(runnable);
                    thread.start();
                }
                catch (Exception e) {
                    ErrorReporter.report(e);
                }
            }
            else {
                // Functions.sendMessage(player, ChatColors.RED + "You did not specify a lookup radius.");
                if (argUsers.size() == 0 && argBlocks.size() == 0 && (argWid > 0 || forceglobal)) {
                    Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_LOOKUP_USER, Selector.FIRST));
                    return;
                }
                else if (argUsers.size() == 0 && argBlocks.size() == 0 && argRadius == null) {
                    Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_LOOKUP_USER, Selector.SECOND));
                    return;
                }
                else {
                    Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_PARAMETERS, "/co l <params>"));
                }
            }
        }
        else {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_PARAMETERS, "/co l <params>"));
        }
    }

    static boolean canRunStandardLookup(CommandSender player, List<Integer> actions, EntityActionFilter entityFilter, boolean near) {
        if (actions == null || !player.hasPermission(near ? "coreprotect.lookup.near" : "coreprotect.lookup")) {
            return false;
        }
        if (actions.isEmpty()) {
            return hasDefaultLookupPermissions(player);
        }

        boolean implicitNearBlocks = near && entityFilter == EntityActionFilter.NONE
                && actions.size() == 2 && actions.contains(LookupActions.BLOCK_BREAK) && actions.contains(LookupActions.BLOCK_PLACE)
                && !player.isPermissionSet("coreprotect.lookup.block");
        boolean blocks = actions.contains(LookupActions.BLOCK_BREAK) || actions.contains(LookupActions.BLOCK_PLACE);
        boolean container = actions.contains(LookupActions.CONTAINER);
        boolean item = actions.contains(LookupActions.ITEM);
        return (implicitNearBlocks || !blocks || player.hasPermission("coreprotect.lookup.block"))
                && (!actions.contains(LookupActions.INTERACTION) || player.hasPermission("coreprotect.lookup.click"))
                && (!actions.contains(LookupActions.ENTITY_KILL) || player.hasPermission("coreprotect.lookup.kill"))
                && (!actions.contains(LookupActions.ENTITY_SPAWN) || player.hasPermission("coreprotect.lookup.spawn"))
                && (!(actions.contains(LookupActions.INSPECT_CONTAINER) || (container && !item)) || player.hasPermission("coreprotect.lookup.container"))
                && (!actions.contains(LookupActions.CHAT) || player.hasPermission("coreprotect.lookup.chat"))
                && (!actions.contains(LookupActions.COMMAND) || player.hasPermission("coreprotect.lookup.command"))
                && (!actions.contains(LookupActions.SESSION) || player.hasPermission("coreprotect.lookup.session"))
                && (!actions.contains(LookupActions.USERNAME) || player.hasPermission("coreprotect.lookup.username"))
                && (!actions.contains(LookupActions.SIGN) || player.hasPermission("coreprotect.lookup.sign"))
                && (!(item && !container) || player.hasPermission("coreprotect.lookup.item"))
                && (!(container && item) || player.hasPermission("coreprotect.lookup.inventory"));
    }

    private static boolean hasDefaultLookupPermissions(CommandSender player) {
        return player.hasPermission("coreprotect.lookup.block")
                && player.hasPermission("coreprotect.lookup.container")
                && player.hasPermission("coreprotect.lookup.item")
                && player.hasPermission("coreprotect.lookup.click")
                && player.hasPermission("coreprotect.lookup.kill")
                && player.hasPermission("coreprotect.lookup.spawn");
    }

    private static boolean isLookupBusy(String playerName) {
        Object[] state = ConfigHandler.lookupThrottle.get(playerName);
        return state != null && ((boolean) state[0] || System.currentTimeMillis() - (long) state[1] < 50);
    }

    private static boolean isPageLookup(String[] args) {
        return args.length == 2 && args[1].matches("[0-9]+(?::[0-9]+)?");
    }

    public static boolean hasLookupScope(boolean pageLookup, int blockCount, int userCount, Integer[] radius, boolean forceglobal) {
        return pageLookup || blockCount > 0 || userCount > 0 || radius != null || forceglobal;
    }

    private static boolean runLogicalLookup(CommandSender player, Command command, boolean permission, String[] args) {
        boolean pageLookup = isLogicalPageLookup(args);
        if (pageLookup && (!Integer.valueOf(5).equals(ConfigHandler.lookupType.get(player.getName())) || LogicalQueryRegistry.get(player.getName()) == null)) {
            // Inspector and legacy lookups keep their pagination data in
            // ConfigHandler.lookupCommand. A stale logical query must not
            // intercept /co page or the clickable page arrows.
            return false;
        }

        if (!permission) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.NO_PERMISSION));
            return true;
        }

        args = CommandParser.parsePage(args);
        if (pageLookup && !isPageLookup(args)) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_PARAMETERS, Color.WHITE, "/co page <page>"));
            return true;
        }

        try {
            LogicalQuery query;
            Location origin;
            Integer[] worldEditSelection = null;
            if (pageLookup) {
                query = LogicalQueryRegistry.get(player.getName());
                origin = LogicalQueryRegistry.getOrigin(player.getName());
                worldEditSelection = LogicalQueryRegistry.getSelection(player.getName());
                if (query == null) {
                    return false;
                }
            }
            else {
                query = LogicalQuery.parse(args);
                origin = CommandParser.parseLocation(player, args);
                if (query.hasTermValue("r", "#worldedit", "#we") || query.hasTermValue("radius", "#worldedit", "#we") || query.hasTermValue("inselectedregion", "true")) {
                    worldEditSelection = WorldEditHandler.runWorldEditCommand(player);
                    if (worldEditSelection == null) {
                        Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.INVALID_SELECTION, "WorldEdit"));
                        return true;
                    }
                }
                boolean bounded = query.hasTermPrefix("t", "time", "r", "radius", "world", "w");
                if (!bounded) {
                    Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Phrase.build(Phrase.MISSING_LOOKUP_TIME, Selector.FIRST));
                    return true;
                }
            }

            PageSelection page = parsePageSelection(player, args, 7, CommandParser.parseRows(args), pageLookup);

            boolean countOnly = CommandParser.parseCount(args);
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + Color.ITALIC + Phrase.build(Phrase.LOOKUP_SEARCHING));
            Thread thread = new Thread(new LogicalLookupThread(player, command, query, origin, worldEditSelection, page.page, page.rows, countOnly));
            thread.start();
            return true;
        }
        catch (IllegalArgumentException e) {
            Chat.sendMessage(player, Color.DARK_AQUA + "CoreProtect " + Color.WHITE + "- " + e.getMessage());
            return true;
        }
    }

    public static boolean isLogicalPageLookup(String[] args) {
        if (args.length == 0) {
            return false;
        }
        if (args[0].equalsIgnoreCase("page")) {
            return true;
        }
        if (args.length != 2 || (!args[0].equalsIgnoreCase("lookup") && !args[0].equalsIgnoreCase("l"))) {
            return false;
        }

        return args[1].matches("(?i)(?:page:)?[0-9]+(?::[0-9]+)?");
    }

    private static boolean isAsciiDigits(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static PageSelection parsePageSelection(CommandSender player, String[] args, int defaultRows, int parsedRows, boolean parseArgPage) {
        boolean defaultRe = true;
        int page = 1;
        int rows = (parsedRows > 0) ? parsedRows : defaultRows;
        if (parseArgPage && args.length > 1) {
            String pages = args[1];
            if (pages.contains(":")) {
                String[] data = pages.split(":");
                pages = data[0];
                String results = data.length > 1 ? data[1] : "";
                results = results.replaceAll("[^0-9]", "");
                if (!results.isEmpty() && results.length() < 10) {
                    int r = Integer.parseInt(results);
                    if (r > 0) {
                        rows = r;
                        defaultRe = false;
                    }
                }
            }
            pages = pages.replaceAll("[^0-9]", "");
            if (!pages.isEmpty() && pages.length() < 10) {
                int p = Integer.parseInt(pages);
                if (p > 0) {
                    page = p;
                }
            }
        }
        if (rows > 1000) {
            rows = 1000;
        }
        if (rows > 100 && !(player instanceof ConsoleCommandSender)) {
            rows = 100;
        }
        return new PageSelection(page, rows, defaultRe);
    }

    private static final class PageSelection {
        private final int page;
        private final int rows;
        private final boolean defaultRows;

        private PageSelection(int page, int rows, boolean defaultRows) {
            this.page = page;
            this.rows = rows;
            this.defaultRows = defaultRows;
        }
    }
}
