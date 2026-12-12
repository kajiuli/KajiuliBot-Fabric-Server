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
import net.minecraft.server.MinecraftServer
import net.minecraft.server.command.CommandManager
import net.minecraft.server.command.CommandOutput
import net.minecraft.server.command.ServerCommandSource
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
            override fun cancel() {
                future.cancel(true)
            }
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

    /**
     * 执行命令用的 CommandSource：把回执和报错全部收进 buffer。
     *
     * 1.21.8 的 `executeWithPrefix` 没有返回值，所以成功与否只能看输出内容
     * （[FAILURE_PATTERNS] 命中即判失败），和 Spigot 端 ConsoleCapture 保持同一套判定。
     */
    internal fun captureSource(buffer: StringBuilder): ServerCommandSource {
        val srv = server ?: throw IllegalStateException("服务器尚未启动")
        val output = object : CommandOutput {
            override fun sendMessage(message: Text) {
                val line = message.string
                if (line.isNotBlank()) buffer.append(line).append('\n')
            }

            override fun shouldReceiveFeedback(): Boolean = true
            override fun shouldTrackOutput(): Boolean = true
            override fun shouldBroadcastConsoleToOps(): Boolean = false
        }
        return srv.commandSource.withOutput(output)
    }
}

private class FabricExecution(private val plugin: KajiuliFabric) : HExecution {
    private val buffer = StringBuilder()
    private var receipt: String = ""

    override fun getRawString(): String = receipt

    override fun execute(command: String): CompletableFuture<HExecution> {
        val future = CompletableFuture<HExecution>()
        val cleaned = command.removePrefix("/").trim()
        plugin.submit {
            try {
                buffer.setLength(0)
                val srv = plugin.server ?: throw IllegalStateException("服务器尚未启动")
                srv.commandManager.executeWithPrefix(plugin.captureSource(buffer), cleaned)

                val lines = buffer.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
                val failure = lines.firstOrNull { line ->
                    FAILURE_PATTERNS.any { it.containsMatchIn(line) }
                }
                receipt = if (failure != null) {
                    "执行失败：$failure（命令：/$cleaned）"
                } else {
                    val extra = lines.takeIf { it.isNotEmpty() }?.joinToString(" ")?.take(200)
                    if (extra.isNullOrBlank()) "执行成功：/$cleaned" else "执行成功：/$cleaned\n$extra"
                }
                future.complete(this)
            } catch (error: Throwable) {
                receipt = "执行失败：${error.message ?: error.javaClass.simpleName}（命令：/$cleaned）"
                future.complete(this)
            }
        }
        return future
    }

    private companion object {
        /** 命中即判失败的输出特征，覆盖原版英文与常见中文报错。 */
        val FAILURE_PATTERNS = listOf(
            Regex("unknown or incomplete command", RegexOption.IGNORE_CASE),
            Regex("unknown command", RegexOption.IGNORE_CASE),
            Regex("incorrect argument", RegexOption.IGNORE_CASE),
            Regex("player .* not found", RegexOption.IGNORE_CASE),
            Regex("no player was found", RegexOption.IGNORE_CASE),
            Regex("that player does not exist", RegexOption.IGNORE_CASE),
            Regex("usage:", RegexOption.IGNORE_CASE),
            Regex("you do not have permission", RegexOption.IGNORE_CASE),
            Regex("未知", RegexOption.IGNORE_CASE),
            Regex("不存在", RegexOption.IGNORE_CASE),
            Regex("不在线", RegexOption.IGNORE_CASE),
            Regex("无法", RegexOption.IGNORE_CASE),
            Regex("失败", RegexOption.IGNORE_CASE),
            Regex("参数", RegexOption.IGNORE_CASE),
            Regex("用法", RegexOption.IGNORE_CASE),
            Regex("没有权限", RegexOption.IGNORE_CASE)
        )
    }
}
