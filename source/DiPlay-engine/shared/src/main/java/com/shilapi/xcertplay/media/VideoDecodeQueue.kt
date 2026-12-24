package com.shilapi.xcertplay.media

import android.view.Surface
import com.shilapi.xcertplay.airplay.VideoCodec
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

internal sealed interface VideoJob {
    data class Config(val codec: VideoCodec, val codecData: ByteArray) : VideoJob
    data class Frame(
        val nalus: ByteArray,
        val receivedNs: Long = System.nanoTime(),
        /** The iPhone's frame time and when the frame arrived (System.nanoTime), 0 when unknown. */
        val senderNanos: Long = 0L,
        val arrivalNanos: Long = 0L,
    ) : VideoJob
    data class SurfaceChanged(val surface: Surface?) : VideoJob
    /** Stop rendering to a surface that is going away; completes [request] once the codec has let go. */
    data class DetachSurface(val request: SurfaceDetachRequest) : VideoJob
    /** Ask the iPhone for a keyframe, so a surface that just came back gets a picture without waiting for motion. */
    data object RefreshPicture : VideoJob
    data object Resync : VideoJob
}

/** Do not resume dependent pictures after losing a reference frame. */
internal class VideoReferenceChain {
    var needsKeyFrame = true
        private set
    fun reset() { needsKeyFrame = true }
    fun accepts(bytes: ByteArray, codec: VideoCodec): Boolean =
        !needsKeyFrame || MediaCodecSupport.isRandomAccess(bytes, codec)
    fun onQueued() { needsKeyFrame = false }
}

/**
 * Single-worker display only. Poll the interruptible job queue, never block in the codec:
 * new input, surface changes and shutdown can still wake us immediately. Split the first
 * 5 ms into 2 + 3 ms for one early look. A delayed final frame keeps the normal cadence.
 */
internal class VideoOutputPoll {
    private var pending = 0
    private var earlyChecks = 0

    fun submitted() {
        pending++
        earlyChecks = 2
    }

    fun output() {
        if (pending > 0) pending--
    }

    fun reset() {
        pending = 0
        earlyChecks = 0
    }

    fun nextWaitMillis(): Long {
        if (pending == 0) return 40L
        if (earlyChecks == 0) return 5L
        earlyChecks--
        return if (earlyChecks == 1) 2L else 3L
    }
}

/** Limit latency and memory without ever dropping a reference frame silently. */
internal class VideoDecodeQueue(
    // Recovery observes sustained backlog; short delayed bursts keep their reference chain.
    private val maxFrames: Int = 60,
    private val maxBytes: Int = 8 * 1024 * 1024,
) {
    private val jobs = LinkedBlockingQueue<VideoJob>()

    data class Backlog(val pendingFrames: Int, val newestPendingReceivedNs: Long?)
    private val emptyBacklog = Backlog(0, null)

    /** Called by the sole consumer after taking its current frame. Control jobs end this chain. */
    @Synchronized fun backlogAfterCurrent(): Backlog {
        if (jobs.isEmpty()) return emptyBacklog
        var frames = 0
        var newest = Long.MIN_VALUE
        for (job in jobs) {
            if (job !is VideoJob.Frame) break
            frames++
            newest = maxOf(newest, job.receivedNs)
        }
        return if (frames == 0) emptyBacklog else Backlog(frames, newest)
    }

    @Synchronized fun offer(job: VideoJob) {
        if (job is VideoJob.Frame) {
            // Keep controls in order without copying the queued frames on every packet.
            var frames = 0
            var bytes = job.nalus.size.toLong()
            if (!jobs.isEmpty()) for (queued in jobs) {
                if (queued !is VideoJob.Frame) continue
                frames++
                bytes += queued.nalus.size
                if (frames >= maxFrames || bytes > maxBytes) break
            }
            if (frames >= maxFrames || bytes > maxBytes) {
                discardFrames()
                jobs.offer(VideoJob.Resync)
            }
            // A single oversized frame is also a lost reference chain.
            if (job.nalus.size > maxBytes) return
        }
        jobs.offer(job)
    }

    /** Drop only the invalidated chain; the next config/surface owns later frames. */
    @Synchronized fun discardCurrentChain() {
        val iterator = jobs.iterator()
        while (iterator.hasNext()) {
            when (iterator.next()) {
                is VideoJob.Frame, VideoJob.Resync -> iterator.remove()
                else -> return
            }
        }
    }

    @Synchronized fun discardFrames() {
        jobs.removeIf { it is VideoJob.Frame || it is VideoJob.Resync }
    }

    fun poll(timeoutMillis: Long): VideoJob? = jobs.poll(timeoutMillis, TimeUnit.MILLISECONDS)

    /** Removes and returns every queued job, for a worker that is shutting down. */
    @Synchronized fun drain(): List<VideoJob> = ArrayList<VideoJob>().also { jobs.drainTo(it) }
}

/** Drain output while waiting for input: full output buffers can otherwise starve input forever. Video and audio decoders share it. */
internal object DecoderInputPump {
    fun acquire(
        running: () -> Boolean,
        drain: () -> Unit,
        dequeue: () -> Int,
        nanoTime: () -> Long = System::nanoTime,
        timeoutNs: Long = TimeUnit.MILLISECONDS.toNanos(500),
    ): Int {
        val start = nanoTime()
        while (running()) {
            drain()
            val index = dequeue()
            if (index >= 0) return index
            if (nanoTime() - start >= timeoutNs) break
        }
        return -1
    }
}
