package com.messages.adskit

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.view.View
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/** No-host-code startup ads: Firebase IDs, consent, app-open and bottom adaptive banner. */
class AutomaticAdsProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context?.applicationContext as? Application ?: return false
        val appId = runCatching {
            app.packageManager.getApplicationInfo(app.packageName, 128).metaData
                ?.getString("com.google.android.gms.ads.APPLICATION_ID")
        }.getOrNull()
        if (appId == null || !Regex("ca-app-pub-[0-9]{16}~[0-9]{10}").matches(appId)) return true
        val enabled = runCatching {
            app.packageManager.getApplicationInfo(app.packageName, 128).metaData
                ?.getBoolean("com.messages.adskit.AUTO_START", true) ?: true
        }.getOrDefault(true)
        if (!enabled) return true
        AutomaticAdsRuntime.start(app)
        return true
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?): Int = 0
}

private object AutomaticAdsRuntime : Application.ActivityLifecycleCallbacks {
    private lateinit var app: Application
    private val handler = Handler(Looper.getMainLooper())
    private val remote by lazy { FirebaseRemoteConfig.getInstance() }
    private var configured = false
    private var consentBusy = false
    private var sdkReady = false
    private var foreground = 0
    private var current: Activity? = null
    private var appOpen: AppOpenAd? = null
    private var banner: AdView? = null
    private var bannerHost: FrameLayout? = null
    private var nativeAd: NativeAd? = null
    private var interstitial: InterstitialAd? = null
    private var visited = false
    private var lastAppOpenAt = 0L
    private var launchNumber = 0

    private fun excluded(activity: Activity): Boolean = runCatching {
        activity.packageManager.getActivityInfo(android.content.ComponentName(activity, activity.javaClass), 128)
            .metaData?.getBoolean("com.messages.adskit.EXCLUDE", false) == true
    }.getOrDefault(false)

    fun start(application: Application) {
        if (::app.isInitialized) return
        app = application
        application.registerActivityLifecycleCallbacks(this)
        runCatching {
            remote.setDefaultsAsync(mapOf(
                "app_open_id" to "", "interstitial_id" to "", "banner_id" to "", "native_id" to "",
                "interstitial_every_launches" to 0L,
            ))
            remote.setConfigSettingsAsync(FirebaseRemoteConfigSettings.Builder()
                .setMinimumFetchIntervalInSeconds(3600).build())
            remote.fetchAndActivate().addOnCompleteListener {
                configured = true
                current?.let(::requestConsent)
            }
            remote.addOnConfigUpdateListener(object : com.google.firebase.remoteconfig.ConfigUpdateListener {
                override fun onUpdate(update: com.google.firebase.remoteconfig.ConfigUpdate) {
                    remote.activate().addOnCompleteListener { current?.let(::reload) }
                }
                override fun onError(error: com.google.firebase.remoteconfig.FirebaseRemoteConfigException) = Unit
            })
        }.onFailure { configured = true }
    }

