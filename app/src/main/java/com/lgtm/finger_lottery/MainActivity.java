package com.lgtm.finger_lottery;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.os.LocaleListCompat;
import androidx.core.splashscreen.SplashScreen;
import androidx.core.widget.NestedScrollView;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdView;
import com.google.android.ump.ConsentInformation;
import com.google.android.ump.ConsentRequestParameters;
import com.google.android.ump.UserMessagingPlatform;

public class MainActivity extends AppCompatActivity {
    private static final long MIN_SPLASH_DURATION_MS = 2_000;
    private static final String PREFS = "finger_lottery_settings";
    private static final String PREF_TARGET = "target_count";
    private static final String PREF_LANGUAGE = "language";
    private static final String PREF_GUIDE_SHOWN = "guide_shown";

    private int targetCount = 1;
    private String languageTag = "ko";
    private Context languageContext;
    private NeonLotteryView lotteryView;
    private FrameLayout activeAdContainer;
    private NativeAd activeNativeAd;
    private TextView firstRunPrivacyOptions;
    private ConsentInformation consentInformation;
    private boolean privacyOptionsRequired;
    private boolean consentFlowFinished;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        long splashStartTime = SystemClock.uptimeMillis();
        SplashScreen splashScreen = SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        splashScreen.setKeepOnScreenCondition(() ->
                SystemClock.uptimeMillis() - splashStartTime < MIN_SPLASH_DURATION_MS);

        SharedPreferences preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        targetCount = preferences.getInt(PREF_TARGET, 1);
        boolean hasSelectedLanguage = preferences.contains(PREF_LANGUAGE);
        boolean showFirstRunGuide = !preferences.getBoolean(PREF_GUIDE_SHOWN, false);
        boolean showStartupAd = hasSelectedLanguage || showFirstRunGuide;
        languageTag = AppLanguage.find(preferences.getString(PREF_LANGUAGE, "ko")).tag;
        if (hasSelectedLanguage) applyStoredLanguage();
        languageContext = AppLanguage.localizedContext(this, languageTag);
        configureSystemBars();

