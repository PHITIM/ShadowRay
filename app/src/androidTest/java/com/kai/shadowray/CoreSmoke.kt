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

// An isolated round trip. No VPN permission, user profile changes or external network.
class CoreSmoke : Instrumentation() {
    private var checkSelected = false
    private var tunnelTest = false
    override fun onCreate(arguments: Bundle?) {
        checkSelected = arguments?.getString("checkSelected") == "true"
        tunnelTest = arguments?.getString("tunnelTest") == "true"
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            result.putString("version", NativeXrayBridge.version())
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
            if (checkSelected) {
                val store = com.kai.shadowray.data.ProfileStore(targetContext)
                val selected = store.selectedId()
                val node = store.loadNodes().single { it.id == selected }
                result.putString("probe", NativeXrayBridge.checkOutbound(node.outbound).message)
                finish(Activity.RESULT_OK, result)
                return
            }
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5000
                val id = "c651ed5d-521c-4c03-a3db-f33a18e51c34"
                val link = "vless://$id@127.0.0.1:${server.localPort}?encryption=none&security=none&type=tcp#Tokyo"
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
                val links = listOf(qr, "vmess://${encode(vm)}", "trojan://trpass@r2.example:443?sni=r2.example",
                    "ss://${encode("aes-128-gcm:pw")}@r3.example:8389", "vless://invalid")
                val protocols = SubscriptionParser.parse(encode(links.joinToString("\n"))).map { it.protocol }.toSet()
                result.putString("protocols", protocols.joinToString())
                check(protocols == com.kai.shadowray.data.ProxyNode.protocols)
                verifyRoutes(node)
                result.putString("routes", "split CN/domain/LAN/proxy and global passed")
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
                                // Keep the mock destination outside the VPN resolver routing rule.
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

    // Use two loopback sinks to observe real routing decisions without contacting the test destinations.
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

    private fun testTcp(peer: ParcelFileDescriptor, server: ServerSocket) {
        val fd = peer.fileDescriptor
        fun send(seq: Int, ack: Int, flags: Int, payload: ByteArray = byteArrayOf()) {
            val packet = java.nio.ByteBuffer.allocate(40 + payload.size)
            packet.putInt(0x45000000 + packet.capacity()).putInt(0x00100000).putInt(0x40060000)
                .putInt(0x0a0a0002).putInt(0x01010101)
                .putShort(30001).putShort(80).putInt(seq).putInt(ack)
                .putShort((0x5000 + flags).toShort()).putShort(32000).putInt(0).put(payload)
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
