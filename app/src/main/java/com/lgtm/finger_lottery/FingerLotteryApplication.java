package com.lgtm.finger_lottery;

import android.app.Activity;
import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;

import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.LoadAdError;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.nativead.NativeAd;

import java.util.function.Consumer;

/** Initializes Mobile Ads after consent and delivers ads for the welcome screen. */
public final class FingerLotteryApplication extends Application {
    private static final String TAG = "FingerLotteryAds";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean adsAllowed;
    private boolean isInitializingSdk;
    private boolean isSdkInitialized;
    private boolean isLoadingAd;
    private boolean startupPending;
    private NativeAd preloadedStartupAd;
    private Activity startupActivity;
    private Consumer<NativeAd> startupCallback;

    @Override
    public void onCreate() {
        super.onCreate();
    }

    public void setAdsAllowed(boolean allowed) {
        adsAllowed = allowed;
        if (allowed) {
            initializeSdk();
        } else {
            if (preloadedStartupAd != null) {
                preloadedStartupAd.destroy();
                preloadedStartupAd = null;
            }
            if (startupPending) finishStartup(null);
        }
    }

    public void preloadStartupNativeAd() {
        if (!adsAllowed) return;
        initializeSdk();
        loadNativeAdIfReady();
    }

    public void loadStartupNativeAd(@NonNull Activity activity,
                                    @NonNull Consumer<NativeAd> onLoaded) {
        if (!adsAllowed || !isActivityUsable(activity)) {
            onLoaded.accept(null);
            return;
        }
        startupActivity = activity;
        startupCallback = onLoaded;
        startupPending = true;
        if (preloadedStartupAd != null) {
            NativeAd ad = preloadedStartupAd;
            preloadedStartupAd = null;
            finishStartup(ad);
            return;
        }
        initializeSdk();
        loadNativeAdIfReady();
    }

    private void initializeSdk() {
        if (!adsAllowed || isSdkInitialized || isInitializingSdk) return;
        isInitializingSdk = true;
        new Thread(() -> MobileAds.initialize(this, status -> {
            isInitializingSdk = false;
            isSdkInitialized = true;
            if (startupPending) loadNativeAdIfReady();
        }), "mobile-ads-init").start();
    }

    private void loadNativeAdIfReady() {
        if (!adsAllowed || !isSdkInitialized || isLoadingAd || preloadedStartupAd != null) return;
        isLoadingAd = true;
        AdLoader loader = new AdLoader.Builder(this, getString(R.string.admob_native_ad_unit_id))
                .forNativeAd(ad -> {
                    isLoadingAd = false;
                    if (!adsAllowed) {
                        ad.destroy();
                        return;
                    }
                    if (!startupPending || !isActivityUsable(startupActivity)) {
                        preloadedStartupAd = ad;
                        if (startupPending) finishStartup(null);
                        return;
                    }
                    finishStartup(ad);
                })
                .withAdListener(new com.google.android.gms.ads.AdListener() {
                    @Override
                    public void onAdFailedToLoad(@NonNull LoadAdError error) {
                        Log.d(TAG, "Native ad failed to load: " + error.getMessage());
                        isLoadingAd = false;
                        if (startupPending) finishStartup(null);
                    }
                })
                .build();
        loader.loadAd(new AdRequest.Builder().build());
    }

    private boolean isActivityUsable(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed();
    }

    private void finishStartup(NativeAd ad) {
        if (!startupPending) return;
        startupPending = false;
        startupActivity = null;
        Consumer<NativeAd> callback = startupCallback;
        startupCallback = null;
        if (callback != null) {
            mainHandler.post(() -> callback.accept(ad));
        } else if (ad != null) {
            ad.destroy();
        }
    }
}
