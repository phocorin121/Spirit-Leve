package com.redif.levelpro

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Ads wiring. Consent (UMP) first, then AdMob init, then banner + a preloaded interstitial.
 * The interstitial is only shown if it is already loaded, so there is never a delayed full-screen ad.
 */
object Ads {
    /** true once consent allows ads and the SDK is initialised (banner waits for this). */
    var ready by mutableStateOf(false)
        private set

    private var initialized = false
    private var interstitial: InterstitialAd? = null
    private var loading = false
    private var lastShown = 0L
    private var saves = 0

    private const val COOLDOWN_MS = 120_000L // at least 2 minutes between full-screen ads
    private const val EVERY_N_SAVES = 3      // and only on every 3rd saved record

    fun start(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(activity, ConsentRequestParameters.Builder().build(), {
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { initIfAllowed(activity) }
        }, { initIfAllowed(activity) })
        initIfAllowed(activity) // returning users who already gave consent
    }

    private fun initIfAllowed(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        if (initialized || !info.canRequestAds()) return
        initialized = true
        MobileAds.initialize(activity.applicationContext) {
            ready = true
            loadInterstitial(activity.applicationContext)
        }
    }

    private fun loadInterstitial(context: Context) {
        if (loading || interstitial != null) return
        loading = true
        InterstitialAd.load(context, BuildConfig.INTERSTITIAL_ID, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad; loading = false }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null; loading = false }
            })
    }

    /** Call after a record was saved. Shows a full-screen ad only if one is already preloaded. */
    fun onRecordSaved(activity: Activity) {
        saves++
        val now = SystemClock.elapsedRealtime()
        if (saves % EVERY_N_SAVES != 0) return
        if (lastShown != 0L && now - lastShown < COOLDOWN_MS) return
        val ad = interstitial ?: return
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { interstitial = null; loadInterstitial(activity.applicationContext) }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { interstitial = null; loadInterstitial(activity.applicationContext) }
        }
        lastShown = now
        ad.show(activity)
    }

    fun privacyOptionsRequired(context: Context): Boolean =
        UserMessagingPlatform.getConsentInformation(context).privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { }
    }
}
