package com.kai.shadowray.ads

import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.nativead.AdChoicesView
import com.google.android.gms.ads.nativead.MediaView
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.kai.shadowray.R

/** 在 Compose 内托管 SDK 要求的原生广告视图。 */
@Composable
internal fun NativeAdCard(ad: NativeAd, modifier: Modifier = Modifier) {
    key(ad) {
        AndroidView(
            modifier = modifier
                .clip(RoundedCornerShape(16.dp))
                .background(colorResource(R.color.shadow_surface)),
            factory = { context ->
                val parent = FrameLayout(context)
                val view = LayoutInflater.from(context)
                    .inflate(R.layout.native_ad_card, parent, false) as NativeAdView
                view.bind(ad)
                view
            },
            onRelease = NativeAdView::destroy,
        )
    }
}

/** 先绑定各素材对应的视图，再将整条广告交给 SDK。 */
private fun NativeAdView.bind(ad: NativeAd) {
    adChoicesView = findViewById<AdChoicesView>(R.id.native_ad_choices)
    val headline = findViewById<TextView>(R.id.native_ad_headline)
    headline.text = ad.headline
    headlineView = headline
    advertiserView = optionalText(R.id.native_ad_advertiser, ad.advertiser)
    bodyView = optionalText(R.id.native_ad_body, ad.body)
    callToActionView = optionalText(R.id.native_ad_cta, ad.callToAction)

    val icon = findViewById<ImageView>(R.id.native_ad_icon)
    icon.setImageDrawable(ad.icon?.drawable)
    icon.visibility = if (ad.icon == null) View.GONE else View.VISIBLE
    iconView = icon

    val media = findViewById<MediaView>(R.id.native_ad_media)
    mediaView = media
    val content = ad.mediaContent
    // 缺少媒体素材时隐藏占位区域。
    if (content == null) {
        media.visibility = View.GONE
    } else {
        media.setMediaContent(content)
        media.setImageScaleType(ImageView.ScaleType.FIT_CENTER)
    }
    setNativeAd(ad)
}

/** 可选文本没有内容时收起对应控件。 */
private fun NativeAdView.optionalText(id: Int, value: String?): TextView =
    findViewById<TextView>(id).apply {
        text = value
        visibility = if (value.isNullOrBlank()) View.GONE else View.VISIBLE
    }