    private fun requestConsent(activity: Activity) {
        if (consentBusy || !configured || activity.isFinishing || activity.isDestroyed) return
        consentBusy = true
        val info = UserMessagingPlatform.getConsentInformation(activity.applicationContext)
        info.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
            if (activity.isFinishing || activity.isDestroyed) { consentBusy = false; return@requestConsentInfoUpdate }
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                consentBusy = false
                if (info.canRequestAds()) initializeSdk(activity)
            }
        }, {
            consentBusy = false
            if (info.canRequestAds()) initializeSdk(activity)
        })
    }

    private fun initializeSdk(activity: Activity) {
        if (sdkReady) { loadFor(activity); return }
        MobileAds.initialize(app) { handler.post { sdkReady = true; loadFor(activity) } }
    }

    private fun unit(key: String): String? = runCatching { AdConfig.value(remote, key)?.trim()?.takeIf { it.isNotEmpty() } }.getOrNull()

    private fun loadFor(activity: Activity) {
        if (activity !== current || activity.isFinishing || activity.isDestroyed) return
        unit("banner_id")?.let { id ->
            val root = activity.window.decorView as? ViewGroup
            if (root != null && banner == null) {
                val host = FrameLayout(activity)
                val widthDp = (activity.resources.displayMetrics.widthPixels / activity.resources.displayMetrics.density).toInt().coerceAtLeast(1)
                val ad = AdView(activity).apply {
                    adUnitId = id
                    setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp))
                    loadAd(AdRequest.Builder().build())
                }
                host.addView(ad, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
                root.addView(host, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
                banner = ad
                bannerHost = host
            }
        }
        if (unit("banner_id") == null) unit("native_id")?.let { id -> loadNative(activity, id) }
        maybeLoadInterstitial(activity)
        val id = unit("app_open_id") ?: return
        AppOpenAd.load(app, id, AdRequest.Builder().build(), object : AppOpenAd.AppOpenAdLoadCallback() {
            override fun onAdLoaded(ad: AppOpenAd) {
                appOpen = ad
                if (foreground > 0 && (!visited || System.currentTimeMillis() - lastAppOpenAt > 30 * 60 * 1000L)) showAppOpen()
            }
            override fun onAdFailedToLoad(error: LoadAdError) { appOpen = null }
        })
    }

    private fun loadNative(activity: Activity, id: String) {
        if (nativeAd != null || activity !== current) return
        val root = activity.window.decorView as? ViewGroup ?: return
        val loader = AdLoader.Builder(activity, id).forNativeAd { ad ->
            if (activity !== current || activity.isFinishing || activity.isDestroyed) { ad.destroy(); return@forNativeAd }
            nativeAd?.destroy(); nativeAd = ad
            val host = bannerHost ?: FrameLayout(activity).also { frame ->
                root.addView(frame, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)); bannerHost = frame
            }
            val panel = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(16, 8, 16, 8)
                setBackgroundColor(0xFFF4F4F4.toInt())
            }
            val nativeView = NativeAdView(activity)
            val headline = TextView(activity).apply { textSize = 16f; setTextColor(0xFF202124.toInt()) }
            val body = TextView(activity).apply { textSize = 13f; setTextColor(0xFF444444.toInt()) }
            val action = Button(activity)
            headline.text = ad.headline
            body.text = ad.body.orEmpty()
            body.visibility = if (ad.body.isNullOrBlank()) View.GONE else View.VISIBLE
            action.text = ad.callToAction.orEmpty()
            action.visibility = if (ad.callToAction.isNullOrBlank()) View.GONE else View.VISIBLE
            nativeView.headlineView = headline
            nativeView.bodyView = body
            nativeView.callToActionView = action
            nativeView.addView(panel)
            panel.addView(headline)
            panel.addView(body)
            panel.addView(action)
            nativeView.setNativeAd(ad)
            host.removeAllViews()
            host.addView(nativeView)
        }.withAdListener(object : com.google.android.gms.ads.AdListener() {
            override fun onAdFailedToLoad(error: LoadAdError) = Unit
        }).build()
        loader.loadAd(AdRequest.Builder().build())
    }

    private fun maybeLoadInterstitial(activity: Activity) {
        val id = unit("interstitial_id") ?: return
        val every = runCatching { AdConfig.value(remote, "interstitial_every_launches")?.toIntOrNull() ?: 0 }.getOrDefault(0)
        if (every <= 0) return
        if (launchNumber <= 0 || launchNumber % every != 0) return
        InterstitialAd.load(activity, id, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) {
                interstitial = ad
                if (activity === current && !activity.isFinishing && !activity.isDestroyed) {
                    interstitial = null
                    ad.show(activity)
                }
            }
            override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null }
        })
    }

    private fun showAppOpen() {
        val activity = current ?: return
        val ad = appOpen ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        appOpen = null
        visited = true
        lastAppOpenAt = System.currentTimeMillis()
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { loadFor(activity) }
            override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) { loadFor(activity) }
        }
        runCatching { ad.show(activity) }.onFailure { loadFor(activity) }
    }

    private fun reload(activity: Activity) {
        banner?.destroy(); banner = null
        (bannerHost?.parent as? ViewGroup)?.removeView(bannerHost)
        bannerHost = null
        appOpen = null
        nativeAd?.destroy(); nativeAd = null
        interstitial = null
        loadFor(activity)
    }

    override fun onActivityStarted(activity: Activity) {
        if (excluded(activity)) return
        if (foreground == 0) {
            val prefs = app.getSharedPreferences("reusable_ads_kit", 0)
            launchNumber = prefs.getInt("launch_count", 0) + 1
            prefs.edit().putInt("launch_count", launchNumber).apply()
        }
        foreground++
        current = activity
    }
    override fun onActivityResumed(activity: Activity) {
        if (excluded(activity)) return
        current = activity
        if (configured) requestConsent(activity)
    }
    override fun onActivityStopped(activity: Activity) {
        if (excluded(activity)) return
        foreground = (foreground - 1).coerceAtLeast(0)
        if (current === activity && foreground == 0) current = null
    }
    override fun onActivityCreated(activity: Activity, state: android.os.Bundle?) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: android.os.Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
