package com.kai.shadowray.vpn

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.kai.shadowray.MainActivity
import com.kai.shadowray.data.ProfileStore
import com.kai.shadowray.rules.RuleStore
import com.kai.shadowray.xray.NativeXrayBridge
import com.kai.shadowray.xray.XrayConfigFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TunnelStatus(
    val busy: Boolean = false, val running: Boolean = false, val message: String = "",
    val tx: Long = 0, val rx: Long = 0,
    val seconds: Long = 0,
    val rates: List<Pair<Long, Long>> = emptyList(),
)

class ShadowRayVpnService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> if (session == null) {
                if (status.value.busy) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, "ShadowRay", NotificationManager.IMPORTANCE_LOW))
                val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
                ServiceCompat.startForeground(this, ID, notification("正在启动隧道"), type)
                state.value = TunnelStatus(busy = true, message = "正在启动 Xray")
                session = scope.launch { runSession() }
            }
            else -> if (session == null) stopSelf() else session?.cancel()
        }
        return START_NOT_STICKY
    }

    private suspend fun runSession() {
        var failure = ""
        try {
            val (node, rules) = withContext(Dispatchers.IO) {
                val store = ProfileStore(this@ShadowRayVpnService)
                val selected = store.selectedId()
                val profile = store.loadNodes().firstOrNull { it.id == selected } ?: error("Missing node")
                profile to if (store.splitRouting()) XrayConfigFactory.prepareRules(this@ShadowRayVpnService) else null
            }
            // Exclude this UID so Xray's own connections and bootstrap DNS cannot loop into the TUN.
            val tun = Builder().setSession("ShadowRay").setMtu(XrayConfigFactory.MTU)
                .addAddress("10.10.0.2", 32).addRoute("0.0.0.0", 0)
                // Without an IPv6 address, route or allowFamily, Android blocks IPv6 for this VPN.
                .apply { if (!node.ipv4Only) addAddress("fd42:4242::2", 128).addRoute("::", 0) }
                .apply { XrayConfigFactory.resolvers.forEach { addDnsServer(it) } }
                .addDisallowedApplication(packageName).establish() ?: error("VPN unavailable")
            tun.use {
                try {
                    withContext(Dispatchers.IO) {
                        val store = RuleStore(this@ShadowRayVpnService)
                        var active = rules
                        try {
                            NativeXrayBridge.start(XrayConfigFactory.build(node, tun.fd, rules))
                        } catch (ex: IllegalStateException) {
                            if (rules == null || rules == store.directory(RuleStore.BUILTIN)) throw ex
                            NativeXrayBridge.stop()
                            active = store.rollback(rules)
                            NativeXrayBridge.start(XrayConfigFactory.build(node, tun.fd, active))
                        }
                        active?.let { store.prune(it) }
                    }
                    val mode = if (rules == null) "全局代理" else "规则分流"
                    startForeground(ID, notification("$mode · ${node.name}"))
                    state.value = TunnelStatus(busy = true, running = true, message = "Xray 运行中 · 节点可用性需实测")
                    monitor()
                } finally {
                    state.value = TunnelStatus(busy = true, message = "正在断开")
                    withContext(NonCancellable + Dispatchers.IO) { NativeXrayBridge.stop() }
                }
            }
        } catch (_: CancellationException) {
            // The user disconnected or Android revoked VPN access.
        } catch (_: Throwable) {
            failure = "启动失败，请检查节点和系统 VPN 授权"
        } finally {
            state.value = TunnelStatus(message = failure)
            session = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private suspend fun monitor() {
        val uid = Process.myUid()
        val started = SystemClock.elapsedRealtime()
        var time = started
        var tx = TrafficStats.getUidTxBytes(uid)
        var rx = TrafficStats.getUidRxBytes(uid)
        while (true) {
            delay(1000)
            val now = SystemClock.elapsedRealtime()
            val up = TrafficStats.getUidTxBytes(uid)
            val down = TrafficStats.getUidRxBytes(uid)
            fun rate(delta: Long) = delta.coerceAtLeast(0) * 1000 / (now - time).coerceAtLeast(1)
            val send = rate(up - tx)
            val receive = rate(down - rx)
            state.value = state.value.copy(tx = send, rx = receive, seconds = (now - started) / 1000,
                rates = state.value.rates.takeLast(23) + (send to receive))
            time = now
            tx = up
            rx = down
        }
    }

    override fun onRevoke() { scope.launch { session?.cancel() ?: stopSelf() } }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(text: String) = NotificationCompat.Builder(this, CHANNEL)
        .setContentTitle("ShadowRay").setContentText(text).setOngoing(true)
        .setSmallIcon(android.R.drawable.stat_sys_upload_done)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, "断开", PendingIntent.getService(this, 1,
            Intent(this, ShadowRayVpnService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE))
        .build()

    companion object {
        const val ACTION_START = "com.kai.shadowray.START"
        const val ACTION_STOP = "com.kai.shadowray.STOP"
        private const val CHANNEL = "shadowray-vpn"
        private const val ID = 1001
        private val state = MutableStateFlow(TunnelStatus())
        val status = state.asStateFlow()
    }
}
