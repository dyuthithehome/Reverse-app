package com.example.voicereverser

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where recordings live + which one is "current" on the home screen. */
object Storage {
    private fun dir(ctx: Context) = File(ctx.filesDir, "recordings").apply { mkdirs() }

    fun newFile(ctx: Context): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(dir(ctx), "rec_$stamp.wav")
    }

    fun list(ctx: Context): List<File> =
        (dir(ctx).listFiles { f -> f.extension == "wav" } ?: emptyArray())
            .sortedByDescending { it.lastModified() }

    fun setSelected(ctx: Context, f: File) =
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit()
            .putString("selected", f.name).apply()

    /** The selected recording, or the newest one if nothing is selected. */
    fun current(ctx: Context): File? {
        val name = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).getString("selected", null)
        val sel = name?.let { File(dir(ctx), it) }
        return if (sel != null && sel.exists()) sel else list(ctx).firstOrNull()
    }
}

/** Minimal 16-bit mono PCM WAV helpers. */
object Wav {
    const val RATE = 44100

    fun header(dataLen: Int, rate: Int = RATE): ByteArray {
        val b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + dataLen)
        b.put("WAVE".toByteArray()); b.put("fmt ".toByteArray())
        b.putInt(16); b.putShort(1); b.putShort(1)
        b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(dataLen)
        return b.array()
    }

    fun read(f: File): Pair<ShortArray, Int> {
        val bytes = f.readBytes()
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val rate = if (bytes.size >= 44) bb.getInt(24) else RATE
        val n = ((bytes.size - 44) / 2).coerceAtLeast(0)
        val out = ShortArray(n)
        bb.position(44)
        bb.asShortBuffer().get(out)
        return out to rate
    }

    fun durationSec(f: File): Double = ((f.length() - 44).coerceAtLeast(0) / 2.0) / RATE
}

class Recorder(private val file: File) {
    @Volatile private var running = false
    private var thread: Thread? = null
    private var rec: AudioRecord? = null
    private var raf: RandomAccessFile? = null
    private var written = 0

    @SuppressLint("MissingPermission")
    fun start() {
        val minBuf = AudioRecord.getMinBufferSize(
            Wav.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val r = AudioRecord(
            MediaRecorder.AudioSource.MIC, Wav.RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2
        )
        rec = r
        raf = RandomAccessFile(file, "rw").also { it.write(Wav.header(0)) }
        running = true
        r.startRecording()
        thread = Thread {
            val buf = ShortArray(4096)
            while (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) {
                    val bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                    bb.asShortBuffer().put(buf, 0, n)
                    raf?.write(bb.array())
                    written += n * 2
                }
            }
        }.also { it.start() }
    }

    fun stop() {
        running = false
        thread?.join()
        rec?.apply { stop(); release() }
        raf?.apply {
            seek(0); write(Wav.header(written)); close()
        }
    }
}

object Player {
    @Volatile private var gen = 0

    fun stop() { gen++ }

    fun play(file: File, reverse: Boolean, onDone: () -> Unit) {
        stop()
        val myGen = gen
        Thread {
            val (data, rate) = Wav.read(file)
            if (reverse) data.reverse()
            val minBuf = AudioTrack.getMinBufferSize(
                rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            track.play()
            var i = 0
            while (i < data.size && myGen == gen) {
                val w = track.write(data, i, minOf(4096, data.size - i))
                if (w <= 0) break
                i += w
            }
            // let buffered audio finish unless we were stopped
            while (myGen == gen && track.playbackHeadPosition < data.size) Thread.sleep(20)
            track.pause(); track.flush(); track.release()
            if (myGen == gen) onDone()
        }.start()
    }
}
