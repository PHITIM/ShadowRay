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
import com.kai.shadowray.xray.ProtocolSession
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** busy 覆盖启动、运行和退出阶段，running 表示核心已启动。 */
data class TunnelStatus(
    val busy: Boolean = false, val running: Boolean = false, val message: String = "",
    val tx: Long = 0, val rx: Long = 0,
    val seconds: Long = 0,
    val rates: List<Pair<Long, Long>> = emptyList(),
)

/** 用一个协程管理一次 VPN 会话，统一处理主动断开和系统撤销。 */
class ShadowRayVpnService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: Job? = null

    /** 忽略重复的启动请求，停止操作通过取消会话触发资源回收。 */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> if (session == null) {
                if (status.value.busy) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                getSystemService(NotificationManager::class.java).createNotificationChannel(
                    NotificationChannel(CHANNEL, "ShadowRay", NotificationManager.IMPORTANCE_LOW))
                // 按 Android 版本选择前台服务类型，保持与清单声明一致。
                val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
                ServiceCompat.startForeground(this, ID, notification("正在启动隧道"), type)
                state.value = TunnelStatus(busy = true, message = "正在启动 Xray")
                session = scope.launch { runSession() }.takeIf { it.isActive }
            }
            else -> if (session == null) stopSelf() else session?.cancel()
        }
        return START_NOT_STICKY
    }

    /** 依次加载节点、准备规则、建立系统接口并启动出站核心。 */
    private suspend fun runSession() {
        if (!NativeXrayBridge.sessionLock.tryLock()) {
            state.value = TunnelStatus(message = "请等待节点测试结束后再连接")
            session = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        var failure = ""
        try {
            val (node, rules) = withContext(Dispatchers.IO) {
                val store = ProfileStore(this@ShadowRayVpnService)
                val selected = store.selectedId()
                val profile = store.loadNodes().firstOrNull { it.id == selected } ?: error("Missing node")
                profile to if (store.splitRouting()) XrayConfigFactory.prepareRules(this@ShadowRayVpnService) else null
            }
            // 排除应用自身的 UID，避免核心发出的连接和初始域名解析再次进入隧道。
            val tun = Builder().setSession("ShadowRay").setMtu(XrayConfigFactory.MTU)
                .addAddress("10.10.0.2", 32).addRoute("0.0.0.0", 0)
                // 仅使用 IPv4 时不配置 IPv6 地址或路由，也不放行该地址族。
                .apply { if (!node.ipv4Only) addAddress("fd42:4242::2", 128).addRoute("::", 0) }
                .apply { XrayConfigFactory.resolvers.forEach { addDnsServer(it) } }
                .addDisallowedApplication(packageName).establish() ?: error("VPN unavailable")
            tun.use {
                var sessionCore: ProtocolSession? = null
                try {
                    withContext(Dispatchers.IO) {
                        // 先建立协议会话，辅助核心准备好后才能向 Xray 提供本地出站。
                        val adapter = ProtocolSession.open(this@ShadowRayVpnService, node)
                        sessionCore = adapter
                        val store = RuleStore(this@ShadowRayVpnService)
                        var active = rules
                        try {
                            NativeXrayBridge.start(XrayConfigFactory.build(node, tun.fd, rules, adapter.outbound))
                        } catch (ex: IllegalStateException) {
                            // 只有符合回退条件的外部规则启动失败才重试，避免把扩展协议错误误判为规则损坏。
                            if (rules == null || rules == store.directory(RuleStore.BUILTIN) || node.protocol in com.kai.shadowray.data.ExtraProtocols.fields) throw ex
                            NativeXrayBridge.stop()
                            active = store.rollback(rules)
                            NativeXrayBridge.start(XrayConfigFactory.build(node, tun.fd, active, adapter.outbound))
                        }
                        active?.let { store.prune(it) }
                    }
                    val mode = if (rules == null) "全局代理" else "规则分流"
                    startForeground(ID, notification("$mode · ${node.name}"))
                    state.value = TunnelStatus(busy = true, running = true, message = "Xray 运行中 · 节点可用性需实测")
                    monitor(checkNotNull(sessionCore))
                } finally {
                    state.value = TunnelStatus(busy = true, message = "正在断开")
                    // 即使协程已取消，也要先停止 Xray 和辅助进程，再让外层关闭网卡。
                    withContext(NonCancellable + Dispatchers.IO) {
                        try { NativeXrayBridge.stop() } finally { sessionCore?.close() }
                    }
                }
            }
        } catch (_: CancellationException) {
            // 用户主动断开或系统撤销 VPN 授权时正常退出。
        } catch (_: Throwable) {
            failure = "启动失败，请检查节点和系统 VPN 授权"
        } finally {
            NativeXrayBridge.sessionLock.unlock()
            state.value = TunnelStatus(message = failure)
            session = null
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** 按应用 UID 采样流量，同时监测辅助进程是否意外退出。 */
    private suspend fun monitor(adapter: ProtocolSession) {
        val uid = Process.myUid()
        val started = SystemClock.elapsedRealtime()
        var time = started
        var tx = TrafficStats.getUidTxBytes(uid)
        var rx = TrafficStats.getUidRxBytes(uid)
        while (true) {
            delay(1000)
            check(adapter.alive)
            val now = SystemClock.elapsedRealtime()
            val up = TrafficStats.getUidTxBytes(uid)
            val down = TrafficStats.getUidRxBytes(uid)
            /** 按实际采样间隔折算每秒速率，减少调度延迟引起的误差。 */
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

    /** 系统撤销授权时走同一条取消路径，避免重复关闭资源。 */
    override fun onRevoke() { scope.launch { session?.cancel() ?: stopSelf() } }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** 前台通知提供断开入口，用户无需返回应用操作。 */
    private fun notification(text: String) = NotificationCompat.Builder(this, CHANNEL)
        .setContentTitle("ShadowRay").setContentText(text).setOngoing(true)
        .setSmallIcon(com.kai.shadowray.R.drawable.ic_ray_notification)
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
