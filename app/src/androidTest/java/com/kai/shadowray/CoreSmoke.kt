package com.kai.shadowray

import android.app.Activity
import android.app.Instrumentation
import android.graphics.Bitmap
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import com.google.zxing.*
import com.google.zxing.qrcode.QRCodeWriter
import com.kai.shadowray.data.SubscriptionParser
import com.kai.shadowray.xray.NativeXrayBridge
import com.kai.shadowray.xray.XrayConfigFactory
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket

// 默认使用本地回环和模拟网卡，只有显式开启附加测试才使用真实节点。
class CoreSmoke : Instrumentation() {
    private var checkSelected = false
    private var tunnelTest = false
    /** 从仪器测试启动参数选择验证范围。 */
    override fun onCreate(arguments: Bundle?) {
        checkSelected = arguments?.getString("checkSelected") == "true"
        tunnelTest = arguments?.getString("tunnelTest") == "true"
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            result.putString("version", NativeXrayBridge.version())
            // 真实隧道测试需要已有系统授权，结束时主动停止 VPN 服务。
            if (tunnelTest) {
                check(android.net.VpnService.prepare(targetContext) == null)
                val service = com.kai.shadowray.vpn.ShadowRayVpnService::class.java
                val intent = android.content.Intent(targetContext, service)
                targetContext.startForegroundService(intent.setAction(com.kai.shadowray.vpn.ShadowRayVpnService.ACTION_START))
                try {
                    Thread.sleep(2200)
                    check(com.kai.shadowray.vpn.ShadowRayVpnService.status.value.running)
                    sendStatus(1, Bundle().apply { putString("tunnel", "running") })
                    Thread.sleep(36000)
                } finally {
                    targetContext.stopService(intent)
                    Thread.sleep(700)
                }
                finish(Activity.RESULT_OK, result)
                return
            }
            // 读取当前节点进行联网测速，不修改用户选择。
            if (checkSelected) {
                val store = com.kai.shadowray.data.ProfileStore(targetContext)
                val selected = store.selectedId()
                val node = store.loadNodes().single { it.id == selected }
                com.kai.shadowray.xray.ProtocolSession.open(targetContext, node).use {
                    result.putString("probe", NativeXrayBridge.checkOutbound(it.outbound.toString()).message)
                }
                finish(Activity.RESULT_OK, result)
                return
            }
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                val id = "c651ed5d-521c-4c03-a3db-f33a18e51c34"
                val link = "vless://$id@127.0.0.1:${server.localPort}?encryption=none&security=none&type=tcp#Tokyo"
                // 先生成二维码再解码，确认扫码结果可直接传给节点解析器。
                val matrix = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 512, 512)
                val pixels = IntArray(512 * 512) { if (matrix[it % 512, it / 512]) -16777216 else -1 }
                val qr = QrDecoder.decode(Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888))
                check(qr == link)
                result.putString("qr", "ok")
                val node = SubscriptionParser.parse(qr).single()
                check(node.ipv4Only)
                fun strategy(ipv4: Boolean) = org.json.JSONObject(XrayConfigFactory.build(node.copy(ipv4Only = ipv4), 99))
                    .getJSONObject("dns").getString("queryStrategy")
                check(strategy(true) == "UseIPv4" && strategy(false) == "UseIP")
                result.putString("ipModes", "IPv4 default and dual stack checked")
                check(node.name == "Tokyo" && node.port == server.localPort)
                // 模拟切换传输方式、修改安全参数以及只修改名称三种编辑路径。
                val draft = com.kai.shadowray.data.NodeDraft(node)
                val edit = draft.build(draft.initial + mapOf("name" to "Edited", "port" to "443",
                    "security" to "tls", "tls.serverName" to "test.example", "tls.alpn" to "h2,http/1.1",
                    "network" to "ws", "ws.path" to "/ws"))
                check(edit.port == 443 && edit.name == "Edited" && edit.id != node.id)
                val after = com.kai.shadowray.data.NodeDraft(edit)
                check(after.initial["tls.serverName"] == "test.example" && after.initial["ws.path"] == "/ws")
                check(after.initial["auth.id"] == id)
                check(after.initial["tls.alpn"] == "h2,http/1.1") { "Test ALPN = " + after.initial["tls.alpn"] }
                check(after.build(after.initial + ("name" to "New")).outbound == edit.outbound)
                check(runCatching { draft.build(draft.initial + ("port" to "65536")) }.isFailure)
                result.putString("edit", "validation, TLS, WS and rename passed")
                verifyUpdates()
                result.putString("ruleUpdates", "publish and rollback passed")
                result.putString("parsed", node.protocol)
                fun encode(text: String) = java.util.Base64.getEncoder().encodeToString(text.toByteArray())
                val vm = """{"v":"2","ps":"Legacy","add":"vm.example","port":"443","id":"$id","aid":"0","scy":"auto","net":"ws","path":"/ws","tls":"tls"}"""
                // 使用固定测试密钥验证 WireGuard 配置解析，不依赖用户文件。
                val key = encode("abcdefghijklmnopqrstuvwxyz123456")
                val peer = encode("123456abcdefghijklmnopqrstuvwxyz")
                val conf = "[Interface]\nPrivateKey=$key\nAddress=10.5.0.2/32\n[Peer]\nPublicKey=$peer\nEndpoint=127.0.0.1:51820\nAllowedIPs=0.0.0.0/0"
                check(SubscriptionParser.parse(conf).single().protocol == "wireguard")
                check(runCatching { SubscriptionParser.parse(conf + "\n[Peer]") }.isFailure)
                val links = listOf(qr, "hy2://pass@127.0.0.1:443?sni=localhost",
                    "tuic://$id:pass@127.0.0.1:443?sni=localhost&alpn=h3", "tuic://token@127.0.0.1:443?sni=localhost",
                    "ssr://"+encode("127.0.0.1:8388:origin:aes-128-ctr:plain:"+encode("secret")+"/?remarks="+encode("local")),
                    "socks5://u:p@127.0.0.1:1080","http://u:p@127.0.0.1:8080","https://u:p@127.0.0.1:8443",
                    "wg://$key@127.0.0.1:51820?publickey=$peer&address=10.5.0.2/32", "vmess://${encode(vm)}", "trojan://trpass@r2.example:443?sni=r2.example",
                    "ss://${encode("aes-128-gcm:pw")}@r3.example:8389", "vless://invalid")
                // 模拟混合订阅，检查协议集合与应用声明一致。
                val nodes = SubscriptionParser.parse(encode(links.joinToString("\n")))
                val protocols = nodes.map { it.protocol }.toSet()
                result.putString("protocols", protocols.joinToString())
                check(protocols == com.kai.shadowray.data.ProxyNode.protocols)
                check(nodes.count { it.protocol == "tuic" } == 2)
                // 逐项验证端口可编辑且核心能够启动，此处不验证远端连通性。
                for (item in nodes.filter { it.server == "127.0.0.1" && it.protocol != "vless" }) {
                    sendStatus(1, Bundle().apply { putString("checking",item.title) })
                    val editor = com.kai.shadowray.data.NodeDraft(item)
                    check(editor.build(editor.initial + ("port" to "12345")).port == 12345)
                    com.kai.shadowray.xray.ProtocolSession.open(targetContext,item).use { session ->
                        val config = org.json.JSONObject().put("outbounds",org.json.JSONArray().put(session.outbound))
                        try {
                            NativeXrayBridge.start(config.toString())
                            check(session.alive)
                        } finally { NativeXrayBridge.stop() }
                    }
                }
                result.putString("coreStartup","passed")
                for (item in nodes.filter { it.protocol in setOf("socks","http","ssr") }) {
                    sendStatus(1, Bundle().apply { putString("roundTrip",item.title) })
                    verifyProxy(item)
                }
                result.putString("proxyEcho","SOCKS5, HTTP, SSR passed")
                verifyRoutes(node)
                result.putString("routes", "split CN/domain/LAN/proxy and global passed")
                // 用一对本地套接字模拟 TUN，重复启动和停止以检查资源释放。
                repeat(2) {
                    val a = java.io.FileDescriptor()
                    val b = java.io.FileDescriptor()
                    Os.socketpair(OsConstants.AF_UNIX, OsConstants.SOCK_DGRAM, 0, a, b)
                    val tun = ParcelFileDescriptor.dup(a)
                    val peer = ParcelFileDescriptor.dup(b)
                    Os.close(a)
                    Os.close(b)
                    tun.use {
                        peer.use {
                            try {
                                NativeXrayBridge.start(XrayConfigFactory.build(node, tun.fd))
                                // 模拟目标应避开 VPN 的 DNS 路由规则。
                                val ip = byteArrayOf(69,0,0,32,0,1,0,0,64,17,0,0,10,10,0,2,10,0,0,1,
                                    40,1,0,53,0,12,0,0,1,2,3,4)
                                var sum = (0..18 step 2).sumOf { ip[it] * 256 + ip[it + 1] }
                                sum = ((sum and 65535) + (sum ushr 16)).inv()
                                ip[10] = (sum ushr 8).toByte()
                                ip[11] = sum.toByte()
                                Os.write(peer.fileDescriptor, ip, 0, ip.size)
                                server.accept().use { socket ->
                                    socket.soTimeout = 5000
                                    val input = DataInputStream(socket.getInputStream())
                                    check(input.readUnsignedByte() == 0)
                                    input.readFully(ByteArray(16))
                                    input.readFully(ByteArray(input.readUnsignedByte()))
                                    check(input.readUnsignedByte() == 2 && input.readUnsignedShort() == 53)
                                    check(input.readUnsignedByte() == 1 && input.readInt() == 0x0a000001)
                                    check(input.readUnsignedShort() == 4 && input.readInt() == 0x01020304)
                                    socket.getOutputStream().write(byteArrayOf(0,0,0,4,4,3,2,1))
                                    val poll = StructPollfd().apply { fd = peer.fileDescriptor; events = OsConstants.POLLIN.toShort() }
                                    check(Os.poll(arrayOf(poll), 5000) > 0)
                                    val reply = ByteArray(1500)
                                    check(Os.read(peer.fileDescriptor, reply, 0, reply.size) == 32)
                                    check(reply.sliceArray(28..31).contentEquals(byteArrayOf(4,3,2,1)))
                                }
                                testTcp(peer, server)
                                result.putString("tcp", "ok")
                            } finally { NativeXrayBridge.stop() }
                        }
                    }
                }
                result.putString("udp", "two VLESS round trips passed")
            }
            finish(Activity.RESULT_OK, result)
        } catch (failure: Throwable) {
            result.putString("failure", failure.stackTraceToString().take(1000))
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    /** 测试目录和偏好与正式规则隔离，验证发布和回退不会改动用户数据。 */
    private fun verifyUpdates() {
        val root = java.io.File.createTempFile("rule-test", ".dir", targetContext.cacheDir)
        check(root.delete() && root.mkdir())
        val isolated = object : android.content.ContextWrapper(targetContext) {
            override fun getNoBackupFilesDir() = root
            override fun getSharedPreferences(name: String?, mode: Int) = targetContext.getSharedPreferences("rules_test", mode)
        }
        val test = com.kai.shadowray.rules.RuleStore(isolated)
        test.prefs.edit().clear().commit()
        try {
            val built = test.builtin()
            val stage = java.io.File(root, "rules-staging")
            fun publish(tag: String) {
                built.copyRecursively(stage)
                test.publish(tag, stage)
                check(test.prepare() == test.directory(tag))
            }
            publish("209901010101")
            publish("209901020101")
            java.io.File(test.prepare(), "geoip.dat").writeText("damaged")
            check(test.prepare() == test.directory("209901010101"))
            check(test.rollback(test.prepare()) == built)
        } finally {
            test.prefs.edit().clear().commit()
            root.deleteRecursively()
        }
    }

    // 分别用两个回环监听端观察直连和代理选择，无需实际访问目标站点。
    private fun verifyRoutes(node: com.kai.shadowray.data.ProxyNode) {
        val local = InetAddress.getByName("127.0.0.1")
        val dir = XrayConfigFactory.prepareRules(targetContext)
        ServerSocket(0, 8, local).use { direct ->
            ServerSocket(0, 8, local).use { proxy ->
                direct.soTimeout = 3500
                proxy.soTimeout = 3500
                for (split in listOf(true, false)) {
                    val config = org.json.JSONObject(XrayConfigFactory.build(node, 99, if (split) dir else null))
                    val port = ServerSocket(0, 1, local).use { it.localPort }
                    val inbound = org.json.JSONObject().put("tag", "vpn").put("protocol", "socks")
                        .put("listen", "127.0.0.1").put("port", port)
                    config.put("inbounds", org.json.JSONArray().put(inbound))
                    // 保留真实路由判断，仅替换出站目的地。
                    val outs = config.getJSONArray("outbounds")
                    for (i in 0 until outs.length()) {
                        val tag = outs.getJSONObject(i).getString("tag")
                        if (tag == "dns-out") continue
                        val sink = if (tag == "proxy") proxy else direct
                        val settings = org.json.JSONObject().put("redirect", "127.0.0.1:${sink.localPort}")
                        outs.put(i, org.json.JSONObject().put("protocol", "freedom").put("tag", tag).put("settings", settings))
                    }
                    try {
                        NativeXrayBridge.start(config.toString())
                        for (host in listOf("www.baidu.com", "223.5.5.5", "192.168.1.2", "www.google.com", "1.1.1.1")) {
                            val sink = if (split && host !in setOf("www.google.com", "1.1.1.1")) direct else proxy
                            java.net.Socket(local, port).use { client ->
                                client.soTimeout = 3500
                                val stream = client.getOutputStream()
                                val input = DataInputStream(client.getInputStream())
                                stream.write(byteArrayOf(5, 1, 0))
                                check(input.readUnsignedShort() == 0x0500)
                                val address = if (host.first().isDigit()) byteArrayOf(1) + InetAddress.getByName(host).address
                                    else byteArrayOf(3, host.length.toByte()) + host.toByteArray()
                                stream.write(byteArrayOf(5, 1, 0) + address + byteArrayOf(0, 80))
                                check(input.readUnsignedShort() == 0x0500)
                                stream.write(42)
                                sink.accept().use { it.soTimeout = 3500; check(it.getInputStream().read() == 42) }
                            }
                        }
                    } finally { NativeXrayBridge.stop() }
                }
            }
        }
    }

    /** 本地服务模拟对端，检查代理认证、目标地址和双向数据传递。 */
    private fun verifyProxy(item: com.kai.shadowray.data.ProxyNode) {
        val local = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 1, local).use { server ->
            server.soTimeout = 5000
            val draft = com.kai.shadowray.data.NodeDraft(item)
            val node = draft.build(draft.initial + ("port" to server.localPort.toString()))
            com.kai.shadowray.xray.ProtocolSession.open(targetContext,node).use { session ->
                val port = ServerSocket(0,1,local).use { it.localPort }
                val inbound = org.json.JSONObject().put("protocol","socks").put("listen","127.0.0.1").put("port",port)
                val config = org.json.JSONObject().put("inbounds",org.json.JSONArray().put(inbound))
                    .put("outbounds",org.json.JSONArray().put(session.outbound))
                fun DataInputStream.bytes(size: Int) = ByteArray(size).also { readFully(it) }
                try {
                    NativeXrayBridge.start(config.toString())
                    java.net.Socket(local,port).use { client ->
                        client.soTimeout = 5000
                        val out = client.getOutputStream()
                        val input = DataInputStream(client.getInputStream())
                        out.write(byteArrayOf(5,1,0))
                        check(input.readUnsignedShort() == 0x0500)
                        // 使用固定的 IPv4 目的地址和端口，便于逐字节核对请求。
                        val destination = byteArrayOf(1,1,1,1,1,1,-69)
                        out.write(byteArrayOf(5,1,0) + destination)
                        check(input.readUnsignedShort() == 0x0500)
                        input.bytes(8)
                        out.write(42)
                        server.accept().use { remote ->
                            remote.soTimeout = 5000
                            val request = DataInputStream(remote.getInputStream())
                            val reply = remote.getOutputStream()
                            when (node.protocol) {
                                "http" -> {
                                    val headers = StringBuilder()
                                    while (!headers.endsWith("\r\n\r\n") && headers.length < 4096)
                                        headers.append(request.readUnsignedByte().toChar())
                                    check(headers.startsWith("CONNECT 1.1.1.1:443 "))
                                    check(headers.contains("Proxy-Authorization: Basic dTpw",true))
                                    reply.write("HTTP/1.1 200 OK\r\n\r\n".toByteArray())
                                }
                                "socks" -> {
                                    check(request.read() == 5 && 2.toByte() in request.bytes(request.read()))
                                    reply.write(byteArrayOf(5,2))
                                    check(request.bytes(5).contentEquals(byteArrayOf(1,1,117,1,112)))
                                    reply.write(byteArrayOf(1,0))
                                    check(request.bytes(10).contentEquals(byteArrayOf(5,1,0) + destination))
                                    reply.write(byteArrayOf(5,0,0) + destination)
                                }
                                "ssr" -> {
                                    // 模拟 origin、plain 和 aes-128-ctr 的组合，仅用于 SSR 互通测试。
                                    val key = java.security.MessageDigest.getInstance("MD5").digest("secret".toByteArray())
                                    fun crypt(mode: Int, iv: ByteArray, bytes: ByteArray): ByteArray {
                                        val cipher = javax.crypto.Cipher.getInstance("AES/CTR/NoPadding")
                                        cipher.init(mode,javax.crypto.spec.SecretKeySpec(key,"AES"),javax.crypto.spec.IvParameterSpec(iv))
                                        return cipher.doFinal(bytes)
                                    }
                                    check(crypt(2,request.bytes(16),request.bytes(8)).contentEquals(destination + 42.toByte()))
                                    val iv = ByteArray(16) { it.toByte() }
                                    reply.write(iv + crypt(1,iv,byteArrayOf(43)))
                                }
                            }
                            if (node.protocol != "ssr") {
                                check(request.read() == 42)
                                reply.write(43)
                            }
                            check(input.read() == 43)
                        }
                    }
                } finally { NativeXrayBridge.stop() }
            }
        }
    }

    /** 通过模拟网卡完成 TCP 握手，并核对回环服务端收到的载荷。 */
    private fun testTcp(peer: ParcelFileDescriptor, server: ServerSocket) {
        val fd = peer.fileDescriptor
        fun send(seq: Int, ack: Int, flags: Int, payload: ByteArray = byteArrayOf()) {
            val packet = java.nio.ByteBuffer.allocate(40 + payload.size)
            packet.putInt(0x45000000 + packet.capacity()).putInt(0x00100000).putInt(0x40060000)
                .putInt(0x0a0a0002).putInt(0x01010101)
                .putShort(30001).putShort(80).putInt(seq).putInt(ack)
                .putShort((0x5000 + flags).toShort()).putShort(32000).putInt(0).put(payload)
            /** 累加十六位字并折叠进位，用于构造有效的 IP 和 TCP 校验和。 */
            fun checksum(start: Int, end: Int, seed: Int = 0): Short {
                var n = seed
                for (i in start until end step 2) n += packet.getShort(i).toInt() and 65535
                while (n > 65535) n = (n and 65535) + (n ushr 16)
                return n.inv().toShort()
            }
            packet.putShort(10, checksum(0, 20))
            packet.putShort(36, checksum(12, packet.capacity(), 26 + payload.size))
            Os.write(fd, packet.array(), 0, packet.capacity())
        }
        /** 设置轮询超时，防止核心未返回数据时测试无限等待。 */
        fun receive(): java.nio.ByteBuffer {
            val poll = StructPollfd().apply { this.fd = peer.fileDescriptor; events = OsConstants.POLLIN.toShort() }
            check(Os.poll(arrayOf(poll), 5000) > 0)
            val data = ByteArray(1500)
            return java.nio.ByteBuffer.wrap(data, 0, Os.read(fd, data, 0, data.size))
        }
        send(100, 0, 2)
        val syn = receive()
        check(syn.getInt(28) == 101 && syn[33].toInt() and 18 == 18)
        val ack = syn.getInt(24) + 1
        send(101, ack, 16)
        send(101, ack, 24, "ping".toByteArray())
        server.accept().use { socket ->
            socket.soTimeout = 5000
            val input = DataInputStream(socket.getInputStream())
            input.readFully(ByteArray(17))
            input.readFully(ByteArray(input.readUnsignedByte()))
            check(input.readUnsignedByte() == 1 && input.readUnsignedShort() == 80)
            check(input.readUnsignedByte() == 1 && input.readInt() == 0x01010101)
            check(input.readInt() == 0x70696e67)
            socket.getOutputStream().write(byteArrayOf(0, 0) + "pong".toByteArray())
            repeat(5) {
                val reply = receive()
                val offset = 20 + ((reply[32].toInt() and 0xf0) ushr 2)
                if (reply.limit() >= offset + 4) {
                    check(reply.getInt(offset) == 0x706f6e67)
                    send(105, ack + 4, 16)
                    return
                }
            }
            error("Missing TCP response")
        }
    }
}
