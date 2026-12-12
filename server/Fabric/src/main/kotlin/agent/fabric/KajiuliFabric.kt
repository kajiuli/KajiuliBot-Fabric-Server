package agent.fabric

import agent.HuHoBot
import agent.QClient
import agent.adapter.config.YamlConfig
import agent.provider.*
import agent.tools.Cancelable
import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.api.DedicatedServerModInitializer
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.command.CommandSource
import net.minecraft.server.MinecraftServer
import net.minecraft.server.command.CommandManager
import net.minecraft.text.Text
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.function.Supplier

/**
 * Fabric / Quilt 服务端适配器。
 *
 * Quilt Loader 能直接加载 Fabric mod，因此这一个 jar 同时覆盖 Fabric 与 Quilt。
 * 与原版 Fabric 服务端一致，配置放在 `config/kajiulibot/config.yml`，数据目录同目录。
 */
class KajiuliFabric : DedicatedServerModInitializer, HuHoBot {

    lateinit var config: YamlConfig
        private set

    var server: MinecraftServer? = null
        private set

    private val scheduler = FabricScheduler()

    override fun onInitializeServer() {
        config = YamlConfig(File("config/kajiulibot", "config.yml"), 25565, ::log_warning)
        config.initialize { javaClass.classLoader.getResourceAsStream("config.yml") }

        ServerTickEvents.END_SERVER_TICK.register { scheduler.onTick() }
        ServerLifecycleEvents.SERVER_STARTING.register { srv ->
            server = srv
            scheduler.attach(srv)
        }
        ServerLifecycleEvents.SERVER_STARTED.register {
            initializeRuntime()
            log_info("KajiuliBot Fabric 已加载")
        }
        ServerLifecycleEvents.SERVER_STOPPING.register {
            scheduler.stop()
            shutdownRuntime()
        }

        ServerPlayConnectionEvents.JOIN.register { handler, _, _ ->
            QClient.broadcastPlayerJoin(handler.player.name.string)
        }
        ServerPlayConnectionEvents.DISCONNECT.register { handler, _ ->
            QClient.broadcastPlayerQuit(handler.player.name.string)
        }
        ServerMessageEvents.CHAT_MESSAGE.register { message, sender, _ ->
            QClient.broadcastGameMessage(sender.name.string, message.content.string)
        }

        CommandRegistrationCallback.EVENT.register { dispatcher, _, _ ->
            registerCommand(dispatcher)
        }
    }

    private fun registerCommand(dispatcher: CommandDispatcher<net.minecraft.server.command.ServerCommandSource>) {
        val root: LiteralArgumentBuilder<net.minecraft.server.command.ServerCommandSource> =
            CommandManager.literal("kajiuli")
                .requires { it.hasPermissionLevel(2) }
                .executes { ctx ->
                    ctx.source.sendFeedback({ Text.literal("/kajiuli reload - 重载配置文件") }, false)
                    ctx.source.sendFeedback({ Text.literal("/kajiuli info - 查看适配器信息") }, false)
                    1
                }
                .then(
                    CommandManager.literal("reload").executes { ctx ->
                        reloadPluginConfig()
                        ctx.source.sendFeedback({ Text.literal("已重载配置文件。") }, false)
                        1
                    }
                )
                .then(
                    CommandManager.literal("info").executes { ctx ->
                        ctx.source.sendFeedback({ Text.literal("平台: ${getPlatform()}") }, false)
                        ctx.source.sendFeedback({ Text.literal("版本: ${getPluginVersion()}") }, false)
                        1
                    }
                )
        dispatcher.register(root)
        dispatcher.register(CommandManager.literal("kb").requires { it.hasPermissionLevel(2) }
            .redirect(dispatcher.getRoot().getChild("kajiuli")))
    }

    // ── HuHoBot 平台原语 ──────────────────────────────────────────────────

    override fun reloadPluginConfig() {
        config.reload()
        reloadRuntimeConfig()
    }

    override fun createCommandExecutor(): HExecution = FabricExecution(this)

    override fun broadcastMessage(msg: String) {
        server?.playerManager?.broadcast(Text.literal(msg), false)
    }

    override fun broadcastMessage(msg: String, highlightedPlayers: List<String>) {
        broadcastMessage(msg)
    }

