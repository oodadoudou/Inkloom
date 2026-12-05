package app.inkloom.ui

import android.os.Handler
import app.inkloom.engine.v5.surface.MaskTileSurface
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask

/**
 * The bucket's fill after pen lift, kept off the UI thread. The work is a chain of steps: drawing
 * the reference needs the UI thread and runs one step per turn of it, so input and frames keep
 * flowing; the flood and its mask run on [worker]. [publish] gets the mask (null: nothing better
 * than the sampled fill) back on the UI thread. [finishNow] completes the job at once, for anything
 * that must not overtake it: the next contact, a change of layer or tool, another raster edit.
 */
internal class BucketFillJob(
    first: Step,
    private val handler: Handler,
    private val worker: Executor,
    private val publish: (MaskTileSurface?) -> Unit,
) {
    sealed interface Step {
        /** UI-thread work (drawing the reference); returns what follows. */
        class Ui(val run: () -> Step) : Step
        /** Worker work (the flood); returns what follows. */
        class Work(val run: () -> Step) : Step
        class Done(val mask: MaskTileSurface?) : Step
    }

    private var next: Step = first
    private var running: FutureTask<Step>? = null
    /** A step running on the UI thread: anything it calls that would finish the job leaves it to the step. */
    private var stepping = false
    var finished = false
        private set

    /** Starts on the UI thread; the first step runs in a later turn, after the pen-lift frame. */
    fun start() { handler.post(::advance) }

    /** Runs everything left on the UI thread now, waiting for the worker if it is busy, and publishes. */
    fun finishNow() {
        if (finished || stepping) return
        stepping = true
        try { finishSteps() } finally { stepping = false }
    }

    private fun finishSteps() {
        running?.let { task ->
            running = null
            // Runs here if the worker has not started it; otherwise waits for the worker.
            task.run()
            next = result(task) ?: return complete(null)
        }
        while (!finished) next = when (val step = next) {
            is Step.Ui -> attempt(step.run) ?: return complete(null)
            is Step.Work -> attempt(step.run) ?: return complete(null)
            is Step.Done -> return complete(step.mask)
        }
    }

    private fun advance() {
        if (finished || running != null) return
        when (val step = next) {
            is Step.Ui -> {
                stepping = true
                val after = try { attempt(step.run) } finally { stepping = false }
                next = after ?: return complete(null)
                handler.post(::advance)
            }
            is Step.Work -> {
                val task = FutureTask(step.run)
                running = task
                worker.execute {
                    task.run()
                    handler.post {
                        if (running !== task) return@post
                        running = null
                        next = result(task) ?: return@post complete(null)
                        advance()
                    }
                }
            }
            is Step.Done -> complete(step.mask)
        }
    }

    private fun complete(mask: MaskTileSurface?) {
        if (finished) return
        finished = true
        publish(mask)
    }

    private fun attempt(run: () -> Step): Step? = try { run() } catch (failure: RuntimeException) {
        android.util.Log.e("InkloomCanvas", "The fill could not be worked out in page pixels; the sampled fill is kept", failure)
        null
    }

    private fun result(task: FutureTask<Step>): Step? = try { task.get() } catch (failure: java.util.concurrent.ExecutionException) {
        android.util.Log.e("InkloomCanvas", "The fill could not be worked out in page pixels; the sampled fill is kept", failure.cause)
        null
    }
}
