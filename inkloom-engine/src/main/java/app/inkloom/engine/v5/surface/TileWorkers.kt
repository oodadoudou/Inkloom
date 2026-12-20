package app.inkloom.engine.v5.surface

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Shares the tiles of one step between the calling thread and up to three more, one core staying free. */
object TileWorkers {
    private val helperCount = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(1, 3)
    private val helpers = ThreadPoolExecutor(helperCount, helperCount, 30, TimeUnit.SECONDS, LinkedBlockingQueue()) { work ->
        Thread(work, "Inkloom-tiles").apply { priority = Thread.NORM_PRIORITY + 1; isDaemon = true }
    }.apply { allowCoreThreadTimeOut(true) }

    /** Runs [work] once for each of [items] and returns when all are done; [together] off keeps it on this thread, in order. */
    fun <T> forEach(items: List<T>, together: Boolean, work: (T) -> Unit) {
        if (!together || items.size < 2) return items.forEach(work)
        val next = AtomicInteger()
        val failure = AtomicReference<Throwable>()
        fun drain() {
            while (failure.get() == null) {
                val index = next.getAndIncrement()
                if (index >= items.size) return
                try { work(items[index]) } catch (problem: Throwable) { failure.compareAndSet(null, problem) }
            }
        }
        val others = minOf(helperCount, items.size - 1)
        val done = CountDownLatch(others)
        repeat(others) { helpers.execute { try { drain() } finally { done.countDown() } } }
        drain()
        // Never leave while another thread still writes to a tile.
        var interrupted = false
        while (true) try { done.await(); break } catch (_: InterruptedException) { interrupted = true }
        if (interrupted) Thread.currentThread().interrupt()
        failure.get()?.let { throw it }
    }
}
