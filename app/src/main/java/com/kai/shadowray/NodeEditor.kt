package com.kai.shadowray

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.kai.shadowray.data.NodeDraft
import com.kai.shadowray.data.ProxyNode
import kotlinx.coroutines.*

@Composable
fun NodeEditor(node: ProxyNode, save: (ProxyNode) -> String?, dismiss: () -> Unit) {
    val draft = remember(node) { NodeDraft(node) }
    val fields = remember(node) { mutableStateMapOf<String, String>().apply { putAll(draft.initial) } }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reveal by remember { mutableStateOf(false) }
    @Composable fun field(key: String, label: String, secret: Boolean = false) {
        OutlinedTextField(value = fields[key].orEmpty(), onValueChange = { fields[key] = it; error = null },
            label = { Text(label) }, singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = when {
                key == "port" -> KeyboardType.Number
                secret -> KeyboardType.Password
                else -> KeyboardType.Text
            }),
            visualTransformation = if (secret && !reveal) PasswordVisualTransformation() else VisualTransformation.None)
    }
    @Composable fun choice(key: String, title: String, options: List<String>) {
        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { expanded = true }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
                Text("$title  ·  ${fields[key]}  ▾")
            }
            DropdownMenu(expanded, { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = {
                        fields[key] = option
                        expanded = false
                        error = null
                    })
                }
            }
        }
    }
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = { if (!saving) dismiss() },
        title = { Text("编辑 ${node.protocol.uppercase()} 节点") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 510.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                field("name", "节点名称")
                field("address", "服务器地址")
                field("port", "端口")
                when (node.protocol) {
                    "vless", "vmess" -> {
                        field("auth.id", "用户 ID / UUID", true)
                        if (node.protocol == "vless") {
                            field("auth.encryption", "加密方式 · encryption")
                            field("auth.flow", "流控 · flow")
                        } else field("auth.security", "加密方式")
                    }
                    else -> {
                        field("auth.password", "密码", true)
                        if (node.protocol == "shadowsocks") field("auth.method", "加密方式")
                    }
                }
                TextButton(onClick = { reveal = !reveal }) { Text(if (reveal) "隐藏凭据" else "显示凭据") }
                choice("network", "传输协议", listOf("raw", "ws", "grpc", "xhttp", "httpupgrade", "kcp"))
                when (val net = fields["network"]) {
                    "raw" -> Text("raw 即 TCP", style = MaterialTheme.typography.bodySmall)
                    "ws", "httpupgrade", "xhttp" -> {
                        field("$net.host", "Host")
                        field("$net.path", "路径")
                        if (net == "xhttp") field("$net.mode", "模式")
                    }
                    "grpc" -> {
                        field("grpc.serviceName", "服务名")
                        field("grpc.authority", "Authority")
                        choice("grpc.multiMode", "多路模式", listOf("true", "false"))
                    }
                    "kcp" -> { field("kcp.mtu", "MTU"); field("kcp.tti", "TTI") }
                }
                choice("security", "传输安全", listOf("none", "tls", "reality"))
                val security = fields["security"]
                if (security == "tls" || security == "reality") {
                    field("$security.serverName", "服务器名称 · SNI")
                    field("$security.fingerprint", "客户端指纹 · fp")
                    if (security == "tls") {
                        field("tls.alpn", "ALPN（逗号分隔）")
                        field("tls.pinnedPeerCertSha256", "证书 SHA-256")
                        field("tls.verifyPeerCertByName", "证书校验域名")
                    } else {
                        field("reality.password", "公钥 · pbk")
                        field("reality.shortId", "短 ID · sid")
                        field("reality.spiderX", "SpiderX · spx")
                        field("reality.mldsa65Verify", "ML-DSA-65 校验值")
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !saving) { Text("取消") } },
        confirmButton = {
            Column {
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                TextButton(enabled = !saving, onClick = {
                    val snapshot = fields.toMap()
                    saving = true
                    scope.launch {
                        val result = withContext(Dispatchers.Default) { runCatching { draft.build(snapshot) } }
                        saving = false
                        error = result.fold(save) {
                            if (it is IllegalArgumentException && it.message?.startsWith("请") == true ||
                                it.message?.startsWith("端口范围") == true || it.message?.startsWith("节点名称") == true)
                                it.message else "参数不兼容，请核对传输、安全和加密设置"
                        }
                        if (error == null) dismiss()
                    }
                }) { Text(if (saving) "校验中…" else "保存") }
            }
        }
    )
}
