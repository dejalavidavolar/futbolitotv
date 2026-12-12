package com.example.streaming

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

/**
 * Pure-Kotlin RTMP 1.0 / RTMPS publisher compatible with YouTube Live ingest servers.
 * Uses chunk size 4096 and hardware-encoded H.264 (AVC) + AAC payloads for low CPU overhead.
 */
class RtmpPublisher {

    companion object {
        private const val RTMP_VERSION: Byte = 3
        private const val HANDSHAKE_SIZE = 1536
        private const val OUT_CHUNK_SIZE = 4096
        private const val SOCKET_TIMEOUT_MS = 10_000

        private const val MSG_SET_CHUNK_SIZE = 1
        private const val MSG_ACK = 3
        private const val MSG_USER_CONTROL = 4
        private const val MSG_WINDOW_ACK_SIZE = 5
        private const val MSG_SET_PEER_BANDWIDTH = 6
        private const val MSG_AUDIO = 8
        private const val MSG_VIDEO = 9
        private const val MSG_DATA_AMF0 = 18
        private const val MSG_COMMAND_AMF0 = 20

        private const val USER_CTRL_PING_REQUEST = 6
        private const val USER_CTRL_PING_RESPONSE = 7

        private const val CSID_PROTOCOL = 2
        private const val CSID_COMMAND = 3
        private const val CSID_AUDIO = 4
        private const val CSID_VIDEO = 6
    }

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: BufferedOutputStream? = null
    private val connected = AtomicBoolean(false)
    private val sendLock = Any()
    private val bytesSentWindow = AtomicLong(0L)

    // Reusable direct-access buffer guarded by sendLock to eliminate per-frame GC allocations at 30/60fps
    private class ReusableByteBuffer(initialCapacity: Int) : ByteArrayOutputStream(initialCapacity) {
        fun rawBuffer(): ByteArray = buf
        fun length(): Int = count
    }

    private val videoScratch = ReusableByteBuffer(64 * 1024)
    private val audioScratch = ReusableByteBuffer(4 * 1024)

    private var inChunkSize = 128
    private var outChunkSize = 128
    private var publishStreamId = 1
    @Volatile private var controlReaderThread: Thread? = null
    @Volatile var onServerDisconnect: ((String) -> Unit)? = null

    val isConnected: Boolean
        get() = connected.get()

    fun consumeBytesSent(): Long = bytesSentWindow.getAndSet(0L)

    @Throws(IOException::class)
    fun connect(
        fullUrl: String,
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateBps: Int,
        audioBitrateBps: Int,
        streamTitle: String = "",
    ) {
        disconnect()
        val parsed = parseRtmpUrl(fullUrl)

        val sock = if (parsed.isTls) {
            SSLSocketFactory.getDefault().createSocket().apply {
                connect(InetSocketAddress(parsed.host, parsed.port), SOCKET_TIMEOUT_MS)
            }
        } else {
            Socket().apply {
                connect(InetSocketAddress(parsed.host, parsed.port), SOCKET_TIMEOUT_MS)
            }
        }
        sock.tcpNoDelay = true
        sock.keepAlive = true
        sock.soTimeout = SOCKET_TIMEOUT_MS
        sock.sendBufferSize = 256 * 1024

        socket = sock
        input = DataInputStream(BufferedInputStream(sock.getInputStream(), 16 * 1024))
        output = BufferedOutputStream(sock.getOutputStream(), 32 * 1024)

        performHandshake()
        sendSetChunkSize(OUT_CHUNK_SIZE)
        outChunkSize = OUT_CHUNK_SIZE

        sendConnect(parsed.app, parsed.tcUrl)
        drainServerResponses(maxReads = 8, expectedCommand = "_result")

        sendCommand("releaseStream", 2.0, null, parsed.streamKey)
        sendCommand("FCPublish", 3.0, null, parsed.streamKey)
        sendCommand("createStream", 4.0, null)
        drainServerResponses(maxReads = 6, expectedCommand = "_result")

        sendPublish(parsed.streamKey)
        drainServerResponses(maxReads = 6, expectedCommand = "onStatus")

        sendMetaData(width, height, fps, videoBitrateBps, audioBitrateBps, streamTitle)
        connected.set(true)
        // Clear handshake read timeout and launch background server-control reader (handles PingRequest/Ack)
        runCatching { sock.soTimeout = 0 }
        startControlReaderLoop(sock)
    }