        consentInformation = UserMessagingPlatform.getConsentInformation(this);
        if (hasSelectedLanguage) {
            if (showFirstRunGuide) {
                showFirstRunGuideScreen(preferences);
            } else {
                showMainScreen(preferences);
            }
            requestConsentThenStart(showStartupAd);
        } else {
            showInitialLanguageScreen(preferences);
            if (showFirstRunGuide) preloadAdWhileLanguageSelectionIsVisible();
        }
    }

    @Override
    protected void onDestroy() {
        destroyCurrentNativeAd();
        super.onDestroy();
    }

    private void applyStoredLanguage() {
        String appLanguageTag = AppCompatDelegate.getApplicationLocales().toLanguageTags();
        if (appLanguageTag.isEmpty()) {
            if (!"ko".equals(languageTag)) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTag));
            }
        } else if (!appLanguageTag.equalsIgnoreCase(languageTag)) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTag));
        }
    }

    private void requestConsentThenStart(boolean showStartupAd) {
        ConsentRequestParameters parameters = new ConsentRequestParameters.Builder().build();
        FingerLotteryApplication ads = (FingerLotteryApplication) getApplication();
        consentInformation.requestConsentInfoUpdate(
                this,
                parameters,
                () -> {
                    updatePrivacyOptionsRequirement();
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(this, formError -> {
                        updatePrivacyOptionsRequirement();
                        continueAfterConsent(showStartupAd);
                    });
                },
                requestError -> {
                    updatePrivacyOptionsRequirement();
                    continueAfterConsent(showStartupAd);
                });
        // UMP retains the prior session's consent decision. Start preparing
        // the ad now so it can be shown as soon as the consent flow completes.
        if (consentInformation.canRequestAds()) {
            ads.setAdsAllowed(true);
        }
    }

    private void preloadAdWhileLanguageSelectionIsVisible() {
        ConsentRequestParameters parameters = new ConsentRequestParameters.Builder().build();
        consentInformation.requestConsentInfoUpdate(
                this,
                parameters,
                () -> {
                    updatePrivacyOptionsRequirement();
                    preloadStartupAdIfAllowed();
                },
                requestError -> preloadStartupAdIfAllowed());
    }

    private void preloadStartupAdIfAllowed() {
        if (!consentInformation.canRequestAds()) return;
        FingerLotteryApplication ads = (FingerLotteryApplication) getApplication();
        ads.setAdsAllowed(true);
        ads.preloadStartupNativeAd();
    }

    private void continueAfterConsent(boolean showStartupAd) {
        if (consentFlowFinished || isFinishing() || isDestroyed()) return;
        consentFlowFinished = true;
        boolean canRequestAds = consentInformation.canRequestAds();
        FingerLotteryApplication ads = (FingerLotteryApplication) getApplication();
        ads.setAdsAllowed(canRequestAds);
        if (showStartupAd && activeAdContainer != null) {
            if (canRequestAds) {
                ads.loadStartupNativeAd(this, this::showAdInSlot);
            } else {
                showAdInSlot(null);
            }
        }
    }

    private void updatePrivacyOptionsRequirement() {
        privacyOptionsRequired = consentInformation.getPrivacyOptionsRequirementStatus()
                == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED;
        if (firstRunPrivacyOptions != null) {
            firstRunPrivacyOptions.setVisibility(privacyOptionsRequired ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void showPrivacyOptions() {
        if (consentInformation == null) return;
        UserMessagingPlatform.showPrivacyOptionsForm(this, formError -> {
            updatePrivacyOptionsRequirement();
            boolean canRequestAds = consentInformation.canRequestAds();
            ((FingerLotteryApplication) getApplication()).setAdsAllowed(canRequestAds);
        });
    }

    private void showMainScreen(SharedPreferences preferences) {
        showMainScreen(preferences, null);
    }

    private void showMainScreen(SharedPreferences preferences, NativeAd startingAd) {
        if (isFinishing() || isDestroyed()) return;
        lotteryView = new NeonLotteryView(this, new NeonLotteryView.Listener() {
            @Override
            public void onEditCountRequested() {
                showCountSheet();
            }

            @Override
            public void onHelpRequested() {
                showGuideSheet(false);
            }

            @Override
            public void onLanguageRequested() {
                showLanguageSheet(preferences);
            }
        });
        lotteryView.setTargetCount(targetCount);
        lotteryView.setLanguage(languageTag, languageContext);
        lotteryView.setPadding(0, 0, 0, 0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF05070B);
        root.addView(lotteryView, new LinearLayout.LayoutParams(-1, 0, 1));

        activeAdContainer = new FrameLayout(this);
        activeAdContainer.setBackground(roundRect(0xFF11151D, 14));
        activeAdContainer.setClipToOutline(true);
        LinearLayout.LayoutParams adParams = new LinearLayout.LayoutParams(-1, dp(96));
        adParams.setMargins(dp(12), dp(4), dp(12), dp(6));
        root.addView(activeAdContainer, adParams);
        addAdPlaceholder(activeAdContainer, true);

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
        if (startingAd != null) showAdInSlot(startingAd);
    }

    private void showInitialLanguageScreen(SharedPreferences preferences) {
        if (isFinishing() || isDestroyed()) return;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(18), dp(24), dp(24));
        root.setBackgroundColor(0xFF05070B);

        TextView title = addText(root, "Choose your language", 25,
                Color.WHITE, true, 0, 0, 0, 7);
        title.setLineSpacing(dp(2), 1f);
        addText(root, "Select a language to continue.", 14,
                0xFF969DAC, false, 0, 0, 0, 18);

        NestedScrollView scroll = new NestedScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(true);
        LinearLayout options = new LinearLayout(this);
        options.setOrientation(LinearLayout.VERTICAL);
        java.util.ArrayList<TextView> rows = new java.util.ArrayList<>();
        final String[] selectedTag = {null};
        final TextView[] continueButtonRef = {null};

        for (AppLanguage.Option option : AppLanguage.OPTIONS) {
            TextView row = new TextView(this);
            row.setText(option.label);
            row.setTextColor(0xFFE8EAF0);
            row.setTextSize(15);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            row.setPadding(dp(16), 0, dp(16), 0);
            row.setBackground(roundRect(0xFF191E28, 12));
            row.setContentDescription(option.label);
            row.setFocusable(true);
            row.setClickable(true);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(50));
            rowParams.bottomMargin = dp(6);
            options.addView(row, rowParams);
            rows.add(row);
            row.setOnClickListener(v -> {
                selectedTag[0] = option.tag;
                for (int i = 0; i < AppLanguage.OPTIONS.size(); i++) {
                    boolean selected = AppLanguage.OPTIONS.get(i).tag.equals(selectedTag[0]);
                    TextView optionRow = rows.get(i);
                    optionRow.setText((selected ? "✓  " : "")
                            + AppLanguage.OPTIONS.get(i).label);
                    optionRow.setTextColor(selected ? 0xFF9AFBDE : 0xFFE8EAF0);
                    optionRow.setBackground(roundRect(selected ? 0xFF1B2928 : 0xFF191E28, 12));
                    optionRow.setSelected(selected);
                    optionRow.setContentDescription(AppLanguage.OPTIONS.get(i).label
                            + (selected ? ", selected" : ""));
                }
                if (continueButtonRef[0] != null) {
                    continueButtonRef[0].setEnabled(true);
                    continueButtonRef[0].setAlpha(1f);
                }
            });
        }
        scroll.addView(options);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView continueButton = actionButton("Continue");
        continueButton.setEnabled(false);
        continueButton.setAlpha(0.45f);
        continueButtonRef[0] = continueButton;
        LinearLayout.LayoutParams continueParams = new LinearLayout.LayoutParams(-1, dp(54));
        continueParams.topMargin = dp(14);
        root.addView(continueButton, continueParams);
        continueButton.setOnClickListener(v -> {
            if (selectedTag[0] == null) return;
            String chosenTag = selectedTag[0];
            preferences.edit().putString(PREF_LANGUAGE, chosenTag).apply();
            String currentTag = AppCompatDelegate.getApplicationLocales().toLanguageTags();
            if (currentTag.equalsIgnoreCase(chosenTag)) {
                languageTag = chosenTag;
                languageContext = AppLanguage.localizedContext(this, languageTag);
                if (preferences.getBoolean(PREF_GUIDE_SHOWN, false)) {
                    showMainScreen(preferences);
                } else {
                    showFirstRunGuideScreen(preferences);
                }
                requestConsentThenStart(true);
            } else {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(chosenTag));
            }
        });

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left + dp(24), bars.top + dp(18),
                    bars.right + dp(24), bars.bottom + dp(24));
            return WindowInsetsCompat.CONSUMED;
        });
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
    }

    private void showFirstRunGuideScreen(SharedPreferences preferences) {
        if (isFinishing() || isDestroyed()) return;
        destroyCurrentNativeAd();
        activeAdContainer = null;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(18), dp(24), dp(24));
        root.setBackgroundColor(0xFF05070B);

        NestedScrollView scroll = new NestedScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        addText(content, text(R.string.guide_title), 25, Color.WHITE, true, 0, 0, 0, 7);
        addText(content, text(R.string.guide_intro), 14, 0xFF969DAC, false, 0, 0, 0, 22);
        addGuideStep(content, "01", text(R.string.guide_step1_title), text(R.string.guide_step1_detail));
        addGuideStep(content, "02", text(R.string.guide_step2_title), text(R.string.guide_step2_detail));
        addGuideStep(content, "03", text(R.string.guide_step3_title), text(R.string.guide_step3_detail));

        activeAdContainer = new FrameLayout(this);
        activeAdContainer.setBackground(roundRect(0xFF191E28, 16));
        activeAdContainer.setClipToOutline(true);
        LinearLayout.LayoutParams adParams = new LinearLayout.LayoutParams(-1, dp(96));
        adParams.topMargin = dp(10);
        content.addView(activeAdContainer, adParams);
        addAdPlaceholder(activeAdContainer, true);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        firstRunPrivacyOptions = actionButton(text(R.string.privacy_options));
        firstRunPrivacyOptions.setVisibility(privacyOptionsRequired ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams privacyParams = new LinearLayout.LayoutParams(-1, dp(48));
        privacyParams.topMargin = dp(8);
        root.addView(firstRunPrivacyOptions, privacyParams);
        firstRunPrivacyOptions.setOnClickListener(v -> showPrivacyOptions());

        TextView start = actionButton(text(R.string.start));
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(-1, dp(54));
        startParams.topMargin = dp(10);
        root.addView(start, startParams);
        start.setOnClickListener(v -> {
            preferences.edit().putBoolean(PREF_GUIDE_SHOWN, true).apply();
            firstRunPrivacyOptions = null;
            NativeAd startingAd = activeNativeAd;
            activeNativeAd = null;
            if (activeAdContainer != null) activeAdContainer.removeAllViews();
            activeAdContainer = null;
            showMainScreen(preferences, startingAd);
        });

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left + dp(24), bars.top + dp(18),
                    bars.right + dp(24), bars.bottom + dp(24));
            return WindowInsetsCompat.CONSUMED;
        });
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
    }

    private void addAdPlaceholder(FrameLayout container, boolean compact) {
        LinearLayout placeholder = new LinearLayout(this);
        placeholder.setOrientation(compact ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        placeholder.setGravity(compact ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        placeholder.setPadding(dp(14), dp(12), dp(14), dp(12));
        TextView adLabel = addText(placeholder, "Ad", 11, 0xFF9AFBDE, true, 0, 0, 0,
                compact ? 0 : 12);
        if (compact) adLabel.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        adLabel.setBackground(roundRect(0xFF25332F, 4));
        adLabel.setPadding(dp(7), dp(3), dp(7), dp(3));
        View placeholderShape = new View(this);
        placeholderShape.setBackground(roundRect(0xFF252B36, compact ? 6 : 10));
        LinearLayout.LayoutParams shapeParams = compact
                ? new LinearLayout.LayoutParams(0, dp(44), 1)
                : new LinearLayout.LayoutParams(-1, 0, 1);
        if (compact) {
            shapeParams.setMargins(dp(12), 0, 0, 0);
        } else {
            shapeParams.topMargin = dp(12);
        }
        placeholder.addView(placeholderShape, shapeParams);
        container.addView(placeholder, new FrameLayout.LayoutParams(-1, -1));
    }

    private void showAdInSlot(NativeAd ad) {
        if (ad == null) return;
        if (activeAdContainer == null || isFinishing() || isDestroyed()) {
            ad.destroy();
            return;
        }
        destroyCurrentNativeAd();
        activeNativeAd = ad;
        activeAdContainer.removeAllViews();
        NativeAdView adView = NativeAdCard.createCompact(this, ad);
        activeAdContainer.addView(adView, new FrameLayout.LayoutParams(-1, -1));
    }

    private void destroyCurrentNativeAd() {
        if (activeNativeAd != null) {
            activeNativeAd.destroy();
            activeNativeAd = null;
        }
    }

    private void configureSystemBars() {
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.rgb(5, 7, 11));
        window.setNavigationBarColor(Color.rgb(5, 7, 11));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.setNavigationBarContrastEnforced(false);
            window.setStatusBarContrastEnforced(false);
        }
        window.getDecorView().setSystemUiVisibility(0);
    }

    private void showCountSheet() {
        final int[] draft = {targetCount};
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        LinearLayout content = sheetContainer(this);
        addGrabber(content);
        addText(content, text(R.string.count_title), 23, Color.WHITE, true, 0, 5, 0, 18);

        LinearLayout picker = new LinearLayout(this);
        picker.setGravity(Gravity.CENTER);
        picker.setOrientation(LinearLayout.HORIZONTAL);

        TextView minus = pickerButton("−");
        TextView number = pickerNumber(draft[0]);
        TextView plus = pickerButton("+");
        picker.addView(minus, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout.LayoutParams numberParams = new LinearLayout.LayoutParams(0, dp(72), 1);
        picker.addView(number, numberParams);
        picker.addView(plus, new LinearLayout.LayoutParams(dp(56), dp(56)));
        content.addView(picker, new LinearLayout.LayoutParams(-1, dp(78)));

        addText(content, text(R.string.count_max), 12, 0xFF777F8D, false,
                0, 8, 0, 24).setGravity(Gravity.CENTER);

        minus.setOnClickListener(v -> {
            draft[0] = Math.max(1, draft[0] - 1);
            number.setText(String.format(java.util.Locale.KOREA, "%02d", draft[0]));
            number.setContentDescription(text(R.string.selected_count, draft[0]));
            minus.setAlpha(draft[0] == 1 ? 0.42f : 1f);
        });
        plus.setOnClickListener(v -> {
            draft[0] = Math.min(20, draft[0] + 1);
            number.setText(String.format(java.util.Locale.KOREA, "%02d", draft[0]));
            number.setContentDescription(text(R.string.selected_count, draft[0]));
            plus.setAlpha(draft[0] == 20 ? 0.42f : 1f);
        });

        TextView confirm = actionButton(text(R.string.apply));
        content.addView(confirm, new LinearLayout.LayoutParams(-1, dp(54)));
        confirm.setOnClickListener(v -> {
            targetCount = draft[0];
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt(PREF_TARGET, targetCount).apply();
            lotteryView.setTargetCount(targetCount);
            dialog.dismiss();
        });
        dialog.setContentView(content);
        dialog.show();
        clearBottomSheetOuterBackground(dialog);
    }

    private void showGuideSheet(boolean firstRun) {
        if (isFinishing() || isDestroyed()) return;
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        LinearLayout content = sheetContainer(this);
        addGrabber(content);
        addText(content, text(R.string.guide_title), 23, Color.WHITE, true, 0, 5, 0, 7);
        addText(content, text(R.string.guide_intro), 14, 0xFF969DAC, false, 0, 0, 0, 23);

        addGuideStep(content, "01", text(R.string.guide_step1_title), text(R.string.guide_step1_detail));
        addGuideStep(content, "02", text(R.string.guide_step2_title), text(R.string.guide_step2_detail));
        addGuideStep(content, "03", text(R.string.guide_step3_title), text(R.string.guide_step3_detail));

        if (privacyOptionsRequired) {
            TextView privacyOptions = actionButton(text(R.string.privacy_options));
            privacyOptions.setContentDescription(text(R.string.privacy_options));
            LinearLayout.LayoutParams privacyParams = new LinearLayout.LayoutParams(-1, dp(48));
            privacyParams.topMargin = dp(8);
            content.addView(privacyOptions, privacyParams);
            privacyOptions.setOnClickListener(v -> showPrivacyOptions());
        }

        TextView action = actionButton(text(firstRun ? R.string.start : R.string.back));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(-1, dp(54));
        actionParams.topMargin = dp(25);
        content.addView(action, actionParams);
        action.setOnClickListener(v -> {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(PREF_GUIDE_SHOWN, true).apply();
            dialog.dismiss();
        });
        dialog.setContentView(content);
        dialog.show();
        clearBottomSheetOuterBackground(dialog);
    }

    private void showLanguageSheet(SharedPreferences preferences) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        LinearLayout content = sheetContainer(this);
        addGrabber(content);
        addText(content, text(R.string.language_sheet_title), 23, Color.WHITE, true, 0, 5, 0, 5);
        addText(content, text(R.string.language_sheet_description), 14, 0xFF969DAC, false,
                0, 0, 0, 16);

        NestedScrollView scroll = new NestedScrollView(languageContext);
        scroll.setFillViewport(true);
        scroll.setNestedScrollingEnabled(true);
        scroll.setVerticalScrollBarEnabled(true);
        LinearLayout options = new LinearLayout(languageContext);
        options.setOrientation(LinearLayout.VERTICAL);
        for (AppLanguage.Option option : AppLanguage.OPTIONS) {
            boolean selected = option.tag.equals(languageTag);
            TextView row = new TextView(languageContext);
            row.setText((selected ? "✓  " : "") + option.label);
            row.setTextColor(selected ? 0xFF9AFBDE : 0xFFE8EAF0);
            row.setTextSize(15);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), 0, dp(16), 0);
            row.setBackground(roundRect(selected ? 0xFF1B2928 : 0xFF191E28, 12));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, dp(48));
            rowParams.bottomMargin = dp(6);
            options.addView(row, rowParams);
            row.setOnClickListener(v -> {
                languageTag = option.tag;
                preferences.edit().putString(PREF_LANGUAGE, languageTag).apply();
                dialog.dismiss();
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTag));
            });
        }
        scroll.addView(options);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, dp(420)));
        dialog.setContentView(content);
        dialog.show();
        clearBottomSheetOuterBackground(dialog);
    }

    @NonNull
    private void clearBottomSheetOuterBackground(BottomSheetDialog dialog) {
        View bottomSheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (bottomSheet != null) {
            bottomSheet.setBackgroundColor(Color.BLACK);
            ViewCompat.setBackgroundTintList(bottomSheet, android.content.res.ColorStateList.valueOf(Color.BLACK));
        }
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().getDecorView().setBackgroundColor(Color.TRANSPARENT);
        }
    }

    private LinearLayout sheetContainer(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(24), dp(12), dp(24), dp(28));
        layout.setLayoutDirection(languageContext == null ? View.LAYOUT_DIRECTION_LTR
                : languageContext.getResources().getConfiguration().getLayoutDirection());
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFF11151D);
        background.setCornerRadii(new float[]{dp(24), dp(24), dp(24), dp(24), 0, 0, 0, 0});
        layout.setBackground(background);
        layout.setClipToOutline(true);
        return layout;
    }

    private void addGrabber(LinearLayout layout) {
        View grabber = new View(this);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xFF3A404C);
        shape.setCornerRadius(dp(4));
        grabber.setBackground(shape);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(38), dp(4));
        params.gravity = Gravity.CENTER_HORIZONTAL;
        params.bottomMargin = dp(23);
        layout.addView(grabber, params);
    }

    private void addGuideStep(LinearLayout parent, String index, String title, String detail) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(11), dp(14), dp(11));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFF191E28);
        background.setCornerRadius(dp(16));
        row.setBackground(background);

        TextView badge = new TextView(this);
        badge.setText(index);
        badge.setTextColor(0xFF8E83FF);
        badge.setTextSize(12);
        badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        badge.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(0x223F46FF);
        badgeBg.setCornerRadius(dp(12));
        badge.setBackground(badgeBg);
        row.addView(badge, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(12), 0, 0, 0);
        TextView titleView = addText(copy, title, 14, 0xFFF1F2F5, true, 0, 0, 0, 3);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        addText(copy, detail, 12, 0xFF858D9B, false, 0, 0, 0, 0);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(8);
        parent.addView(row, rowParams);
    }

    private TextView addText(LinearLayout parent, String text, int size, int color, boolean bold,
                             int left, int top, int right, int bottom) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(bold ? "sans-serif" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        parent.addView(view, params);
        return view;
    }

    private TextView pickerButton(String symbol) {
        TextView view = new TextView(this);
        view.setText(symbol);
        view.setTextSize(26);
        view.setTextColor(0xFFE8EAF0);
        view.setGravity(Gravity.CENTER);
        view.setBackground(roundRect(0xFF202632, 18));
        view.setContentDescription(symbol.equals("+")
                ? text(R.string.add_one) : text(R.string.remove_one));
        return view;
    }

    private TextView pickerNumber(int value) {
        TextView view = new TextView(this);
        view.setText(String.format(java.util.Locale.KOREA, "%02d", value));
        view.setTextColor(Color.WHITE);
        view.setTextSize(38);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setContentDescription(text(R.string.selected_count, value));
        return view;
    }

    private TextView actionButton(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(0xFF080B10);
        view.setTextSize(15);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setBackground(roundRect(0xFF9AFBDE, 16));
        return view;
    }

    private GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radiusDp));
        return background;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String text(int stringId) {
        return languageContext.getString(stringId);
    }

    private String text(int stringId, int value) {
        return languageContext.getString(stringId, value);
    }
}
