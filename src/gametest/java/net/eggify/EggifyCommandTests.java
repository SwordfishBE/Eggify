package net.eggify;

import java.util.Optional;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class EggifyCommandTests {
    @GameTest
    public void restrictedCommandsKeepTheirAccessRules(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var players = server.getPlayerList();
        var player = helper.makeMockServerPlayerInLevel();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EGG));
        var config = EggifyMod.CONFIG.getConfig();
        boolean useLuckPerms = config.useLuckPerms;
        boolean allowInfo = config.allowCommandPermissionNode;
        boolean allowDebug = config.allowDebugCommand;

        try {
            config.useLuckPerms = false;
            config.allowCommandPermissionNode = false;
            config.allowDebugCommand = false;
            var source = player.createCommandSourceStack();
            for (String command : new String[] {"info", "held", "reload"}) {
                helper.assertTrue(run(source, command) == 0, "Non-operator must be denied: " + command);
            }
            helper.assertTrue(EggifyMod.CONFIG.getConfig() == config, "Denied reload must not replace active config");

            config.allowCommandPermissionNode = true;
            helper.assertTrue(run(source, "info") == 1, "Info toggle must allow non-operators");
            helper.assertTrue(run(source, "held") == 0, "Info toggle must not grant held access");
            config.allowDebugCommand = true;
            helper.assertTrue(run(source, "held") == 1, "Debug toggle must allow held inspection");
            helper.assertTrue(run(source, "reload") == 0, "Config toggles must not grant reload access");

            config.allowCommandPermissionNode = false;
            config.allowDebugCommand = false;
            players.op(player.nameAndId(), Optional.of(LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
            for (String command : new String[] {"info", "held", "reload"}) {
                helper.assertTrue(run(player.createCommandSourceStack(), command) == 1,
                    "Operator must be allowed: " + command);
            }
            helper.assertTrue(EggifyMod.CONFIG.getConfig() != config, "Allowed reload must load the config");
        } finally {
            players.deop(player.nameAndId());
            var current = EggifyMod.CONFIG.getConfig();
            current.useLuckPerms = useLuckPerms;
            current.allowCommandPermissionNode = allowInfo;
            current.allowDebugCommand = allowDebug;
        }
        helper.succeed();
    }

    @GameTest
    public void fabricPermissionLookupPreservesNodesAndDefaultDenial(GameTestHelper helper) throws Exception {
        var player = helper.makeMockServerPlayerInLevel();
        var uuid = player.getUUID();
        var request = new java.util.concurrent.atomic.AtomicReference<String>();
        var decision = new java.util.concurrent.atomic.AtomicReference<Boolean>();
        PermissionEvents.ON_REQUEST.register(new PermissionEvents.OnRequest() {
            @Override
            public <T> T handlePermissionRequest(PermissionContext context, PermissionNode<T> node) {
                if (!uuid.equals(context.uuid()) || !node.key().toString().equals(request.get())) {
                    return null;
                }
                Boolean value = decision.get();
                return value == null ? null : node.cast(value);
            }
        });
        var check = PermissionHelper.class.getDeclaredMethod("hasPermission", ServerPlayer.class, String.class);
        check.setAccessible(true);
        try {
            for (String node : new String[] {"eggify.use", "eggify.command", "eggify.debug",
                    "eggify.special.craft", "eggify.special.use"}) {
                request.set(node.replaceFirst("\\.", ":"));
                decision.set(null);
                helper.assertTrue(Boolean.FALSE.equals(check.invoke(null, player, node)), "Undefined node must deny: " + node);
                decision.set(true);
                helper.assertTrue(Boolean.TRUE.equals(check.invoke(null, player, node)), "Provider grant must allow: " + node);
                decision.set(false);
                helper.assertTrue(Boolean.FALSE.equals(check.invoke(null, player, node)), "Provider denial must deny: " + node);
            }
        } finally {
            request.set(null);
            decision.set(null);
        }
        helper.succeed();
    }

    private static int run(CommandSourceStack source, String command) {
        int[] result = {0};
        source.getServer().getCommands().performPrefixedCommand(source.withCallback((success, value) -> {
            if (success) {
                result[0] = value;
            }
        }), "eggify " + command);
        return result[0];
    }
}