    fun sendAvcSequenceHeader(sps: ByteArray, pps: ByteArray) {
        if (!connected.get()) return
        val avcc = buildAvcDecoderConfig(sps, pps)
        val payload = ByteArray(5 + avcc.size)
        payload[0] = 0x17 // keyframe (1) + AVC (7)
        payload[1] = 0x00 // AVC sequence header
        payload[2] = 0x00
        payload[3] = 0x00
        payload[4] = 0x00
        System.arraycopy(avcc, 0, payload, 5, avcc.size)
        writeChunk(CSID_VIDEO, 0, MSG_VIDEO, publishStreamId, payload)
    }

    fun sendVideoFrame(annexBData: ByteArray, timestampMs: Int, isKeyFrame: Boolean) {
        if (!connected.get() || annexBData.isEmpty()) return
        synchronized(sendLock) {
            videoScratch.reset()
            videoScratch.write(if (isKeyFrame) 0x17 else 0x27)
            videoScratch.write(0x01) // AVC NALU
            videoScratch.write(0x00)
            videoScratch.write(0x00)
            videoScratch.write(0x00)
            val wroteNalus = writeAnnexBAsAvcc(annexBData, videoScratch)
            if (!wroteNalus) return
            writeChunkLocked(
                csid = CSID_VIDEO,
                timestampMs = timestampMs.coerceAtLeast(0),
                msgType = MSG_VIDEO,
                msgStreamId = publishStreamId,
                data = videoScratch.rawBuffer(),
                length = videoScratch.length(),
            )
        }
    }

    fun sendAacSequenceHeader(audioSpecificConfig: ByteArray) {
        if (!connected.get()) return
        val payload = ByteArray(2 + audioSpecificConfig.size)
        payload[0] = 0xAF.toByte() // AAC, 44kHz, 16-bit, stereo
        payload[1] = 0x00 // AAC sequence header
        System.arraycopy(audioSpecificConfig, 0, payload, 2, audioSpecificConfig.size)
        writeChunk(CSID_AUDIO, 0, MSG_AUDIO, publishStreamId, payload)
    }

    fun sendAudioFrame(rawAac: ByteArray, timestampMs: Int) {
        if (!connected.get() || rawAac.isEmpty()) return
        synchronized(sendLock) {
            audioScratch.reset()
            audioScratch.write(0xAF)
            audioScratch.write(0x01) // Raw AAC frame
            audioScratch.write(rawAac, 0, rawAac.size)
            // Coalesce audio writes into the BufferedOutputStream so they flush with the next video frame (~16-33ms),
            // cutting TCP syscalls & cellular radio wakeups in half while maintaining low live latency.
            writeChunkLocked(
                csid = CSID_AUDIO,
                timestampMs = timestampMs.coerceAtLeast(0),
                msgType = MSG_AUDIO,
                msgStreamId = publishStreamId,
                data = audioScratch.rawBuffer(),
                length = audioScratch.length(),
                flush = false,
            )
        }
    }

    fun flush() {
        if (!connected.get()) return
        synchronized(sendLock) {
            output?.flush()
        }
    }

    fun disconnect() {
        connected.set(false)
        controlReaderThread?.interrupt()
        controlReaderThread = null
        synchronized(sendLock) {
            runCatching { output?.flush() }
            runCatching { socket?.close() }
            socket = null
            input = null
            output = null
            inChunkSize = 128
            outChunkSize = 128
        }
    }

