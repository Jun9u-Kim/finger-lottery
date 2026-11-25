package com.lgtm.finger_lottery;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdView;

/** Builds a compact native ad card shared by the welcome and home screens. */
final class NativeAdCard {
    private NativeAdCard() { }

    @NonNull
    static NativeAdView createCompact(@NonNull Activity activity, @NonNull NativeAd ad) {
        NativeAdView adView = new NativeAdView(activity);
        adView.setBackground(roundRect(0xFF191E28, dp(activity, 14)));
        adView.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));

        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        adView.addView(row, new android.view.ViewGroup.LayoutParams(-1, -1));

        LinearLayout copy = new LinearLayout(activity);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, -2, 1f);
        copyParams.rightMargin = dp(activity, 10);
        row.addView(copy, copyParams);

        TextView attribution = new TextView(activity);
        attribution.setText("Ad");
        attribution.setTextColor(0xFF080B10);
        attribution.setTextSize(10);
        attribution.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        attribution.setGravity(Gravity.CENTER);
        attribution.setPadding(dp(activity, 6), dp(activity, 2), dp(activity, 6), dp(activity, 2));
        attribution.setBackground(roundRect(0xFF9AFBDE, dp(activity, 4)));
        copy.addView(attribution, new LinearLayout.LayoutParams(-2, -2));

        TextView headline = new TextView(activity);
        headline.setText(ad.getHeadline());
        headline.setTextColor(Color.WHITE);
        headline.setTextSize(13);
        headline.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        headline.setMaxLines(1);
        LinearLayout.LayoutParams headlineParams = new LinearLayout.LayoutParams(-1, -2);
        headlineParams.topMargin = dp(activity, 3);
        copy.addView(headline, headlineParams);
        adView.setHeadlineView(headline);

        if (ad.getBody() != null && !ad.getBody().isEmpty()) {
            TextView body = new TextView(activity);
            body.setText(ad.getBody());
            body.setTextColor(0xFFD4D8E0);
            body.setTextSize(11);
            body.setMaxLines(1);
            copy.addView(body, new LinearLayout.LayoutParams(-1, -2));
            adView.setBodyView(body);
        }

        if (ad.getCallToAction() != null && !ad.getCallToAction().isEmpty()) {
            Button callToAction = new Button(activity);
            callToAction.setText(ad.getCallToAction());
            callToAction.setAllCaps(false);
            row.addView(callToAction, new LinearLayout.LayoutParams(dp(activity, 88), dp(activity, 44)));
            adView.setCallToActionView(callToAction);
        }

        adView.setNativeAd(ad);
        return adView;
    }

    private static GradientDrawable roundRect(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private static int dp(Activity activity, float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
