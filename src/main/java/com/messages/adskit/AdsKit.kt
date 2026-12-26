package com.messages.adskit

import android.app.Activity
import android.content.Context
import android.widget.FrameLayout
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/** Small AdMob entry point. Call initialize once from Application.onCreate(). */
object AdsKit {
    fun initialize(context: Context, complete: () -> Unit = {}) {
        MobileAds.initialize(context.applicationContext) { complete() }
    }

    /** Requests consent before any ad request; call again after consent if ads are permitted. */
    fun requestConsent(activity: Activity, complete: (canRequestAds: Boolean) -> Unit) {
        val info = UserMessagingPlatform.getConsentInformation(activity.applicationContext)
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) {
                    complete(info.canRequestAds())
                }
            },
            { complete(info.canRequestAds()) },
        )
    }

    fun showPrivacyOptions(activity: Activity, complete: (success: Boolean) -> Unit = {}) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error -> complete(error == null) }
    }

    /** Adds an adaptive banner to the supplied host. The host owns/destroys the returned view. */
    fun loadBanner(activity: Activity, host: FrameLayout, adUnitId: String): AdView {
        val width = (host.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels)
            .let { (it / activity.resources.displayMetrics.density).toInt().coerceAtLeast(1) }
        val view = AdView(activity).apply {
            this.adUnitId = adUnitId
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, width))
        }
        host.removeAllViews()
        host.addView(view, FrameLayout.LayoutParams(-1, -2))
        view.loadAd(AdRequest.Builder().build())
        return view
    }

    fun loadInterstitial(context: Context, adUnitId: String, callback: InterstitialAdLoadCallback) {
        InterstitialAd.load(context, adUnitId, AdRequest.Builder().build(), callback)
    }
}