    /**
     * Lightweight background reader that consumes YouTube RTMP server control messages during long
     * broadcasts (responding to PingRequest with PingResponse, honoring SetChunkSize, and immediately
     * detecting server-side disconnects instead of waiting for TCP write buffers to stall).
     */
    private fun startControlReaderLoop(activeSocket: Socket) {
        val inp = input ?: return
        val thread = Thread({
            val lastMessageLen = mutableMapOf<Int, Int>()
            val lastMessageType = mutableMapOf<Int, Int>()
            try {
                while (connected.get() && socket === activeSocket && !Thread.currentThread().isInterrupted) {
                    val basicHeader = inp.readUnsignedByte()
                    val fmt = (basicHeader ushr 6) and 0x03
                    var csid = basicHeader and 0x3F
                    if (csid == 0) csid = inp.readUnsignedByte() + 64
                    else if (csid == 1) csid = inp.readUnsignedByte() + inp.readUnsignedByte() * 256 + 64

                    var msgLen = lastMessageLen[csid] ?: 0
                    var msgType = lastMessageType[csid] ?: 0
                    var timestamp = 0

                    when (fmt) {
                        0 -> {
                            timestamp = readUint24(inp)
                            msgLen = readUint24(inp)
                            msgType = inp.readUnsignedByte()
                            inp.readInt()
                        }
                        1 -> {
                            timestamp = readUint24(inp)
                            msgLen = readUint24(inp)
                            msgType = inp.readUnsignedByte()
                        }
                        2 -> timestamp = readUint24(inp)
                        3 -> Unit
                    }
                    if (timestamp == 0xFFFFFF) {
                        inp.readInt()
                    }
                    lastMessageLen[csid] = msgLen
                    lastMessageType[csid] = msgType

                    if (msgLen <= 0 || msgLen > 65536) continue
                    val payload = ByteArray(msgLen)
                    var offset = 0
                    while (offset < msgLen) {
                        if (offset > 0) {
                            val cont = inp.readUnsignedByte()
                            val contCsid = cont and 0x3F
                            if (contCsid == 0) inp.readUnsignedByte()
                            else if (contCsid == 1) {
                                inp.readUnsignedByte()
                                inp.readUnsignedByte()
                            }
                        }
                        val toRead = minOf(inChunkSize, msgLen - offset)
                        inp.readFully(payload, offset, toRead)
                        offset += toRead
                    }

                    when (msgType) {
                        MSG_SET_CHUNK_SIZE -> {
                            if (payload.size >= 4) {
                                inChunkSize = (ByteBuffer.wrap(payload).int and 0x7FFFFFFF).coerceAtLeast(128)
                            }
                        }
                        MSG_WINDOW_ACK_SIZE -> {
                            runCatching { writeChunk(CSID_PROTOCOL, 0, MSG_WINDOW_ACK_SIZE, 0, payload) }
                        }
                        MSG_USER_CONTROL -> {
                            if (payload.size >= 6) {
                                val eventType = ((payload[0].toInt() and 0xFF) shl 8) or (payload[1].toInt() and 0xFF)
                                if (eventType == USER_CTRL_PING_REQUEST) {
                                    val pong = payload.copyOf()
                                    pong[0] = ((USER_CTRL_PING_RESPONSE ushr 8) and 0xFF).toByte()
                                    pong[1] = (USER_CTRL_PING_RESPONSE and 0xFF).toByte()
                                    runCatching { writeChunk(CSID_PROTOCOL, 0, MSG_USER_CONTROL, 0, pong) }
                                }
                            }
                        }
                        MSG_COMMAND_AMF0 -> {
                            val text = String(payload, Charsets.ISO_8859_1)
                            if (text.contains("NetStream.Publish.BadName") || text.contains("NetConnection.Connect.Closed")) {
                                if (connected.compareAndSet(true, false)) {
                                    onServerDisconnect?.invoke("El servidor RTMP cerró la sesión")
                                }
                                break
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                if (connected.compareAndSet(true, false) && socket === activeSocket) {
                    onServerDisconnect?.invoke("Conexión RTMP interrumpida")
                }
            }
        }, "SuenosRtmpReader").apply {
            isDaemon = true
            start()
        }
        controlReaderThread = thread
    }

    private fun performHandshake() {
        val out = output ?: throw IOException("Stream cerrado")
        val inp = input ?: throw IOException("Stream cerrado")

        val c1 = ByteArray(HANDSHAKE_SIZE)
        Random.nextBytes(c1)
        // Zero timestamp & version fields
        for (i in 0 until 8) c1[i] = 0

        out.write(RTMP_VERSION.toInt())
        out.write(c1)
        out.flush()

        val s0 = inp.readByte()
        if (s0 != RTMP_VERSION) {
            throw IOException("Versión RTMP no soportada por el servidor ($s0)")
        }
        val s1 = ByteArray(HANDSHAKE_SIZE)
        val s2 = ByteArray(HANDSHAKE_SIZE)
        inp.readFully(s1)
        inp.readFully(s2)

        // Echo S1 back as C2
        out.write(s1)
        out.flush()
    }

    private fun sendSetChunkSize(size: Int) {
        val buf = ByteBuffer.allocate(4).putInt(size and 0x7FFFFFFF).array()
        writeChunk(CSID_PROTOCOL, 0, MSG_SET_CHUNK_SIZE, 0, buf)
    }

    private fun sendConnect(app: String, tcUrl: String) {
        val baos = ByteArrayOutputStream()
        writeAmfString(baos, "connect")
        writeAmfNumber(baos, 1.0)
        writeAmfObject(
            baos,
            mapOf(
                "app" to app,
                "type" to "nonprivate",
                "flashVer" to "FMLE/3.0 (compatible; SuenosTV/1.0)",
                "tcUrl" to tcUrl,
                "fpad" to false,
                "capabilities" to 15.0,
                "audioCodecs" to 0x0400.toDouble(),
                "videoCodecs" to 0x0080.toDouble(),
                "videoFunction" to 1.0,
            ),
        )
        writeChunk(CSID_COMMAND, 0, MSG_COMMAND_AMF0, 0, baos.toByteArray())
    }

    private fun sendCommand(name: String, txId: Double, cmdObj: Map<String, Any>?, arg: String? = null) {
        val baos = ByteArrayOutputStream()
        writeAmfString(baos, name)
        writeAmfNumber(baos, txId)
        if (cmdObj == null) {
            baos.write(0x05) // AMF0 Null
        } else {
            writeAmfObject(baos, cmdObj)
        }
        if (arg != null) {
            writeAmfString(baos, arg)
        }
        writeChunk(CSID_COMMAND, 0, MSG_COMMAND_AMF0, 0, baos.toByteArray())
    }

    private fun sendPublish(streamKey: String) {
        val baos = ByteArrayOutputStream()
        writeAmfString(baos, "publish")
        writeAmfNumber(baos, 5.0)
        baos.write(0x05) // Null
        writeAmfString(baos, streamKey)
        writeAmfString(baos, "live")
        writeChunk(CSID_COMMAND, 0, MSG_COMMAND_AMF0, publishStreamId, baos.toByteArray())
    }

    private fun sendMetaData(
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateBps: Int,
        audioBitrateBps: Int,
        streamTitle: String,
    ) {
        val baos = ByteArrayOutputStream()
        writeAmfString(baos, "@setDataFrame")
        writeAmfString(baos, "onMetaData")
        val meta = linkedMapOf<String, Any>(
            "duration" to 0.0,
            "width" to width.toDouble(),
            "height" to height.toDouble(),
            "videodatarate" to (videoBitrateBps / 1000.0),
            "framerate" to fps.toDouble(),
            "videocodecid" to 7.0,
            "audiodatarate" to (audioBitrateBps / 1000.0),
            "audiosamplerate" to 44100.0,
            "audiosamplesize" to 16.0,
            "stereo" to false,
            "audiocodecid" to 10.0,
            "encoder" to "SuenosTV Android Hardware Encoder",
        )
        if (streamTitle.isNotBlank()) {
            meta["title"] = streamTitle
            meta["description"] = streamTitle
        }
        writeAmfEcmaArray(baos, meta)
        writeChunk(CSID_COMMAND, 0, MSG_DATA_AMF0, publishStreamId, baos.toByteArray())
    }

    private fun drainServerResponses(maxReads: Int, expectedCommand: String) {
        val inp = input ?: return
        val lastMessageLen = mutableMapOf<Int, Int>()
        val lastMessageType = mutableMapOf<Int, Int>()

        for (i in 0 until maxReads) {
            val basicHeader = inp.readUnsignedByte()
            val fmt = (basicHeader ushr 6) and 0x03
            var csid = basicHeader and 0x3F
            if (csid == 0) csid = inp.readUnsignedByte() + 64
            else if (csid == 1) csid = inp.readUnsignedByte() + inp.readUnsignedByte() * 256 + 64

            var msgLen = lastMessageLen[csid] ?: 0
            var msgType = lastMessageType[csid] ?: 0
            var timestamp = 0

            when (fmt) {
                0 -> {
                    timestamp = readUint24(inp)
                    msgLen = readUint24(inp)
                    msgType = inp.readUnsignedByte()
                    inp.readInt() // msgStreamId (LE)
                }
                1 -> {
                    timestamp = readUint24(inp)
                    msgLen = readUint24(inp)
                    msgType = inp.readUnsignedByte()
                }
                2 -> {
                    timestamp = readUint24(inp)
                }
                3 -> Unit
            }
            if (timestamp == 0xFFFFFF) {
                inp.readInt()
            }
            lastMessageLen[csid] = msgLen
            lastMessageType[csid] = msgType

            if (msgLen <= 0 || msgLen > 65536) continue
            val payload = ByteArray(msgLen)
            var offset = 0
            while (offset < msgLen) {
                if (offset > 0) {
                    // Consume continuation chunk header (fmt 3)
                    val cont = inp.readUnsignedByte()
                    val contCsid = cont and 0x3F
                    if (contCsid == 0) inp.readUnsignedByte()
                    else if (contCsid == 1) {
                        inp.readUnsignedByte()
                        inp.readUnsignedByte()
                    }
                }
                val toRead = minOf(inChunkSize, msgLen - offset)
                inp.readFully(payload, offset, toRead)
                offset += toRead
            }

            when (msgType) {
                MSG_SET_CHUNK_SIZE -> {
                    if (payload.size >= 4) {
                        inChunkSize = ByteBuffer.wrap(payload).int and 0x7FFFFFFF
                        if (inChunkSize < 128) inChunkSize = 128
                    }
                }
                MSG_WINDOW_ACK_SIZE -> {
                    // Echo Window Ack Size
                    writeChunk(CSID_PROTOCOL, 0, MSG_WINDOW_ACK_SIZE, 0, payload)
                }
                MSG_SET_PEER_BANDWIDTH, MSG_ACK -> Unit
                MSG_COMMAND_AMF0 -> {
                    val text = String(payload, Charsets.ISO_8859_1)
                    if (text.contains("_error") || text.contains("NetStream.Publish.BadName") || text.contains("Rejected")) {
                        throw IOException("YouTube rechazó la transmisión. Verifica tu clave RTMP.")
                    }
                    if (text.contains(expectedCommand)) {
                        return
                    }
                }
            }
        }
    }

    private fun writeChunk(csid: Int, timestampMs: Int, msgType: Int, msgStreamId: Int, data: ByteArray) {
        synchronized(sendLock) {
            writeChunkLocked(csid, timestampMs, msgType, msgStreamId, data, data.size)
        }
    }

    private fun writeChunkLocked(
        csid: Int,
        timestampMs: Int,
        msgType: Int,
        msgStreamId: Int,
        data: ByteArray,
        length: Int,
        flush: Boolean = true,
    ) {
        val out = output ?: throw IOException("Conexión RTMP cerrada")
        val useExtTs = timestampMs >= 0xFFFFFF
        val tsField = if (useExtTs) 0xFFFFFF else timestampMs

        // Type 0 header
        out.write((0 shl 6) or (csid and 0x3F))
        writeUint24(out, tsField)
        writeUint24(out, length)
        out.write(msgType)
        // Message stream ID in little-endian
        out.write(msgStreamId and 0xFF)
        out.write((msgStreamId ushr 8) and 0xFF)
        out.write((msgStreamId ushr 16) and 0xFF)
        out.write((msgStreamId ushr 24) and 0xFF)
        if (useExtTs) {
            writeUint32BE(out, timestampMs)
        }

        var offset = 0
        while (offset < length) {
            if (offset > 0) {
                out.write((3 shl 6) or (csid and 0x3F))
                if (useExtTs) writeUint32BE(out, timestampMs)
            }
            val chunk = minOf(outChunkSize, length - offset)
            out.write(data, offset, chunk)
            offset += chunk
        }
        if (flush) {
            out.flush()
        }
        bytesSentWindow.addAndGet(length.toLong() + 12L)
    }

    internal fun buildAvcDecoderConfig(sps: ByteArray, pps: ByteArray): ByteArray {
        val cleanSps = stripStartCode(sps)
        val cleanPps = stripStartCode(pps)
        val baos = ByteArrayOutputStream()
        baos.write(0x01) // configurationVersion
        baos.write(if (cleanSps.size > 1) cleanSps[1].toInt() else 0x42) // AVCProfileIndication
        baos.write(if (cleanSps.size > 2) cleanSps[2].toInt() else 0x00) // profile_compatibility
        baos.write(if (cleanSps.size > 3) cleanSps[3].toInt() else 0x1F) // AVCLevelIndication
        baos.write(0xFF) // 4-byte NALU length size
        baos.write(0xE1) // 1 SPS
        baos.write((cleanSps.size ushr 8) and 0xFF)
        baos.write(cleanSps.size and 0xFF)
        baos.write(cleanSps)
        baos.write(0x01) // 1 PPS
        baos.write((cleanPps.size ushr 8) and 0xFF)
        baos.write(cleanPps.size and 0xFF)
        baos.write(cleanPps)
        return baos.toByteArray()
    }

    private fun stripStartCode(nalu: ByteArray): ByteArray {
        if (nalu.size >= 4 && nalu[0] == 0.toByte() && nalu[1] == 0.toByte() && nalu[2] == 0.toByte() && nalu[3] == 1.toByte()) {
            return nalu.copyOfRange(4, nalu.size)
        }
        if (nalu.size >= 3 && nalu[0] == 0.toByte() && nalu[1] == 0.toByte() && nalu[2] == 1.toByte()) {
            return nalu.copyOfRange(3, nalu.size)
        }
        return nalu
    }

    internal fun writeAnnexBAsAvcc(data: ByteArray, out: ByteArrayOutputStream): Boolean {
        var wroteAny = false
        var i = 0
        var naluStart = -1
        while (i < data.size) {
            val is4 = i + 3 < data.size && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte()
            val is3 = !is4 && i + 2 < data.size && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                data[i + 2] == 1.toByte()
            if (is4 || is3) {
                if (naluStart >= 0 && i > naluStart) {
                    writeLengthPrefixedNalu(data, naluStart, i - naluStart, out)
                    wroteAny = true
                }
                i += if (is4) 4 else 3
                naluStart = i
            } else {
                i++
            }
        }
        if (naluStart >= 0 && naluStart < data.size) {
            writeLengthPrefixedNalu(data, naluStart, data.size - naluStart, out)
            wroteAny = true
        } else if (!wroteAny && data.isNotEmpty()) {
            writeLengthPrefixedNalu(data, 0, data.size, out)
            wroteAny = true
        }
        return wroteAny
    }

    private fun writeLengthPrefixedNalu(data: ByteArray, offset: Int, len: Int, out: ByteArrayOutputStream) {
        out.write((len ushr 24) and 0xFF)
        out.write((len ushr 16) and 0xFF)
        out.write((len ushr 8) and 0xFF)
        out.write(len and 0xFF)
        out.write(data, offset, len)
    }

    private fun writeAmfString(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.write(0x02)
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun writeAmfKey(out: ByteArrayOutputStream, key: String) {
        val bytes = key.toByteArray(Charsets.UTF_8)
        out.write((bytes.size ushr 8) and 0xFF)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    private fun writeAmfNumber(out: ByteArrayOutputStream, value: Double) {
        out.write(0x00)
        val bits = java.lang.Double.doubleToRawLongBits(value)
        for (shift in 56 downTo 0 step 8) {
            out.write(((bits ushr shift) and 0xFF).toInt())
        }
    }

    private fun writeAmfObject(out: ByteArrayOutputStream, map: Map<String, Any>) {
        out.write(0x03)
        for ((k, v) in map) {
            writeAmfKey(out, k)
            writeAmfValue(out, v)
        }
        out.write(0x00)
        out.write(0x00)
        out.write(0x09)
    }

    private fun writeAmfEcmaArray(out: ByteArrayOutputStream, map: Map<String, Any>) {
        out.write(0x08)
        val count = map.size
        out.write((count ushr 24) and 0xFF)
        out.write((count ushr 16) and 0xFF)
        out.write((count ushr 8) and 0xFF)
        out.write(count and 0xFF)
        for ((k, v) in map) {
            writeAmfKey(out, k)
            writeAmfValue(out, v)
        }
        out.write(0x00)
        out.write(0x00)
        out.write(0x09)
    }

    private fun writeAmfValue(out: ByteArrayOutputStream, v: Any) {
        when (v) {
            is String -> writeAmfString(out, v)
            is Double -> writeAmfNumber(out, v)
            is Boolean -> {
                out.write(0x01)
                out.write(if (v) 1 else 0)
            }
            else -> out.write(0x05)
        }
    }

    private fun readUint24(inp: DataInputStream): Int {
        val b1 = inp.readUnsignedByte()
        val b2 = inp.readUnsignedByte()
        val b3 = inp.readUnsignedByte()
        return (b1 shl 16) or (b2 shl 8) or b3
    }

    private fun writeUint24(out: BufferedOutputStream, value: Int) {
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeUint32BE(out: BufferedOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    internal data class ParsedRtmpUrl(
        val isTls: Boolean,
        val host: String,
        val port: Int,
        val app: String,
        val streamKey: String,
        val tcUrl: String,
    )

    internal fun parseRtmpUrl(url: String): ParsedRtmpUrl {
        val uri = runCatching { URI(url.trim()) }.getOrNull()
            ?: throw IOException("URL RTMP inválida")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "rtmp" && scheme != "rtmps") {
            throw IOException("El servidor debe comenzar con rtmp:// o rtmps://")
        }
        val isTls = scheme == "rtmps"
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: throw IOException("Servidor RTMP inválido")
        val port = if (uri.port > 0) uri.port else if (isTls) 443 else 1935
        val segments = (uri.path ?: "").trim('/').split('/').filter { it.isNotBlank() }
        if (segments.size < 2) {
            throw IOException("Falta la clave de transmisión en la URL RTMP")
        }
        val app = segments.first()
        val key = segments.drop(1).joinToString("/")
        val tcUrl = "$scheme://$host:$port/$app"
        return ParsedRtmpUrl(isTls, host, port, app, key, tcUrl)
    }
}
