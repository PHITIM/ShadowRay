package com.kai.shadowray.ads

import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.VideoOptions
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.kai.shadowray.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 集中管理广告同意流程和两个广告位，当前版本暂停请求。 */
internal class AdMobController(private val activity: ComponentActivity) : DefaultLifecycleObserver {
    private val consent = UserMessagingPlatform.getConsentInformation(activity)
    private val nodes = NativePlacement(BuildConfig.ADMOB_NODES_UNIT_ID)
    private val connection = NativePlacement(BuildConfig.ADMOB_CONNECTION_UNIT_ID)
    private val enabled = false // 隧道开发期间暂停广告请求
    private var overviewVisible = false
    private var nodesVisible = false
    private var requestedForNodesVisit = false
    private var consentUpdated = false
    private var requestedConsentForm = false
    private var showingForm = false
    private var sdkInitializing = false
    private var sdkReady = false
    private var destroyed = false

    val nodesAd: NativeAd? get() = nodes.ad
    val connectionAd: NativeAd? get() = connection.ad
    var privacyOptionsRequired by mutableStateOf(false)
        private set

    /** 先检查总开关，避免暂停期间启动广告请求流程。 */
    fun start() {
        if (!enabled) return
        activity.lifecycle.addObserver(this)
        consent.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                if (!destroyed) {
                    consentUpdated = true
                    updateConsent()
                    maybeShowInitialConsentForm()
                }
            },
            { if (!destroyed) updateConsent() },
        )
    }

    /** 回到前台后重新检查展示条件。 */
    override fun onResume(owner: LifecycleOwner) {
        maybeShowInitialConsentForm()
        maybeLoadNodesAd()
    }

    /** 离开节点页时清除本次访问标记，下次进入可重新判断。 */
    fun setNodesVisible(visible: Boolean) {
        nodesVisible = visible
        if (!visible) {
            requestedForNodesVisit = false
            return
        }
        maybeShowInitialConsentForm()
        maybeLoadNodesAd()
    }

    /** 收到启动指令后再调度广告，连接流程不等待广告加载。 */
    fun onVpnStartDispatched() {
        activity.lifecycleScope.launch(Dispatchers.Main) {
            if (overviewVisible && canLoadAds()) connection.load(replace = true)
        }
    }

    /** 离开概览时释放连接广告，避免跨页面保留。 */
    fun setOverviewVisible(visible: Boolean) {
        overviewVisible = visible
        if (!visible) connection.clear()
    }

    /** 由用户主动打开隐私选项，关闭后刷新授权状态。 */
    fun showPrivacyOptions(onFailure: () -> Unit) {
        if (!privacyOptionsRequired || !canShowForm()) return
        showingForm = true
        requestedForNodesVisit = false
        nodes.clear()
        connection.clear()
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (!destroyed) {
                showingForm = false
                updateConsent()
                if (error != null) onFailure()
            }
        }
    }

    /** 仅在节点页可见且需要授权时尝试展示首次同意表单。 */
    private fun maybeShowInitialConsentForm() {
        if (!nodesVisible || !consentUpdated || requestedConsentForm || !canShowForm()) return
        if (consent.consentStatus != ConsentInformation.ConsentStatus.REQUIRED) return
        requestedConsentForm = true
        showingForm = true
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
            if (!destroyed) {
                showingForm = false
                updateConsent()
            }
        }
    }

    /** 同意状态可能变化，先检查是否允许请求，再决定是否初始化 SDK。 */
    private fun updateConsent() {
        privacyOptionsRequired = consent.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (!consent.canRequestAds()) {
            nodes.clear()
            connection.clear()
            return
        }
        if (!sdkReady && !sdkInitializing) {
            sdkInitializing = true
            activity.lifecycleScope.launch(Dispatchers.IO) {
                MobileAds.initialize(activity.applicationContext) {
                    activity.runOnUiThread {
                        if (!destroyed) {
                            sdkReady = true
                            maybeLoadNodesAd()
                        }
                    }
                }
            }
        }
        maybeLoadNodesAd()
    }

    /** 同一次节点页访问只触发一次加载请求。 */
    private fun maybeLoadNodesAd() {
        if (!nodesVisible || requestedForNodesVisit || !canLoadAds()) return
        requestedForNodesVisit = true
        nodes.load(replace = false)
    }

    private fun canShowForm() = !destroyed && !showingForm && !activity.isFinishing &&
        activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun canLoadAds() = sdkReady && !destroyed && !showingForm && consent.canRequestAds()

    /** 页面销毁后让未完成的异步回调失效并释放广告资源。 */
    override fun onDestroy(owner: LifecycleOwner) {
        destroyed = true
        nodes.clear()
        connection.clear()
    }

    // 每个广告位单独维护缓存时间、加载状态和请求序号。
    private inner class NativePlacement(private val unitId: String) {
        var ad by mutableStateOf<NativeAd?>(null)
            private set
        private var loadedAt = 0L
        private var generation = 0L
        private var loading = false

        fun load(replace: Boolean) {
            if (loading) return
            // 非强制刷新时优先复用有效缓存。
            if (!replace && ad != null && SystemClock.elapsedRealtime() - loadedAt < NATIVE_AD_LIFETIME_MS) return
            clear()
            loading = true
            val request = generation
            try {
                AdLoader.Builder(activity, unitId)
                    .withNativeAdOptions(
                        NativeAdOptions.Builder()
                            .setVideoOptions(VideoOptions.Builder().setStartMuted(true).build())
                            .build(),
                    )
                    .forNativeAd { loaded ->
                        if (request == generation) loading = false
                        // 旧请求可能晚于清理操作返回，此时销毁结果而不更新界面。
                        if (request != generation || !canLoadAds()) {
                            loaded.destroy()
                            return@forNativeAd
                        }
                        loadedAt = SystemClock.elapsedRealtime()
                        ad = loaded
                    }
                    .withAdListener(object : AdListener() {
                        override fun onAdFailedToLoad(error: LoadAdError) {
                            if (generation == request) loading = false
                        }
                    })
                    .build()
                    .loadAd(AdRequest.Builder().build())
            } catch (error: RuntimeException) {
                loading = false
                Log.w("ShadowRayAds", "Could not request a native ad", error)
            }
        }

        /** 增加序号使旧回调失效，再释放当前持有的广告。 */
        fun clear() {
            generation++
            loading = false
            val previous = ad
            ad = null
            previous?.destroy()
        }
    }

    private companion object {
        const val NATIVE_AD_LIFETIME_MS = 60 * 60 * 1000L
    }
}
