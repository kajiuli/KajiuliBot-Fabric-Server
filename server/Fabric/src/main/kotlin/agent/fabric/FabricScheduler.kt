package agent.fabric

import agent.tools.Cancelable
import net.minecraft.server.MinecraftServer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 基于服务端 tick 的调度器（Fabric 没有 Bukkit 那套 scheduler）。
 *
 * 所有任务都在服务端主线程执行；[submit] 等价于「下一 tick 执行」。
 */
class FabricScheduler {
    private class Task(
        var dueTick: Long,
        val period: Long,
        val runnable: Runnable
    ) {
        @Volatile
        var cancelled = false
    }

    private val tasks = CopyOnWriteArrayList<Task>()
    private var tick = 0L

    @Volatile
    private var server: MinecraftServer? = null

    fun attach(server: MinecraftServer) {
        this.server = server
    }

    /** 由 ServerTickEvents.END_SERVER_TICK 驱动。 */
    fun onTick() {
        tick++
        for (task in tasks) {
            if (task.cancelled) {
                tasks.remove(task)
                continue
            }
            if (task.dueTick > tick) continue
            if (task.period > 0) {
                task.dueTick = tick + task.period
            } else {
                tasks.remove(task)
            }
            try {
                task.runnable.run()
            } catch (error: Throwable) {
                System.err.println("[KajiuliBot] 调度任务异常: ${error.message}")
            }
        }
    }

    fun submit(task: Runnable): Cancelable = submitLater(0, task)

    fun submitLater(delayTicks: Long, task: Runnable): Cancelable {
        val entry = Task(tick + delayTicks.coerceAtLeast(0), 0, task)
        tasks.add(entry)
        return cancelable(entry)
    }

    fun submitTimer(delayTicks: Long, periodTicks: Long, task: Runnable): Cancelable {
        val entry = Task(tick + delayTicks.coerceAtLeast(0), periodTicks.coerceAtLeast(1), task)
        tasks.add(entry)
        return cancelable(entry)
    }

    /** 立即在本线程（调用方线程）之外的主线程执行；Fabric 里由 tick 驱动即可。 */
    fun runOnMainThread(task: Runnable) {
        val srv = server
        if (srv == null) submit(task) else srv.execute(task)
    }

    fun stop() {
        tasks.forEach { it.cancelled = true }
        tasks.clear()
    }

    private fun cancelable(entry: Task) = object : Cancelable {
        override fun cancel() {
            entry.cancelled = true
            tasks.remove(entry)
        }
    }
}