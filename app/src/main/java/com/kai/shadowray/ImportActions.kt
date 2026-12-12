package com.kai.shadowray

import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import com.kai.shadowray.ui.*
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

object QrDecoder {
    fun decode(bitmap: Bitmap): String {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, pixels)
        for (image in listOf(source, source.invert())) {
            try {
                return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(image)),
                    mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8")).text
            } catch (_: ReaderException) { /* Try inverse contrast. */ }
        }
        error("No QR code")
    }
}

@Composable
fun ImportActions(enabled: Boolean, onImport: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    fun message(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun preview(value: String?) {
        if (value.isNullOrBlank()) message("未识别到二维码，请使用清晰的原图")
        else draft = value.trim()
    }
    val camera = rememberLauncherForActivityResult(ScanContract()) { result ->
        if (result.contents != null) preview(result.contents)
        else if (result.originalIntent?.getBooleanExtra("MISSING_CAMERA_PERMISSION", false) == true)
            message("相机权限未开启，也可从图片识别")
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            reading = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val longest = maxOf(info.size.width, info.size.height)
                        decoder.setTargetSampleSize((longest + 2047) / 2048)
                    }
                    try { QrDecoder.decode(bitmap) } finally { bitmap.recycle() }
                }.getOrNull()
            }
            reading = false
            preview(result)
        }
    }
    val active = enabled && !reading
    Glass(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val options = listOf(ShadowRayIcons.Scan to "扫码",
                ShadowRayIcons.Image to if (reading) "识别中" else "图片",
                ShadowRayIcons.Download to "链接 / 订阅")
            options.forEachIndexed { index, (icon, label) ->
                if (index > 0) VerticalDivider(Modifier.height(32.dp), color = Color.White.copy(.16f))
                Column(Modifier.weight(1f).clickable(enabled = active) {
                    when (index) {
                        0 -> camera.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setOrientationLocked(false).setPrompt("将节点二维码放入框内").setBeepEnabled(false))
                        1 -> gallery.launch("image/*")
                        else -> draft = ""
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
        AlertDialog(onDismissRequest = { draft = null }, title = { Text("导入节点") },
            text = {
                Column {
                    Text("仅导入可信来源。确认后会访问填写的 HTTPS 订阅地址。", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value, { draft = it }, modifier = Modifier.fillMaxWidth(),
                        minLines = 3, maxLines = 7, placeholder = { Text("分享链接、Base64 或 HTTPS 订阅地址") })
                }
            },
            confirmButton = {
                TextButton(enabled = active && value.isNotBlank(), onClick = { draft = null; onImport(value) }) { Text("确认导入") }
            },
            dismissButton = { TextButton(onClick = { draft = null }) { Text("取消") } })
    }
}
