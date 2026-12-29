package dev.hoyin1600p.vhaccelerator.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import dev.hoyin1600p.vhaccelerator.VHAcceleratorCommand;
import dev.hoyin1600p.vhaccelerator.client.config.ClientSettingsCommand;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

class SettingsCommandTogglesTest {
    private static final List<String> VHA_130_SERVER_SETTINGS = List.of(
            "optimizeChunkLighting",
            "fixVanillaAndForgeMemoryLeaks",
            "shareAe2ThingsDiskStrings",
            "fixModMemoryLeaks",
            "optimizeWorldgen",
            "hardenPacketAndNbtParsing",
            "indexCraftingRecipes",
            "optimizeServerTick",
            "optimizeStructureAndChunkGen",
            "optimizeEntityAndNetwork",
            "fixVanillaGameplayBugs",
            "guardTickingCrashExceptions",
            "fixVaultChallengeUnloadHang",
            "fixVaultChallengeControllerNpe",
            "fixDeadVaultLoginRescue",
            "preserveRefinedStorageCraftingTasks",
            "skipUnloadedRefinedStorageTicking",
            "sortQuarkModuleRegistration",
            "optimizeVaultGeneration",
            "optimizeVaultTemplateLoading",
            "optimizeVaultStreamingNbtLoad",
            "optimizeVaultRoomCachePrefetch",
            "optimizeVaultJigsawPrefetch",
            "optimizeVaultGeneratorPool",
            "optimizeVaultBedrockEmptyEntitySkip",
            "optimizeVaultUniformBedrockFill",
            "optimizeVaultSectionSlicing",
            "optimizeVaultSectionEviction",
            "optimizeVaultSectionPlacement",
            "optimizeVaultPartialBlockState",
            "optimizeVaultTileMapper",
            "vaultGenTimers",
            "fastCompatFirstUseCheck"
    );

    @Test
    void serverDispatcherRegistersOp4GatedTogglesForEveryServerSettingAndNeverClientNode() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        VHAcceleratorCommand.register(dispatcher, true);

        CommandNode<CommandSourceStack> vha = dispatcher.getRoot().getChild("vha");
        assertNotNull(vha, "/vha root must be registered");
        assertNull(vha.getChild("client"), "server dispatcher must not register /vha client");

        CommandNode<CommandSourceStack> server = vha.getChild("server");
        assertNotNull(server, "/vha server must be registered on server dispatcher");
        assertNotNull(server.getChild("list"), "/vha server list must be registered");

        for (String id : VHA_130_SERVER_SETTINGS) {
            CommandNode<CommandSourceStack> settingNode = server.getChild(id);
            assertNotNull(settingNode, "Missing /vha server " + id);
            assertNotNull(settingNode.getChild("on"), "Missing /vha server " + id + " on");
            assertNotNull(settingNode.getChild("off"), "Missing /vha server " + id + " off");
            assertNotNull(settingNode.getChild("status"), "Missing /vha server " + id + " status");
        }

        for (ServerSettingCatalog.Entry entry : ServerSettingCatalog.all()) {
            assertNotNull(server.getChild(entry.id()), "Missing /vha server " + entry.id());
        }
    }

    @Test
    void clientDispatcherRegistersFastIpPingAndClientTogglesWithoutShadowingServerNode() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        VHAcceleratorCommand.registerClient(
                dispatcher,
                null,
                null,
                null,
                null,
                null,
                ClientSettingsCommand.node()
        );

        CommandNode<CommandSourceStack> vha = dispatcher.getRoot().getChild("vha");
        assertNotNull(vha, "/vha root must be registered on client");
        assertNull(vha.getChild("server"), "client dispatcher must never shadow /vha server");
        assertNull(vha.getChild("recipes"), "client dispatcher must never shadow server-only /vha recipes dump");
        assertNull(vha.getChild("dump"), "client dispatcher must never shadow server-only /vha dump blockshape");

        CommandNode<CommandSourceStack> client = vha.getChild("client");
        assertNotNull(client, "/vha client must be registered on client dispatcher");
        assertNotNull(client.getChild("list"), "/vha client list must be registered");

        CommandNode<CommandSourceStack> fastIpPing = client.getChild("fastIpPing");
        assertNotNull(fastIpPing, "Missing /vha client fastIpPing");
        assertNotNull(fastIpPing.getChild("on"), "Missing /vha client fastIpPing on");
        assertNotNull(fastIpPing.getChild("off"), "Missing /vha client fastIpPing off");
        assertNotNull(fastIpPing.getChild("status"), "Missing /vha client fastIpPing status");

        assertEquals(86, ClientSettingsCommand.booleanClientSettings().size());
        CommandNode<CommandSourceStack> cacheMultipart = client.getChild("cacheMultipartSelectorPredicates");
        assertNotNull(cacheMultipart, "Missing /vha client cacheMultipartSelectorPredicates");
        assertNotNull(cacheMultipart.getChild("on"), "Missing /vha client cacheMultipartSelectorPredicates on");
        assertNotNull(cacheMultipart.getChild("off"), "Missing /vha client cacheMultipartSelectorPredicates off");
        assertNotNull(cacheMultipart.getChild("status"), "Missing /vha client cacheMultipartSelectorPredicates status");
    }

    @Test
    void serverSettingsCommandChecksExplicitOpLevel4Everywhere() throws Exception {
        ClassNode command;
        try (var input = SettingsCommandTogglesTest.class.getClassLoader()
                .getResourceAsStream("dev/hoyin1600p/vhaccelerator/config/ServerSettingsCommand.class")) {
            assertNotNull(input);
            command = new ClassNode();
            new ClassReader(input).accept(command, 0);
        }
        int op4Checks = 0;
        for (var method : command.methods) {
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call
                        && call.owner.equals("net/minecraft/commands/CommandSourceStack")
                        && call.name.equals("hasPermission")) {
                    assertEquals(Opcodes.ICONST_4, instruction.getPrevious().getOpcode(),
                            "Every permission check in ServerSettingsCommand must require OP level 4: " + method.name);
                    op4Checks++;
                }
            }
        }
        assertTrue(op4Checks >= 9, "Expected explicit OP level 4 checks on all nodes and executors, found " + op4Checks);
        assertFalse(ServerSettingCatalog.find("optimizations.guardTickingCrashExceptions") == null);
        assertTrue(ServerSettingCatalog.find("optimizations.guardTickingCrashExceptions").restartRequired(),
                "guardTickingCrashExceptions is boot-gated and must require a restart");
    }

    @Test
    void commandsDocCoversEveryClientAndServerToggleAndUtilityCommand() throws Exception {
        String doc = java.nio.file.Files.readString(java.nio.file.Path.of("docs/COMMANDS.md"));
        assertTrue(doc.contains("## 1. Client Commands"), "COMMANDS.md must contain Client branch");
        assertTrue(doc.contains("## 2. Server Commands"), "COMMANDS.md must contain Server branch");
        for (String util : List.of("/vha client list", "/vha server list", "/vha updates",
                "/vha reload_jei", "/vha backports", "/vha recipes dump", "/vha dump blockshape")) {
            assertTrue(doc.contains(util), "COMMANDS.md is missing " + util);
        }
        for (ServerSettingCatalog.Entry entry : ServerSettingCatalog.all()) {
            assertTrue(doc.contains("/vha server " + entry.id() + " "),
                    "COMMANDS.md is missing /vha server " + entry.id());
        }
        for (var setting : ClientSettingsCommand.booleanClientSettings()) {
            assertTrue(doc.contains("/vha client " + setting.id() + " "),
                    "COMMANDS.md is missing /vha client " + setting.id());
        }
    }
}
