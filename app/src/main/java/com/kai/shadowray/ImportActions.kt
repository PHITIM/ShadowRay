package com.kai.shadowray

import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.kai.shadowray.ui.*
import android.content.ClipboardManager
import com.kai.shadowray.data.QuickImport
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 相册图片和自动化测试共用同一套二维码解码流程。 */
object QrDecoder {
    fun decode(bitmap: Bitmap): String {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        // 同时尝试原图和反色图，兼容深色背景的二维码。
        for (image in listOf(source, source.invert())) {
            try {
                return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(image)),
                    mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")).text
            } catch (_: ReaderException) { /* 继续尝试反色图。 */ }
        }
        error("No QR code")
    }
}

/** 扫码、图片和剪贴板直接导入。只有主动选择手动输入时才展示编辑框。 */
@Composable
fun ImportActions(enabled: Boolean, onImport: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<String?>(null) }
    var asProxy by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun importNow(value: String?) {
        if (value.isNullOrBlank()) message("未识别到二维码，请使用清晰的原图")
        else onImport(QuickImport.prepare(value))
    }
    // 仅在用户点击时读取一次纯文本，避免后台读取或打开剪贴板中的文件 URI。
    fun paste() {
        val text = runCatching {
            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
            clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        }.getOrNull()
        if (text.isNullOrBlank()) message("剪贴板中没有可导入的文本")
        else importNow(text)
    }
    // 通过系统文件选择器读取用户选中的单对端 WireGuard 配置。
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            reading = true
            val data = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        // 额外读取一个字符，用于区分刚好达到上限与超长输入。
                        val buffer = CharArray(65537)
                        var size = 0
                        while (size < buffer.size) {
                            val n = reader.read(buffer, size, buffer.size - size)
                            if (n < 0) break
                            size += n
                        }
                        require(size <= 65536)
                        String(buffer,0,size).trim().removePrefix("\uFEFF").trim()
                    }
                }.getOrNull()
            }
            reading = false
            if (data != null && data.startsWith("[Interface]",true)) {
                draft = null
                onImport(data)
            }
            else message("请选择 64 KB 以内的 WireGuard 配置文件")
        }
    }
    // 区分用户取消和相机权限缺失，后者提示可从相册导入。
    val camera = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) importNow(result.contents)
        else if (result.originalIntent?.getBooleanExtra("MISSING_CAMERA_PERMISSION", false) == true)
            message("相机权限未开启，也可从图片识别")
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            reading = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    // 限制最长边并使用软件位图，便于解码器直接读取像素。
                    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val longest = maxOf(info.size.width, info.size.height)
                        decoder.setTargetSampleSize((longest + 2047) / 2048)
                    }
                    try { QrDecoder.decode(bitmap) } finally { bitmap.recycle() }
                }.getOrNull()
            }
            reading = false
            importNow(result)
        }
    }
    val active = enabled && !reading
    Glass(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val options = listOf(ShadowRayIcons.Scan to "扫码",
                ShadowRayIcons.Image to if (reading) "识别中" else "图片",
                ShadowRayIcons.Clipboard to "剪贴板",
                ShadowRayIcons.Download to "手动")
            options.forEachIndexed { index, (icon, label) ->
                if (index > 0) VerticalDivider(Modifier.height(32.dp), color = Color.White.copy(.16f))
                Column(Modifier.weight(1f).clickable(enabled = active) {
                    when (index) {
                        0 -> camera.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setOrientationLocked(false).setPrompt("将节点二维码放入框内").setBeepEnabled(false))
                        1 -> gallery.launch("image/*")
                        2 -> paste()
                        else -> { asProxy = false; draft = "" }
                    }
                }.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, null, Modifier.size(25.dp), tint = if (active) Ice else Pearl.copy(.65f))
                    Spacer(Modifier.height(7.dp))
                    Text(label, fontSize = 13.sp, color = if (active) Color.White else Pearl.copy(.7f))
                }
            }
        }
    }
    draft?.let { value ->
        // 单条 HTTPS 地址可能是订阅，也可能是代理，允许用户修改判断。
        val https = value.trim().startsWith("https://") && !value.trim().contains('\n')
        AlertDialog(onDismissRequest = { draft = null }, title = { Text("手动导入") },
            properties = androidx.compose.ui.window.DialogProperties(securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn),
            text = {
                Column {
                    Text("可粘贴分享链接、Base64 或单对端 WireGuard 配置。", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value, { draft = it; asProxy = QuickImport.isProxy(it.trim()) }, modifier = Modifier.fillMaxWidth(),
                        minLines = 2, maxLines = 5, placeholder = { Text("分享链接或 HTTPS 订阅地址") })
                    if (https) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(checked = asProxy, onCheckedChange = { asProxy = it })
                            Text(if (asProxy) "  作为 HTTPS 代理" else "  确认后访问订阅地址", fontSize = 13.sp)
                        }
                    } else TextButton(enabled = !reading, onClick = { filePicker.launch("*/*") }) {
                        Text("选择 WireGuard .conf 文件")
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = active && value.isNotBlank(), onClick = {
                    draft = null
                    onImport(QuickImport.prepare(value, https && asProxy))
                }) { Text("导入") }
            },
            dismissButton = { TextButton(onClick = { draft = null }) { Text("取消") } })
    }
}
