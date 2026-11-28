package com.pact.app.dns

/** IPv4 / UDP / TCP-RST packet parsing and building for the DNS-only VPN tunnel. */
class ParsedPacket(
    val protocol: Int,
    val src: ByteArray,
    val dst: ByteArray,
    val srcPort: Int,
    val dstPort: Int,
    val payloadOffset: Int,
    val payloadLength: Int,
    val tcpSeq: Long,
    val tcpAck: Long,
    val tcpFlags: Int
)

object Ipv4 {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    private fun u16(b: ByteArray, p: Int) = ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, p: Int): Long =
        ((b[p].toLong() and 0xFF) shl 24) or ((b[p + 1].toLong() and 0xFF) shl 16) or
            ((b[p + 2].toLong() and 0xFF) shl 8) or (b[p + 3].toLong() and 0xFF)

    fun parse(b: ByteArray, len: Int): ParsedPacket? {
        if (len < 20) return null
        if ((b[0].toInt() shr 4) != 4) return null
        val ihl = (b[0].toInt() and 0x0F) * 4
        if (ihl < 20 || len < ihl) return null
        val totalLen = minOf(u16(b, 2), len)
        val proto = b[9].toInt() and 0xFF
        val src = b.copyOfRange(12, 16)
        val dst = b.copyOfRange(16, 20)
        when (proto) {
            PROTO_UDP -> {
                if (totalLen < ihl + 8) return null
                val udpLen = u16(b, ihl + 4)
                val payloadLen = minOf(udpLen - 8, totalLen - ihl - 8)
                if (payloadLen < 0) return null
                return ParsedPacket(proto, src, dst, u16(b, ihl), u16(b, ihl + 2), ihl + 8, payloadLen, 0, 0, 0)
            }
            PROTO_TCP -> {
                if (totalLen < ihl + 20) return null
                return ParsedPacket(
                    proto, src, dst, u16(b, ihl), u16(b, ihl + 2), ihl + 20, 0,
                    u32(b, ihl + 4), u32(b, ihl + 8), b[ihl + 13].toInt() and 0xFF
                )
            }
        }
        return null
    }

    fun checksum(b: ByteArray, off: Int, len: Int, initial: Long = 0): Int {
        var sum = initial
        var i = off
        val end = off + len
        while (i + 1 < end) { sum += ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF); i += 2 }
        if (i < end) sum += (b[i].toInt() and 0xFF) shl 8
        while ((sum shr 16) != 0L) sum = (sum and 0xFFFF) + (sum shr 16)
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun writeIpHeader(out: ByteArray, total: Int, proto: Int, src: ByteArray, dst: ByteArray) {
        out[0] = 0x45; out[1] = 0
        out[2] = (total shr 8).toByte(); out[3] = total.toByte()
        out[4] = 0; out[5] = 0
        out[6] = 0x40; out[7] = 0            // Don't Fragment
        out[8] = 64; out[9] = proto.toByte()
        out[10] = 0; out[11] = 0
        System.arraycopy(src, 0, out, 12, 4)
        System.arraycopy(dst, 0, out, 16, 4)
        val c = checksum(out, 0, 20)
        out[10] = (c shr 8).toByte(); out[11] = c.toByte()
    }

    fun buildUdp(src: ByteArray, dst: ByteArray, srcPort: Int, dstPort: Int, payload: ByteArray): ByteArray {
        val total = 20 + 8 + payload.size
        val out = ByteArray(total)
        writeIpHeader(out, total, PROTO_UDP, src, dst)
        out[20] = (srcPort shr 8).toByte(); out[21] = srcPort.toByte()
        out[22] = (dstPort shr 8).toByte(); out[23] = dstPort.toByte()
        val udpLen = 8 + payload.size
        out[24] = (udpLen shr 8).toByte(); out[25] = udpLen.toByte()
        // UDP checksum 0 = "not computed", valid for IPv4.
        System.arraycopy(payload, 0, out, 28, payload.size)
        return out
    }

    /** RST(+ACK) reply so a refused TCP connection fails immediately instead of timing out. */
    fun buildTcpRst(src: ByteArray, dst: ByteArray, srcPort: Int, dstPort: Int, seq: Long, ack: Long, withAck: Boolean): ByteArray {
        val total = 40
        val out = ByteArray(total)
        writeIpHeader(out, total, PROTO_TCP, src, dst)
        out[20] = (srcPort shr 8).toByte(); out[21] = srcPort.toByte()
        out[22] = (dstPort shr 8).toByte(); out[23] = dstPort.toByte()
        for (i in 0..3) out[24 + i] = (seq shr (24 - 8 * i)).toByte()
        for (i in 0..3) out[28 + i] = (ack shr (24 - 8 * i)).toByte()
        out[32] = (5 shl 4).toByte()
        out[33] = (if (withAck) 0x14 else 0x04).toByte()
        // window 0, checksum, urgent = 0
        var sum = 0L
        for (i in 0..3 step 2) {
            sum += ((src[i].toInt() and 0xFF) shl 8) or (src[i + 1].toInt() and 0xFF)
            sum += ((dst[i].toInt() and 0xFF) shl 8) or (dst[i + 1].toInt() and 0xFF)
        }
        sum += PROTO_TCP + 20
        val c = checksum(out, 20, 20, sum)
        out[36] = (c shr 8).toByte(); out[37] = c.toByte()
        return out
    }
}
