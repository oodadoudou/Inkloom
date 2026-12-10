package app.inkloom.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import app.inkloom.color.MixingBoard
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.Executors

/** Where a mixing board keeps its pixels. Both calls run on the session's writer thread. */
internal interface MixingBoardStore {
    /** The saved pixels, or null when nothing was saved; throws when they could not be read. */
    fun load(width: Int, height: Int): IntArray?
    fun save(width: Int, height: Int, pixels: IntArray)
}

/** The app-wide mixing board's file. */
internal class FileMixingBoardStore(context: Context) : MixingBoardStore {
    private val storage = AtomicFile(File(context.filesDir, "color-mixing-board.bin"))
    override fun load(width: Int, height: Int): IntArray? =
        if (!storage.baseFile.exists()) null else DataInputStream(storage.openRead()).use { stream ->
            require(stream.readInt() == MAGIC)
            require(stream.readInt() == width && stream.readInt() == height)
            IntArray(width * height) { stream.readInt() }
        }
    override fun save(width: Int, height: Int, pixels: IntArray) {
        val output = storage.startWrite()
        try {
            val stream = DataOutputStream(java.io.BufferedOutputStream(output))
            stream.writeInt(MAGIC); stream.writeInt(width); stream.writeInt(height)
            pixels.forEach(stream::writeInt); stream.flush(); storage.finishWrite(output)
        } catch (error: Exception) { storage.failWrite(output); throw error }
    }
    private companion object { const val MAGIC = 0x494d5831 }
}

/** Main-thread model and a single coalescing writer, independent of palette View lifetimes. */
internal class ColorMixingSession(private val storage: MixingBoardStore, val board: MixingBoard = MixingBoard()) {
    constructor(context: Context) : this(FileMixingBoardStore(context))

    var zoom = 1f
    // Document-space offset keeps the same board location centered when the palette changes size.
    var panX = 0f
    var panY = 0f
    var ready = false
        private set
    var storageFailed = false
        private set
    private var owner: Any? = null
    private val observers = mutableSetOf<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    private val saveLock = Any()
    private var pendingSave: IntArray? = null
    private var saveQueued = false
    private var closed = false

    init {
        IO.execute {
            val restored = runCatching { storage.load(board.width, board.height) }
            main.post {
                if (closed) return@post
                restored.getOrNull()?.let(board::restore)
                ready = true
                storageFailed = restored.isFailure
                publish()
            }
        }
    }

    fun observe(observer: () -> Unit) { observers.add(observer); observer() }
    fun removeObserver(observer: () -> Unit) { observers.remove(observer) }
    fun publish() { observers.toList().forEach { it() } }
    fun owns(candidate: Any) = owner === candidate
    fun claim(candidate: Any) {
        board.cancel()
        owner = candidate
        publish()
    }
    fun cancel(candidate: Any) {
        if (!owns(candidate)) return
        owner = null
        board.cancel()
        publish()
    }
    fun finish(candidate: Any) {
        if (!owns(candidate)) return
        owner = null
        if (board.finish()) save()
        publish()
    }
    fun undo() = edit { board.undo() }
    fun redo() = edit { board.redo() }
    fun clear() = edit { board.clear() }
    fun close() {
        closed = true; owner = null
        board.close(); observers.clear()
    }
    private inline fun edit(operation: () -> Boolean) {
        if (!ready) return
        owner = null
        if (operation()) save()
        publish()
    }
    private fun save() {
        synchronized(saveLock) {
            pendingSave = board.snapshot()
            if (saveQueued) return
            saveQueued = true
        }
        IO.execute {
            while (true) {
                val pixels = synchronized(saveLock) {
                    pendingSave.also { pendingSave = null; if (it == null) saveQueued = false }
                } ?: break
                val result = runCatching { storage.save(board.width, board.height, pixels) }
                if (result.isFailure) main.post { storageFailed = true; publish() }
            }
        }
    }
    companion object {
        private val IO = Executors.newSingleThreadExecutor { work -> Thread(work, "Inkloom-mixing-store").apply { isDaemon = true } }
    }
}
