package io.github.mfreceiver.plainsip

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import java.io.File

/** Feed the SDK's PCM frames to the platform AAC-LC encoder without decoding or resampling. */
internal fun encodeAac(source: File, target: File) {
    val input = MediaExtractor()
    try {
        input.setDataSource(source.path)
        val pcm = input.getTrackFormat(0)
        check(pcm.getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_RAW)
        val rate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        input.selectTrack(0)
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,rate,channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE,24000 * channels)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            codec.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val mux = MediaMuxer(target.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                pump(input,codec,mux,rate,channels)
                mux.stop()
            } finally {
                mux.release()
            }
        } finally {
            codec.release()
        }
    } finally {
        input.release()
    }
    verifyAac(target)
}

internal fun verifyAac(target: File) {
    val checkFile = MediaExtractor()
    try {
        checkFile.setDataSource(target.path)
        check(checkFile.getTrackFormat(0).getString(MediaFormat.KEY_MIME) == MediaFormat.MIMETYPE_AUDIO_AAC)
        checkFile.selectTrack(0)
        check(checkFile.sampleSize > 0)
    } finally {
        checkFile.release()
    }
}

private fun pump(input: MediaExtractor, codec: MediaCodec, mux: MediaMuxer, rate: Int, channels: Int) {
    var track = -1
    val info = MediaCodec.BufferInfo()
    var eof = false
    var frames = 0L
    var lastProgress = SystemClock.elapsedRealtime()
    // Extractor packets can exceed a codec input buffer, especially at 8 kHz.
    val packet = java.nio.ByteBuffer.allocateDirect(65536).apply { limit(0) }
    while (true) {
        check(SystemClock.elapsedRealtime() - lastProgress < 15000)
        val i = if (eof) -1 else codec.dequeueInputBuffer(5000)
        if (i >= 0) {
            if (!packet.hasRemaining()) {
                packet.clear()
                val len = input.readSampleData(packet,0)
                eof = len < 0
                packet.position(0)
                packet.limit(len.coerceAtLeast(0))
                if (!eof) input.advance()
            }
            val buf = checkNotNull(codec.getInputBuffer(i))
            val count = minOf(buf.remaining(),packet.remaining())
            if (!eof) {
                check(count > 0 && count % (2 * channels) == 0)
                val end = packet.limit()
                packet.limit(packet.position()+count)
                buf.put(packet)
                packet.limit(end)
            }
            codec.queueInputBuffer(i,0,count,frames*1000000L/rate,if (eof) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
            frames += count / (2 * channels)
            lastProgress = SystemClock.elapsedRealtime()
        }
        val out = codec.dequeueOutputBuffer(info,if (i >= 0) 0 else 5000)
        if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
            track = mux.addTrack(codec.outputFormat)
            mux.start()
        } else if (out >= 0) {
            if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                mux.writeSampleData(track,checkNotNull(codec.getOutputBuffer(out)),info)
            }
            codec.releaseOutputBuffer(out,false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            lastProgress = SystemClock.elapsedRealtime()
        }
    }
    check(frames > 0 && track >= 0)
}
