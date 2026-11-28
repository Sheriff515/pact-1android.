package com.pact.app.vpn

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.pact.app.core.AccessibilityGuardian
import com.pact.app.core.BlocklistManager
import com.pact.app.core.DnsAction
import com.pact.app.core.Events
import com.pact.app.core.Policy
import com.pact.app.core.ProtectionBus
import com.pact.app.core.WebBlockEvent
import com.pact.app.data.EventType
import com.pact.app.data.PactPrefs
import com.pact.app.dns.DnsPacket
import com.pact.app.dns.DnsQuestion
import com.pact.app.dns.DohBypass
import com.pact.app.dns.Ipv4
import com.pact.app.dns.SafeSearch
import com.pact.app.work.Notifier
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadFactory

/**
 * DNS-only VPN. Only DNS traffic (to a private address PACT hands out as the DNS server, plus a short
 * list of public resolvers) enters the tunnel; everything else bypasses the VPN completely, so web
 * speed is unaffected. Each DNS question is checked against the adult blocklist, the custom list and
 * the heuristics; blocked names get "no such domain". It works for every app on Wi-Fi and mobile data.
 *
 * What this CAN'T do: it sees host names only, never page contents (HTTPS is encrypted), and it can't
 * stop an app that connects to a raw IP address or uses its own encrypted DNS to an unknown server.
 */
class PactVpnService : VpnService() {

    private val fakeDns = byteArrayOf(10, 111.toByte(), 222.toByte(), 2)
    private var tun: ParcelFileDescriptor? = null
    private var tunOut: FileOutputStream? = null
    private val writeLock = Any()
    private var pool: ExecutorService? = null
    private var loop: Thread? = null
    private var guardian: ScheduledExecutorService? = null
    @Volatile private var stopping = false
    private lateinit var prefs: PactPrefs

    private val safeSearchCache = ConcurrentHashMap<String, Pair<Long, List<ByteArray>>>()

    override fun onCreate() {
        super.onCreate()
        prefs = PactPrefs.get(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (!running) {
            if (VpnService.prepare(this) != null) {          // VPN permission was revoked
                running = false
                lapse("PACT no longer has VPN permission.")
                stopSelf()
                return START_NOT_STICKY
            }
            establishTunnel()
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val n = Notifier.foreground(this)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(Notifier.ID_FOREGROUND, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifier.ID_FOREGROUND, n)
            }
        } catch (e: Exception) {
            // Foreground start refused by the OS; the VPN still works, the notification is just missing.
        }
    }

