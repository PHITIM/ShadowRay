package com.kai.shadowray.xray

import android.content.Context
import com.kai.shadowray.data.ExtraProtocols
import com.kai.shadowray.data.ProxyNode
import org.json.JSONArray
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.TimeUnit

/** 只有 TUIC 和 SSR 需要辅助进程，每次会话独立管理进程和回环认证信息。 */
class ProtocolSession private constructor(val outbound: JSONObject, private val helper: Process?) : Closeable {
    val alive get() = helper?.isAlive != false

    /** 直接由 Xray 处理的节点没有辅助进程，可以共用同一套关闭流程。 */
    override fun close() {
        helper?.let { stop(it) }
    }

    companion object {
        /** 先请求正常退出，超时后强制终止，避免断开时长期阻塞。 */
        private fun stop(process: Process) {
            process.destroy()
            if (!process.waitFor(1200, TimeUnit.MILLISECONDS)) process.destroyForcibly()
        }

        /** 本地入口只供 Xray 转发，所有流量交给当前节点，分流仍由 Xray 决定。 */
        private fun config(node: ProxyNode, port: Int, password: String): String {
            val s = JSONObject(node.outbound).getJSONObject("settings")
            val proxy = JSONObject().put("name","remote").put("type",node.protocol)
                .put("server",node.server).put("port",node.port).put("udp",true)
            for (key in ExtraProtocols.fields.getValue(node.protocol)) {
                if (!s.has(key)) continue
                val value = s.getString(key)
                if (key == "alpn") proxy.put(key, JSONArray(value.split(',').map { it.trim() }))
                else proxy.put(key, value)
            }
            return JSONObject().put("log-level","silent").put("mode","rule")
                .put("allow-lan",false).put("bind-address","127.0.0.1").put("socks-port",port)
                .put("authentication",JSONArray().put("sr:$password"))
                .put("proxies",JSONArray().put(proxy)).put("rules",JSONArray().put("MATCH,remote"))
                .put("ipv6",!node.ipv4Only).toString()
        }

        /** 用 SOCKS5 用户名密码握手验证本地服务已就绪，不能仅凭端口可连接判断。 */
        private fun ready(port: Int, password: String): Boolean = runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1",port),150)
                socket.soTimeout = 500
                val input = socket.getInputStream()
                val output = socket.getOutputStream()
                output.write(byteArrayOf(5,1,2))
                check(input.read() == 5 && input.read() == 2)
                output.write(byteArrayOf(1,2,115,114,password.length.toByte()) + password.toByteArray())
                input.read() == 1 && input.read() == 0
            }
        }.getOrDefault(false)

        /** 原生协议直接返回出站配置，扩展适配进程按需启动。 */
        fun open(context: Context, node: ProxyNode): ProtocolSession {
            if (node.protocol !in setOf("tuic","ssr")) return ProtocolSession(ExtraProtocols.xray(node),null)
            // 为每次会话分配临时端口和随机密码。
            val port = ServerSocket(0,1,InetAddress.getByName("127.0.0.1")).use { it.localPort }
            val password = UUID.randomUUID().toString()
            val dir = File(context.noBackupFilesDir,"adapter").apply { mkdirs() }
            val exe = File(context.applicationInfo.nativeLibraryDir,"libmihomo.so")
            val process = ProcessBuilder(exe.absolutePath, "-d",dir.absolutePath,"-f","-")
                .directory(dir).redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
            try {
                // 配置只经标准输入传递，避免凭据出现在命令行和配置文件中。
                process.outputStream.bufferedWriter().use { it.write(config(node, port, password)) }
                // 启动期间同时检查进程状态和认证结果，失败或超时时统一停止进程。
                for (attempt in 1..100) {
                    check(process.isAlive) { "Adapter rejected configuration" }
                    if (ready(port, password)) {
                        val settings = JSONObject().put("address","127.0.0.1").put("port",port)
                            .put("user","sr").put("pass",password)
                        return ProtocolSession(JSONObject().put("protocol","socks").put("tag","proxy")
                            .put("settings",settings),process)
                    }
                    Thread.sleep(50)
                }
                error("Adapter start timeout")
            } catch (e: Throwable) {
                stop(process)
                throw e
            }
        }
    }
}