    override fun submit(task: Runnable): Cancelable = scheduler.submit(task)

    override fun submitLater(delay: Long, task: Runnable): Cancelable = scheduler.submitLater(delay, task)

    override fun submitTimer(delay: Long, period: Long, task: Runnable): Cancelable =
        scheduler.submitTimer(delay, period, task)

    override fun submitAsync(task: Runnable): Cancelable {
        val future = CompletableFuture.runAsync(task)
        return object : Cancelable {
            override fun cancel() = future.cancel(true)
        }
    }

    override fun getOnlineList(): List<String> =
        server?.playerManager?.playerList?.map { it.gameProfile.name } ?: emptyList()

    override fun getConfigFile(): File = config.file
    override fun getBotAppId(): String = config.botAppId()
    override fun getBotSecret(): String = config.botSecret()
    override fun getChatFormat(): ChatFormat = config.chatFormat()
    override fun getPlayerEventFormat(): PlayerEventFormat = config.playerEventFormat()
    override fun getMarkdownFiles(): Map<String, String> = config.markdownFiles()
    override fun getMotd(): Motd = config.motd()
    override fun getWhiteList(): WhiteList = config.whiteList()
    override fun getFilterRegexList(): List<String> = config.filterRegexList()
    override fun getAdminMode(): AdminMode = config.adminMode()
    override fun getAdminList(): List<String> = config.adminOpenIds()
    override fun getGroupOpenIdList(): List<String> = config.groupOpenIds()
    override fun shouldSuppressQqBotConsoleOutput(): Boolean = config.suppressQqBotConsoleOutput()
    override fun getFullAmount(): Boolean = config.fullForwardingByDefault()
    override fun getCommandList(): Map<String, Boolean> = config.commandSwitches()
    override fun getAuditBaseUrl(): String? = config.auditBaseUrl()
    override fun getAuditApiKey(): String? = config.auditApiKey()
    override fun getAuditModel(): String? = config.auditModel()
    override fun getCustomCommands(): List<CustomCommandDetail> = config.customCommands()
    override fun getBotName(): String = config.botName()
    override fun getServerName(): String = config.serverName()
    override fun getPlatform(): String = "Fabric"

    override fun getPluginVersion(): String =
        FabricLoader.getInstance().getModContainer("kajiulibot")
            .map { it.metadata.version.friendlyString }
            .orElse("unknown")

    override fun log_info(msg: String) = println("[KajiuliBot] $msg")
    override fun log_warning(msg: String) = println("[KajiuliBot] [警告] $msg")
    override fun log_error(msg: String) = System.err.println("[KajiuliBot] [错误] $msg")

    /** 服务端侧执行命令时用的静默 CommandSource：把回执/错误全部收进 buffer。 */
    internal fun captureSource(buffer: StringBuilder): CommandSource {
        val srv = server ?: throw IllegalStateException("服务器尚未启动")
        return object : CommandSource {
            override fun sendFeedback(feedback: Supplier<Text>) {
                val line = feedback.get().string
                if (line.isNotBlank()) buffer.append(line).append('\n')
            }

            override fun sendError(error: Supplier<Text>) {
                val line = error.get().string
                if (line.isNotBlank()) buffer.append("[ERROR] ").append(line).append('\n')
            }

            override fun getServer(): MinecraftServer = srv
            override fun shouldBroadcastConsoleToOps(): Boolean = false
        }
    }
}

private class FabricExecution(private val plugin: KajiuliFabric) : HExecution {
    private val buffer = StringBuilder()

    override fun getRawString(): String = buffer.toString()

    override fun execute(command: String): CompletableFuture<HExecution> {
        val future = CompletableFuture<HExecution>()
        plugin.submit {
            try {
                buffer.setLength(0)
                val srv = plugin.server ?: throw IllegalStateException("服务器尚未启动")
                val ok = srv.commandManager.executeWithPrefix(
                    plugin.captureSource(buffer),
                    command.removePrefix("/")
                )
                if (!ok && buffer.isEmpty()) buffer.append("命令未被执行（不存在或没有权限）")
                future.complete(this)
            } catch (error: Throwable) {
                future.completeExceptionally(error)
            }
        }
        return future
    }
}