    private fun establishTunnel() {
        BlocklistManager.ensureLoaded(this)   // never filter before the list is in memory
        try {
            val b = Builder()
                .setSession("PACT protection")
                .setMtu(1500)
                .setBlocking(true)
                .addAddress("10.111.222.1", 24)
                .addDnsServer("10.111.222.2")
                .addRoute("10.111.222.2", 32)
            for (ip in DohBypass.resolverIps) b.addRoute(ip, 32)
            try { b.addDisallowedApplication(packageName) } catch (_: Exception) { }
            val fd = b.establish()
            if (fd == null) {
                lapse("Android refused to start the PACT VPN.")
                stopSelf()
                return
            }
            tun = fd
            tunOut = FileOutputStream(fd.fileDescriptor)
            stopping = false
            running = true
            prefs.protectionArmed = true
            Notifier.clearLapse(this)
            pool = Executors.newFixedThreadPool(8, ThreadFactory { r -> Thread(r, "pact-dns").apply { isDaemon = true } })
            loop = Thread({ readLoop(fd) }, "pact-vpn-loop").also { it.isDaemon = true; it.start() }
            // Optional self-heal: if PACT was granted WRITE_SECURE_SETTINGS (via Shizuku) keep its accessibility service on.
            guardian = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "pact-guardian").apply { isDaemon = true } }
            guardian?.scheduleWithFixedDelay({
                try { if (prefs.onboardingDone && prefs.useShizuku) AccessibilityGuardian.ensureEnabled(this) } catch (_: Throwable) { }
            }, 5, 5, TimeUnit.SECONDS)
        } catch (e: Exception) {
            running = false
            lapse("The PACT VPN could not start (${e.javaClass.simpleName}).")
            stopSelf()
        }
    }

    private fun readLoop(fd: ParcelFileDescriptor) {
        val input = FileInputStream(fd.fileDescriptor)
        val buf = ByteArray(32767)
        try {
            while (!stopping) {
                val n = input.read(buf)
                if (n < 0) break
                if (n == 0) continue
                handlePacket(buf, n)
            }
        } catch (_: IOException) {
        } catch (_: Exception) {
        }
        if (!stopping) {                       // tunnel ended unexpectedly
            running = false
            lapse("The PACT VPN tunnel closed unexpectedly.")
            teardown()
        }
    }

    private fun handlePacket(buf: ByteArray, n: Int) {
        val p = Ipv4.parse(buf, n) ?: return
        when (p.protocol) {
            Ipv4.PROTO_UDP -> {
                if (p.dstPort != 53 || p.payloadLength <= 0) return    // DoQ / QUIC to resolver IPs: dropped
                val dns = buf.copyOfRange(p.payloadOffset, p.payloadOffset + p.payloadLength)
                val src = p.src; val dst = p.dst; val sport = p.srcPort
                try { pool?.execute { processDns(src, dst, sport, dns) } } catch (_: RejectedExecutionException) { }
            }
            Ipv4.PROTO_TCP -> {
                // TCP into the tunnel is only encrypted-DNS (DoH/DoT) attempts to known resolvers: refuse fast.
                val syn = (p.tcpFlags and 0x02) != 0
                val ack = (p.tcpFlags and 0x10) != 0
                val rst = (p.tcpFlags and 0x04) != 0
                if (rst) return
                val reply = when {
                    syn && !ack -> Ipv4.buildTcpRst(p.dst, p.src, p.dstPort, p.srcPort, 0, (p.tcpSeq + 1) and 0xFFFFFFFFL, true)
                    ack -> Ipv4.buildTcpRst(p.dst, p.src, p.dstPort, p.srcPort, p.tcpAck and 0xFFFFFFFFL, 0, false)
                    else -> null
                }
                if (reply != null) writeToTun(reply)
            }
        }
    }

    private fun processDns(srcIp: ByteArray, dstIp: ByteArray, srcPort: Int, dns: ByteArray) {
        try {
            val q = DnsPacket.parseQuestion(dns, dns.size)
            val response = if (q == null) forward(dns) else answer(q, dns)
            if (response != null) writeToTun(Ipv4.buildUdp(dstIp, srcIp, 53, srcPort, response))
        } catch (_: Exception) { }
    }

    private fun answer(q: DnsQuestion, dns: ByteArray): ByteArray? {
        if (q.qclass != 1) return forward(dns)
        val host = q.name
        val now = System.currentTimeMillis()
        val verdict = Policy.dnsVerdict(host, now)
        if (verdict != DnsAction.ALLOW) {
            if (verdict != DnsAction.BLOCK_BYPASS) onBlocked(host, verdict)
            return DnsPacket.nxdomain(dns, q.questionEnd)
        }
        val target = SafeSearch.targetFor(host)
        if (target != null) return safeSearchAnswer(q, dns, target)
        return forward(dns)
    }

    private fun onBlocked(host: String, verdict: DnsAction) {
        val type = when (verdict) {
            DnsAction.BLOCK_ADULT -> EventType.WEB_ADULT
            DnsAction.BLOCK_CUSTOM -> EventType.WEB_CUSTOM
            else -> EventType.WEB_SUSPICIOUS
        }
        Events.log(this, type, host, host, dedupeMs = 30_000)
        ProtectionBus.webBlocks.tryEmit(WebBlockEvent(host, verdict))
    }

    /** SafeSearch: answer with the addresses of the search engine's own "safe" host. */
    private fun safeSearchAnswer(q: DnsQuestion, dns: ByteArray, target: String): ByteArray? {
        if (q.type != DnsPacket.TYPE_A && q.type != DnsPacket.TYPE_AAAA) return DnsPacket.noData(dns, q.questionEnd)
        val key = "$target|${q.type}"
        val now = System.currentTimeMillis()
        var addrs = safeSearchCache[key]?.takeIf { now - it.first < 300_000 }?.second
        if (addrs == null) {
            val id = (System.nanoTime() and 0xFFFF).toInt()
            val resp = forward(DnsPacket.buildQuery(id, target, q.type)) ?: return null
            addrs = DnsPacket.extractAddresses(resp, resp.size, q.type)
            if (addrs.isNotEmpty()) safeSearchCache[key] = now to addrs
        }
        if (addrs.isEmpty()) return DnsPacket.noData(dns, q.questionEnd)
        return DnsPacket.addressResponse(dns, q.questionEnd, q.type, addrs, 300)
    }

    /** Sends a query to the real DNS server over the underlying network (Wi-Fi or mobile data). */
    private fun forward(query: ByteArray): ByteArray? {
        val primary = prefs.upstreamDns
        val servers = linkedSetOf(primary, if (primary == "1.1.1.3") "1.0.0.3" else "1.1.1.3")
        for (server in servers) {
            var sock: DatagramSocket? = null
            try {
                sock = DatagramSocket()
                protect(sock)                         // keep this socket OUTSIDE the VPN (no loop)
                sock.soTimeout = 3000
                val addr = InetAddress.getByName(server)
                sock.send(DatagramPacket(query, query.size, addr, 53))
                val buf = ByteArray(4096)
                val dp = DatagramPacket(buf, buf.size)
                sock.receive(dp)
                return buf.copyOf(dp.length)
            } catch (_: Exception) {
            } finally { sock?.close() }
        }
        return null
    }

    private fun writeToTun(packet: ByteArray) {
        synchronized(writeLock) {
            try { tunOut?.write(packet) } catch (_: IOException) { }
        }
    }

    private fun lapse(reason: String) {
        prefs.lastVpnStopAt = System.currentTimeMillis()
        Events.log(this, EventType.PROTECTION_LAPSE, "vpn", "Website protection stopped", reason)
        Notifier.protectionLapse(this, reason)
    }

    private fun teardown() {
        stopping = true
        running = false
        try { pool?.shutdownNow() } catch (_: Exception) { }
        try { guardian?.shutdownNow() } catch (_: Exception) { }
        try { tun?.close() } catch (_: Exception) { }
        tun = null; tunOut = null
    }

    /** Another VPN took over, or the user revoked permission in system settings. */
    override fun onRevoke() {
        val wasRunning = running
        teardown()
        if (wasRunning || prefs.protectionArmed) lapse("Another VPN replaced PACT, or VPN permission was removed.")
        super.onRevoke()
    }

    override fun onDestroy() {
        val unexpected = running && !stopping
        teardown()
        if (unexpected && prefs.protectionArmed) lapse("The PACT protection service was stopped by Android.")
        super.onDestroy()
    }

    companion object {
        @Volatile var running: Boolean = false
            private set

        fun start(ctx: Context) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, PactVpnService::class.java))
        }

        /** Null when VPN permission is already granted, otherwise the system consent dialog intent. */
        fun permissionIntent(ctx: Context): Intent? = VpnService.prepare(ctx)
    }
}
