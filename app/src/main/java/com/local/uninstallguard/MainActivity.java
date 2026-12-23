package com.local.uninstallguard;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Clean, zero-dependency, 100% offline UI for UninstallGuard (Easy Mode).
 * Supports Timer (minutes/hours/days/months/years), Accountability PIN, or Both.
 */
public class MainActivity extends Activity {

    private static final int COLOR_BG = Color.parseColor("#0B1120");
    private static final int COLOR_CARD = Color.parseColor("#131C31");
    private static final int COLOR_CARD_ALT = Color.parseColor("#1B2640");
    private static final int COLOR_BORDER = Color.parseColor("#283552");
    private static final int COLOR_TEXT = Color.parseColor("#F1F5F9");
    private static final int COLOR_MUTED = Color.parseColor("#94A3B8");
    private static final int COLOR_ACCENT = Color.parseColor("#10B981");
    private static final int COLOR_ACCENT_BG = Color.parseColor("#064E3B");
    private static final int COLOR_INDIGO = Color.parseColor("#6366F1");
    private static final int COLOR_DANGER = Color.parseColor("#EF4444");
    private static final int COLOR_DANGER_BG = Color.parseColor("#450A0A");
    private static final int COLOR_WARNING = Color.parseColor("#F59E0B");

    private static final long MIN_MS = 60L * 1000L;
    private static final long HOUR_MS = 60L * MIN_MS;
    private static final long DAY_MS = 24L * HOUR_MS;
    private static final long MONTH_MS = 30L * DAY_MS;
    private static final long YEAR_MS = 365L * DAY_MS;

    private static class AppEntry {
        final String packageName;
        final String label;
        final Drawable icon;

        AppEntry(String packageName, String label, Drawable icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }

    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private final List<AppEntry> allApps = new ArrayList<>();
    private final Map<String, String> pkgToLabel = new HashMap<>();

    // Dynamic UI references
    private TextView statusBadge;
    private LinearLayout lockedCard;
    private TextView countdownText;
    private TextView lockModeInfoText;
    private LinearLayout extendRow;
    private Button unlockPinBtn;

    private TextView adminStatusBadge;
    private Button adminActionBtn;
    private TextView accessStatusBadge;
    private Button accessActionBtn;
    private TextView protectedCountText;
    private TextView protectedSummaryText;

    private EditText searchInput;
    private LinearLayout appsListContainer;
    private EditText manualPkgInput;

    private LinearLayout startLockCard;
    private Button modeTimerBtn;
    private Button modePinBtn;
    private Button modeBothBtn;
    private LinearLayout durationSection;
    private EditText customAmountInput;
    private Spinner customUnitSpinner;
    private LinearLayout pinSection;
    private EditText pinInput;
    private EditText pinConfirmInput;
    private Button startLockBtn;
    private TextView blockLogText;

    private String selectedMode = GuardPrefs.MODE_BOTH;
    private String currentSearch = "";
    private boolean lastKnownLocked = false;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            refreshLockStateUI();
            timerHandler.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        loadInstalledApps();
        refreshAllUI();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAllUI();
        timerHandler.removeCallbacks(tickRunnable);
        timerHandler.post(tickRunnable);
    }

    @Override
    protected void onPause() {
        super.onPause();
        timerHandler.removeCallbacks(tickRunnable);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(COLOR_BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        final int padH = dp(16);
        final int padTopBase = dp(20);
        final int padBottomBase = dp(36);
        root.setPadding(padH, padTopBase, padH, padBottomBase);
        // Android 15 (targetSdk 35) enforces edge-to-edge: keep content clear of status & nav bars.
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int topInset;
            int bottomInset;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                topInset = bars.top;
                bottomInset = bars.bottom;
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            root.setPadding(padH, padTopBase + topInset, padH, padBottomBase + bottomInset);
            return insets;
        });
        scroll.addView(root);

        // 1. Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(16));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleCol.setLayoutParams(titleParams);

        TextView title = new TextView(this);
        title.setText("UninstallGuard");
        title.setTextColor(COLOR_TEXT);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(null, Typeface.BOLD);
        titleCol.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("v1.4.0 • OS-isolated • 100% offline • No Google logout");
        subtitle.setTextColor(COLOR_MUTED);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        titleCol.addView(subtitle);

        statusBadge = makeBadge("UNLOCKED", COLOR_ACCENT, COLOR_ACCENT_BG);
        header.addView(titleCol);
        header.addView(statusBadge);
        root.addView(header);

        // Strict Isolation Guarantee Card
        LinearLayout isoCard = makeCard(COLOR_ACCENT_BG, COLOR_ACCENT);
        TextView isoTitle = makeBodyText("Strict Isolation Enabled");
        isoTitle.setTextColor(Color.parseColor("#6EE7B7"));
        isoTitle.setTypeface(null, Typeface.BOLD);
        isoCard.addView(isoTitle);
        TextView isoBody = makeSmallText(
                "Android itself restricts this service to Settings and Package Installer only. "
                        + "Zero access to Meta Muse, WhatsApp, Chrome, banking, notifications, or internet. "
                        + "Only the exact apps you tick below (+ UninstallGuard) can trigger a lock.");
        isoBody.setTextColor(Color.parseColor("#D1FAE5"));
        isoCard.addView(isoBody);
        root.addView(isoCard, cardLayoutParams());

        // 2. Active Lock Card (shown when locked)
        lockedCard = makeCard(COLOR_DANGER_BG, Color.parseColor("#7F1D1D"));
        TextView lockedTitle = makeSectionTitle("Protection Lock Active");
        lockedTitle.setTextColor(Color.parseColor("#FCA5A5"));
        lockedCard.addView(lockedTitle);

        countdownText = new TextView(this);
        countdownText.setTextColor(Color.WHITE);
        countdownText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        countdownText.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        countdownText.setPadding(0, dp(6), 0, dp(4));
        lockedCard.addView(countdownText);

        lockModeInfoText = makeBodyText("");
        lockModeInfoText.setTextColor(Color.parseColor("#FECACA"));
        lockedCard.addView(lockModeInfoText);

        extendRow = new LinearLayout(this);
        extendRow.setOrientation(LinearLayout.HORIZONTAL);
        extendRow.setPadding(0, dp(12), 0, 0);

        Button plusDayBtn = makeButton("+1 Day", COLOR_CARD_ALT, COLOR_TEXT);
        plusDayBtn.setOnClickListener(v -> {
            GuardPrefs.extendLock(this, DAY_MS);
            Toast.makeText(this, "Extended lock by 1 day", Toast.LENGTH_SHORT).show();
            refreshLockStateUI();
        });
        LinearLayout.LayoutParams extParams = new LinearLayout.LayoutParams(
                0, dp(42), 1f);
        extParams.setMargins(0, 0, dp(6), 0);
        extendRow.addView(plusDayBtn, extParams);

        Button plusMonthBtn = makeButton("+1 Month", COLOR_CARD_ALT, COLOR_TEXT);
        plusMonthBtn.setOnClickListener(v -> {
            GuardPrefs.extendLock(this, MONTH_MS);
            Toast.makeText(this, "Extended lock by 1 month", Toast.LENGTH_SHORT).show();
            refreshLockStateUI();
        });
        LinearLayout.LayoutParams extParams2 = new LinearLayout.LayoutParams(
                0, dp(42), 1f);
        extParams2.setMargins(dp(6), 0, 0, 0);
        extendRow.addView(plusMonthBtn, extParams2);

        lockedCard.addView(extendRow);

        unlockPinBtn = makeButton("Unlock with PIN", COLOR_INDIGO, Color.WHITE);
        unlockPinBtn.setOnClickListener(v -> showPinUnlockDialog());
        LinearLayout.LayoutParams unlockParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        unlockParams.setMargins(0, dp(12), 0, 0);
        lockedCard.addView(unlockPinBtn, unlockParams);

        root.addView(lockedCard, cardLayoutParams());

        // 3. Setup Checklist Card
        LinearLayout setupCard = makeCard(COLOR_CARD, COLOR_BORDER);
        setupCard.addView(makeSectionTitle("1. Easy Mode Setup"));

        LinearLayout adminRow = new LinearLayout(this);
        adminRow.setOrientation(LinearLayout.HORIZONTAL);
        adminRow.setGravity(Gravity.CENTER_VERTICAL);
        adminRow.setPadding(0, dp(10), 0, dp(6));

        LinearLayout adminTextCol = new LinearLayout(this);
        adminTextCol.setOrientation(LinearLayout.VERTICAL);
        adminTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView adminLabel = makeBodyText("Device Admin");
        adminLabel.setTextColor(COLOR_TEXT);
        adminLabel.setTypeface(null, Typeface.BOLD);
        adminTextCol.addView(adminLabel);
        adminTextCol.addView(makeSmallText("Stops quick uninstall of UninstallGuard itself."));

        adminStatusBadge = makeBadge("OFF", COLOR_WARNING, COLOR_CARD_ALT);
        adminActionBtn = makeSmallButton("Enable");
        adminActionBtn.setOnClickListener(v -> openDeviceAdminSettings());
        adminRow.addView(adminTextCol);
        adminRow.addView(adminStatusBadge);
        addMarginStart(adminActionBtn, dp(8));
        adminRow.addView(adminActionBtn);
        setupCard.addView(adminRow);

        setupCard.addView(makeDivider());

        LinearLayout accessRow = new LinearLayout(this);
        accessRow.setOrientation(LinearLayout.HORIZONTAL);
        accessRow.setGravity(Gravity.CENTER_VERTICAL);
        accessRow.setPadding(0, dp(10), 0, dp(4));

        LinearLayout accessTextCol = new LinearLayout(this);
        accessTextCol.setOrientation(LinearLayout.VERTICAL);
        accessTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView accessLabel = makeBodyText("Accessibility Guard");
        accessLabel.setTextColor(COLOR_TEXT);
        accessLabel.setTypeface(null, Typeface.BOLD);
        accessTextCol.addView(accessLabel);
        accessTextCol.addView(makeSmallText("Kicks you home if you try to uninstall protected apps while locked."));

        accessStatusBadge = makeBadge("OFF", COLOR_WARNING, COLOR_CARD_ALT);
        accessActionBtn = makeSmallButton("Open");
        accessActionBtn.setOnClickListener(v -> openAccessibilitySettings());
        accessRow.addView(accessTextCol);
        accessRow.addView(accessStatusBadge);
        addMarginStart(accessActionBtn, dp(8));
        accessRow.addView(accessActionBtn);
        setupCard.addView(accessRow);

        TextView restrictedHint = makeSmallText(
                "Android 13+/14+/15+ tip: If Accessibility toggle is grayed out, open App Info → UninstallGuard → ⋮ menu → Allow restricted settings.");
        restrictedHint.setPadding(0, dp(6), 0, 0);
        setupCard.addView(restrictedHint);

        Button appInfoBtn = makeSmallButton("Open UninstallGuard App Info");
        appInfoBtn.setOnClickListener(v -> openOwnAppInfo());
        LinearLayout.LayoutParams infoBtnParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        infoBtnParams.setMargins(0, dp(8), 0, 0);
        setupCard.addView(appInfoBtn, infoBtnParams);

        root.addView(setupCard, cardLayoutParams());

        // 4. Protected Apps Card
        LinearLayout appsCard = makeCard(COLOR_CARD, COLOR_BORDER);
        LinearLayout appsHeader = new LinearLayout(this);
        appsHeader.setOrientation(LinearLayout.HORIZONTAL);
        appsHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView appsTitle = makeSectionTitle("2. Protected Apps");
        appsTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        appsHeader.addView(appsTitle);

        protectedCountText = makeBadge("0 selected", COLOR_ACCENT, COLOR_ACCENT_BG);
        appsHeader.addView(protectedCountText);
        appsCard.addView(appsHeader);

        appsCard.addView(makeSmallText(
                "Select BlockP (and any other blocker you want protected). While locked, you can add apps but cannot uncheck them."));

        protectedSummaryText = makeSmallText("Active list: UninstallGuard only");
        protectedSummaryText.setTextColor(Color.parseColor("#6EE7B7"));
        protectedSummaryText.setPadding(0, dp(4), 0, 0);
        appsCard.addView(protectedSummaryText);

        searchInput = makeEditText("Search apps (e.g. BlockP)...", InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        searchParams.setMargins(0, dp(10), 0, dp(8));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                currentSearch = s == null ? "" : s.toString().trim().toLowerCase(Locale.US);
                renderAppsList();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        appsCard.addView(searchInput, searchParams);

        ScrollView listScroll = new ScrollView(this);
        listScroll.setBackground(roundRect(COLOR_BG, dp(10), COLOR_BORDER));
        // Allow smooth vertical scrolling of the app list inside the outer ScrollView.
        listScroll.setOnTouchListener((v, event) -> {
            v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        LinearLayout.LayoutParams listScrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(230));
        appsListContainer = new LinearLayout(this);
        appsListContainer.setOrientation(LinearLayout.VERTICAL);
        appsListContainer.setPadding(dp(8), dp(6), dp(8), dp(6));
        listScroll.addView(appsListContainer);
        appsCard.addView(listScroll, listScrollParams);

        LinearLayout manualRow = new LinearLayout(this);
        manualRow.setOrientation(LinearLayout.HORIZONTAL);
        manualRow.setGravity(Gravity.CENTER_VERTICAL);
        manualRow.setPadding(0, dp(10), 0, 0);

        manualPkgInput = makeEditText("Or add package name (optional)", InputType.TYPE_CLASS_TEXT);
        manualPkgInput.setLayoutParams(new LinearLayout.LayoutParams(0, dp(42), 1f));
        Button addPkgBtn = makeSmallButton("Add");
        addPkgBtn.setOnClickListener(v -> addManualPackage());
        addMarginStart(addPkgBtn, dp(8));
        manualRow.addView(manualPkgInput);
        manualRow.addView(addPkgBtn);
        appsCard.addView(manualRow);

        root.addView(appsCard, cardLayoutParams());

        // 5. Start Lock Card (shown when unlocked)
        startLockCard = makeCard(COLOR_CARD, COLOR_BORDER);
        startLockCard.addView(makeSectionTitle("3. Start Protection Lock"));
        startLockCard.addView(makeSmallText("Choose how your lock can be ended: Timer, PIN, or Both together."));

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, dp(10), 0, dp(12));

        modeTimerBtn = makeModeChip("Timer Only", GuardPrefs.MODE_TIMER);
        modePinBtn = makeModeChip("PIN Only", GuardPrefs.MODE_PIN);
        modeBothBtn = makeModeChip("Timer + PIN", GuardPrefs.MODE_BOTH);

        LinearLayout.LayoutParams chipP1 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        chipP1.setMargins(0, 0, dp(4), 0);
        LinearLayout.LayoutParams chipP2 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        chipP2.setMargins(dp(2), 0, dp(2), 0);
        LinearLayout.LayoutParams chipP3 = new LinearLayout.LayoutParams(0, dp(38), 1f);
        chipP3.setMargins(dp(4), 0, 0, 0);
        modeRow.addView(modeTimerBtn, chipP1);
        modeRow.addView(modePinBtn, chipP2);
        modeRow.addView(modeBothBtn, chipP3);
        startLockCard.addView(modeRow);

        // Duration section
        durationSection = new LinearLayout(this);
        durationSection.setOrientation(LinearLayout.VERTICAL);
        durationSection.addView(makeBodyText("Duration (supports minutes, hours, days, months, or years):"));

        LinearLayout presetRow1 = makePresetRow(
                new String[]{"1 min (Test)", "1 hr", "1 day", "7 days"},
                new String[]{"1", "1", "1", "7"},
                new int[]{0, 1, 2, 2}
        );
        LinearLayout presetRow2 = makePresetRow(
                new String[]{"1 month", "3 months", "6 months", "1 year"},
                new String[]{"1", "3", "6", "1"},
                new int[]{3, 3, 3, 4}
        );
        durationSection.addView(presetRow1);
        durationSection.addView(presetRow2);

        LinearLayout customDurRow = new LinearLayout(this);
        customDurRow.setOrientation(LinearLayout.HORIZONTAL);
        customDurRow.setGravity(Gravity.CENTER_VERTICAL);
        customDurRow.setPadding(0, dp(8), 0, dp(10));

        customAmountInput = makeEditText("Amount", InputType.TYPE_CLASS_NUMBER);
        customAmountInput.setText("30");
        customAmountInput.setLayoutParams(new LinearLayout.LayoutParams(0, dp(44), 1f));

        customUnitSpinner = new Spinner(this);
        String[] units = new String[]{"Minutes", "Hours", "Days", "Months", "Years"};
        ArrayAdapter<String> unitAdapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_dropdown_item, units) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(COLOR_TEXT);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                return tv;
            }
        };
        customUnitSpinner.setAdapter(unitAdapter);
        customUnitSpinner.setSelection(2); // Default: Days
        customUnitSpinner.setBackground(roundRect(COLOR_CARD_ALT, dp(8), COLOR_BORDER));
        LinearLayout.LayoutParams spinnerParams = new LinearLayout.LayoutParams(0, dp(44), 1.3f);
        spinnerParams.setMargins(dp(8), 0, 0, 0);
        customUnitSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {}
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        customDurRow.addView(customAmountInput);
        customDurRow.addView(customUnitSpinner, spinnerParams);
        durationSection.addView(customDurRow);
        startLockCard.addView(durationSection);

        // PIN section
        pinSection = new LinearLayout(this);
        pinSection.setOrientation(LinearLayout.VERTICAL);
        pinSection.addView(makeBodyText("Accountability PIN (4–8 digits):"));

        pinInput = makeEditText("Enter PIN (e.g. 482910)",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        p1.setMargins(0, dp(6), 0, dp(8));
        pinSection.addView(pinInput, p1);

        pinConfirmInput = makeEditText("Confirm PIN",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        p2.setMargins(0, 0, 0, dp(6));
        pinSection.addView(pinConfirmInput, p2);

        TextView pinNote = makeSmallText(
                "Recommended for month/year locks: gives you a safe exit if you ever genuinely need to uninstall. Give the PIN to a trusted friend or store it somewhere inconvenient.");
        pinNote.setPadding(0, 0, 0, dp(10));
        pinSection.addView(pinNote);
        startLockCard.addView(pinSection);

        startLockBtn = makeButton("Start Protection Lock", COLOR_ACCENT, Color.parseColor("#042F2E"));
        startLockBtn.setTypeface(null, Typeface.BOLD);
        startLockBtn.setOnClickListener(v -> confirmAndStartLock());
        LinearLayout.LayoutParams startParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        startParams.setMargins(0, dp(6), 0, 0);
        startLockCard.addView(startLockBtn, startParams);

        root.addView(startLockCard, cardLayoutParams());

        // 6. Test Tip Card
        LinearLayout tipCard = makeCard(COLOR_CARD, COLOR_BORDER);
        tipCard.addView(makeSectionTitle("Quick Test First"));
        tipCard.addView(makeSmallText(
                "1) Turn on Device Admin & Accessibility Guard above.\n"
                        + "2) Check ONLY the app(s) you want protected (e.g., BlockP).\n"
                        + "3) Tap \"1 min (Test)\" + Start Protection Lock.\n"
                        + "4) Positive test: try uninstalling BlockP or opening its App Info — kicked to Home.\n"
                        + "5) Negative test: open Meta Muse, open Settings → Apps, or try uninstalling a different unlocked app — 100% unaffected!\n"
                        + "6) After 1 minute it unlocks cleanly."));
        root.addView(tipCard, cardLayoutParams());

        // 7. Local Decision Log Card (transparency: shows exact rule & app for every block)
        LinearLayout logCard = makeCard(COLOR_CARD, COLOR_BORDER);
        LinearLayout logHeader = new LinearLayout(this);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView logTitle = makeSectionTitle("Recent Block Log (Local Only)");
        logTitle.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        logHeader.addView(logTitle);
        Button clearLogBtn = makeSmallButton("Clear");
        clearLogBtn.setOnClickListener(v -> {
            GuardPrefs.clearBlockLog(this);
            refreshBlockLogUI();
            Toast.makeText(this, "Block log cleared", Toast.LENGTH_SHORT).show();
        });
        logHeader.addView(clearLogBtn);
        logCard.addView(logHeader);
        logCard.addView(makeSmallText("Last 20 blocked attempts (stored only on your phone — zero internet)."));

        blockLogText = makeSmallText("No blocks recorded yet.");
        blockLogText.setTypeface(Typeface.MONOSPACE);
        blockLogText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        blockLogText.setTextColor(COLOR_TEXT);
        blockLogText.setPadding(dp(10), dp(8), dp(10), dp(8));
        blockLogText.setBackground(roundRect(COLOR_BG, dp(8), COLOR_BORDER));
        LinearLayout.LayoutParams logParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logParams.setMargins(0, dp(8), 0, 0);
        logCard.addView(blockLogText, logParams);
        root.addView(logCard, cardLayoutParams());

        updateModeChipUI();
        setContentView(scroll);
    }

    private LinearLayout makePresetRow(String[] labels, String[] amounts, int[] unitIndexes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, 0);
        for (int i = 0; i < labels.length; i++) {
            final String amt = amounts[i];
            final int uIdx = unitIndexes[i];
            Button b = makeSmallButton(labels[i]);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setOnClickListener(v -> {
                customAmountInput.setText(amt);
                customUnitSpinner.setSelection(uIdx);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(34), 1f);
            if (i > 0) lp.setMargins(dp(4), 0, 0, 0);
            row.addView(b, lp);
        }
        return row;
    }

    private void loadInstalledApps() {
        allApps.clear();
        pkgToLabel.clear();
        PackageManager pm = getPackageManager();
        Intent launcherIntent = new Intent(Intent.ACTION_MAIN, null);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> resolved = pm.queryIntentActivities(launcherIntent, 0);
        Set<String> seen = new HashSet<>();
        String selfPkg = getPackageName();

        for (ResolveInfo ri : resolved) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg) || seen.contains(pkg)) {
                continue;
            }
            seen.add(pkg);
            String label = String.valueOf(ri.loadLabel(pm));
            Drawable icon = ri.loadIcon(pm);
            allApps.add(new AppEntry(pkg, label, icon));
            pkgToLabel.put(pkg, label);
        }

        // Also include manually added packages not present in launcher list.
        Set<String> savedPkgs = GuardPrefs.getProtectedPackages(this);
        for (String pkg : savedPkgs) {
            if (!seen.contains(pkg) && !pkg.equals(selfPkg)) {
                String label = resolveLabelSafe(pm, pkg);
                allApps.add(new AppEntry(pkg, label, null));
                pkgToLabel.put(pkg, label);
            }
        }

        sortApps();
        syncCachedLabels();
    }

    private void sortApps() {
        Set<String> selected = GuardPrefs.getProtectedPackages(this);
        Collections.sort(allApps, (a, b) -> {
            boolean aSel = selected.contains(a.packageName);
            boolean bSel = selected.contains(b.packageName);
            if (aSel != bSel) return aSel ? -1 : 1;

            boolean aBlock = a.label.toLowerCase(Locale.US).contains("block")
                    || a.packageName.toLowerCase(Locale.US).contains("block");
            boolean bBlock = b.label.toLowerCase(Locale.US).contains("block")
                    || b.packageName.toLowerCase(Locale.US).contains("block");
            if (aBlock != bBlock) return aBlock ? -1 : 1;

            return a.label.compareToIgnoreCase(b.label);
        });
    }

    private String resolveLabelSafe(PackageManager pm, String pkg) {
        try {
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(info));
        } catch (PackageManager.NameNotFoundException e) {
            return pkg;
        }
    }

    private void syncCachedLabels() {
        Set<String> pkgs = GuardPrefs.getProtectedPackages(this);
        Set<String> labels = new HashSet<>();
        PackageManager pm = getPackageManager();
        for (String p : pkgs) {
            String lbl = pkgToLabel.get(p);
            if (lbl == null) {
                lbl = resolveLabelSafe(pm, p);
            }
            labels.add(lbl);
        }
        GuardPrefs.setProtectedApps(this, pkgs, labels);
    }

    private void renderAppsList() {
        appsListContainer.removeAllViews();
        Set<String> selected = GuardPrefs.getProtectedPackages(this);
        boolean locked = GuardPrefs.isLocked(this);

        int shown = 0;
        for (AppEntry entry : allApps) {
            if (!currentSearch.isEmpty()) {
                boolean matchLabel = entry.label.toLowerCase(Locale.US).contains(currentSearch);
                boolean matchPkg = entry.packageName.toLowerCase(Locale.US).contains(currentSearch);
                if (!matchLabel && !matchPkg) {
                    continue;
                }
            }
            shown++;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(6), dp(4), dp(6));

            ImageView iconView = new ImageView(this);
            if (entry.icon != null) {
                iconView.setImageDrawable(entry.icon);
            } else {
                iconView.setImageResource(R.drawable.ic_shield);
            }
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(32), dp(32));
            iconLp.setMargins(0, 0, dp(10), 0);
            row.addView(iconView, iconLp);

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView nameTv = new TextView(this);
            nameTv.setText(entry.label);
            nameTv.setTextColor(COLOR_TEXT);
            nameTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            nameTv.setTypeface(null, Typeface.BOLD);
            textCol.addView(nameTv);

            TextView pkgTv = new TextView(this);
            pkgTv.setText(entry.packageName);
            pkgTv.setTextColor(COLOR_MUTED);
            pkgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            textCol.addView(pkgTv);

            row.addView(textCol);

            boolean isChecked = selected.contains(entry.packageName);
            CheckBox cb = new CheckBox(this);
            cb.setChecked(isChecked);
            cb.setEnabled(!(locked && isChecked));
            cb.setOnCheckedChangeListener((buttonView, checked) -> {
                Set<String> updated = GuardPrefs.getProtectedPackages(this);
                if (!checked && GuardPrefs.isLocked(this)) {
                    buttonView.setChecked(true);
                    Toast.makeText(this, "Cannot remove apps while locked", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (checked) {
                    updated.add(entry.packageName);
                } else {
                    updated.remove(entry.packageName);
                }
                saveProtectedPackages(updated);
                updateProtectedCountBadge(updated.size());
            });
            row.addView(cb);

            row.setOnClickListener(v -> {
                if (cb.isEnabled()) {
                    cb.setChecked(!cb.isChecked());
                } else {
                    Toast.makeText(this, "Protected while lock is active", Toast.LENGTH_SHORT).show();
                }
            });

            appsListContainer.addView(row);
            appsListContainer.addView(makeDivider());
        }

        if (shown == 0) {
            TextView empty = makeSmallText("No matching apps found. You can also enter a package name below.");
            empty.setPadding(dp(8), dp(16), dp(8), dp(16));
            appsListContainer.addView(empty);
        }

        updateProtectedCountBadge(selected.size());
    }

    private void addManualPackage() {
        String pkg = manualPkgInput.getText().toString().trim();
        if (pkg.length() < 3 || !pkg.contains(".")) {
            Toast.makeText(this, "Enter a valid package name (e.g. com.example.blockp)", Toast.LENGTH_SHORT).show();
            return;
        }
        Set<String> updated = GuardPrefs.getProtectedPackages(this);
        updated.add(pkg);
        if (!pkgToLabel.containsKey(pkg)) {
            String lbl = resolveLabelSafe(getPackageManager(), pkg);
            pkgToLabel.put(pkg, lbl);
            allApps.add(new AppEntry(pkg, lbl, null));
        }
        saveProtectedPackages(updated);
        manualPkgInput.setText("");
        sortApps();
        renderAppsList();
        Toast.makeText(this, "Added " + pkg, Toast.LENGTH_SHORT).show();
    }

    private void saveProtectedPackages(Set<String> pkgs) {
        Set<String> labels = new HashSet<>();
        PackageManager pm = getPackageManager();
        for (String p : pkgs) {
            String lbl = pkgToLabel.get(p);
            if (lbl == null) {
                lbl = resolveLabelSafe(pm, p);
            }
            labels.add(lbl);
        }
        GuardPrefs.setProtectedApps(this, pkgs, labels);
    }

    private void confirmAndStartLock() {
        Set<String> pkgs = GuardPrefs.getProtectedPackages(this);
        if (pkgs.isEmpty()) {
            Toast.makeText(this, "Select at least one app (like BlockP) first!", Toast.LENGTH_LONG).show();
            return;
        }

        boolean adminOn = GuardDeviceAdminReceiver.isAdminActive(this);
        boolean accessOn = GuardAccessibilityService.isEnabled(this);
        if (!accessOn) {
            new AlertDialog.Builder(this)
                    .setTitle("Accessibility Guard is OFF")
                    .setMessage("Easy Mode needs Accessibility Guard turned ON so it can block uninstall screens.\n\nOpen Accessibility settings now?")
                    .setPositiveButton("Open Settings", (d, w) -> openAccessibilitySettings())
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }

        boolean usesTimer = GuardPrefs.MODE_TIMER.equals(selectedMode)
                || GuardPrefs.MODE_BOTH.equals(selectedMode);
        boolean usesPin = GuardPrefs.MODE_PIN.equals(selectedMode)
                || GuardPrefs.MODE_BOTH.equals(selectedMode);

        long durationMs = 0L;
        if (usesTimer) {
            durationMs = computeSelectedDurationMs();
            if (durationMs < MIN_MS) {
                Toast.makeText(this, "Duration must be at least 1 minute.", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        String pin = "";
        if (usesPin) {
            pin = pinInput.getText().toString().trim();
            String confirm = pinConfirmInput.getText().toString().trim();
            if (pin.length() < 4 || pin.length() > 8) {
                Toast.makeText(this, "PIN must be 4 to 8 digits.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!pin.equals(confirm)) {
                Toast.makeText(this, "PIN and Confirm PIN do not match.", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        StringBuilder summary = new StringBuilder();
        summary.append("Protected apps: ").append(pkgs.size()).append("\n");
        if (usesTimer && usesPin) {
            summary.append("Mode: Timer + PIN\n");
            summary.append("Duration: ").append(GuardPrefs.formatRemaining(durationMs)).append("\n");
            summary.append("You can unlock after the timer ends OR early with your PIN.");
        } else if (usesTimer) {
            summary.append("Mode: Timer Only (no PIN escape)\n");
            summary.append("Duration: ").append(GuardPrefs.formatRemaining(durationMs)).append("\n");
            summary.append("WARNING: There is NO PIN unlock. You must wait until the timer finishes.");
        } else {
            summary.append("Mode: PIN Only (stays locked until PIN is entered)\n");
            summary.append("Make sure you store the PIN safely or give it to a trusted person!");
        }
        if (!adminOn) {
            summary.append("\n\nTip: Device Admin is currently OFF (optional, recommended so UninstallGuard itself is harder to remove).");
        }

        final long finalDuration = durationMs;
        final String finalPin = pin;
        new AlertDialog.Builder(this)
                .setTitle("Activate Protection Lock?")
                .setMessage(summary.toString())
                .setPositiveButton("Lock Now", (d, w) -> {
                    GuardPrefs.startLock(this, selectedMode, finalDuration, finalPin);
                    pinInput.setText("");
                    pinConfirmInput.setText("");
                    Toast.makeText(this, "Protection Lock is now ACTIVE!", Toast.LENGTH_LONG).show();
                    refreshAllUI();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private long computeSelectedDurationMs() {
        String raw = customAmountInput.getText().toString().trim();
        if (raw.isEmpty()) {
            return 0L;
        }
        long amount;
        try {
            amount = Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return 0L;
        }
        if (amount <= 0L) {
            return 0L;
        }
        int unitIdx = customUnitSpinner.getSelectedItemPosition();
        switch (unitIdx) {
            case 0: return safeMul(amount, MIN_MS);
            case 1: return safeMul(amount, HOUR_MS);
            case 2: return safeMul(amount, DAY_MS);
            case 3: return safeMul(amount, MONTH_MS);
            case 4: return safeMul(amount, YEAR_MS);
            default: return safeMul(amount, DAY_MS);
        }
    }

    private static long safeMul(long a, long b) {
        // Cap at 50 years to prevent overflow while supporting "years" cleanly.
        long max = 50L * YEAR_MS;
        if (a > max / b) {
            return max;
        }
        return a * b;
    }

    private void showPinUnlockDialog() {
        EditText input = new EditText(this);
        input.setHint("Enter your PIN");
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setPadding(dp(20), dp(14), dp(20), dp(14));

        new AlertDialog.Builder(this)
                .setTitle("Unlock with PIN")
                .setMessage("Enter the accountability PIN to end this lock early.")
                .setView(input)
                .setPositiveButton("Unlock", (d, w) -> {
                    String candidate = input.getText().toString().trim();
                    if (GuardPrefs.verifyPin(this, candidate)) {
                        GuardPrefs.unlockAll(this);
                        Toast.makeText(this, "Unlocked successfully.", Toast.LENGTH_SHORT).show();
                        refreshAllUI();
                    } else {
                        Toast.makeText(this, "Incorrect PIN.", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void refreshAllUI() {
        boolean adminOn = GuardDeviceAdminReceiver.isAdminActive(this);
        setBadge(adminStatusBadge, adminOn ? "ON" : "OFF",
                adminOn ? COLOR_ACCENT : COLOR_WARNING,
                adminOn ? COLOR_ACCENT_BG : COLOR_CARD_ALT);
        adminActionBtn.setText(adminOn ? "Active" : "Enable");
        adminActionBtn.setEnabled(!adminOn);

        boolean accessOn = GuardAccessibilityService.isEnabled(this);
        setBadge(accessStatusBadge, accessOn ? "ON" : "OFF",
                accessOn ? COLOR_ACCENT : COLOR_WARNING,
                accessOn ? COLOR_ACCENT_BG : COLOR_CARD_ALT);
        accessActionBtn.setText(accessOn ? "Active" : "Enable");

        refreshLockStateUI();
        refreshBlockLogUI();
        renderAppsList();
    }

    private void refreshLockStateUI() {
        String mode = GuardPrefs.getLockMode(this);
        boolean locked = !GuardPrefs.MODE_NONE.equals(mode);

        if (locked != lastKnownLocked) {
            lastKnownLocked = locked;
            renderAppsList();
        }

        if (locked) {
            setBadge(statusBadge, "LOCKED", Color.parseColor("#FCA5A5"), COLOR_DANGER_BG);
            lockedCard.setVisibility(View.VISIBLE);
            startLockCard.setVisibility(View.GONE);

            boolean hasTimer = GuardPrefs.MODE_TIMER.equals(mode) || GuardPrefs.MODE_BOTH.equals(mode);
            boolean hasPin = GuardPrefs.hasPin(this);

            if (hasTimer) {
                countdownText.setText(GuardPrefs.formatRemaining(GuardPrefs.getRemainingMs(this)));
                extendRow.setVisibility(View.VISIBLE);
            } else {
                countdownText.setText("PIN LOCK ACTIVE");
                extendRow.setVisibility(View.GONE);
            }

            String modeLabel = GuardPrefs.MODE_BOTH.equals(mode) ? "Timer + PIN"
                    : GuardPrefs.MODE_TIMER.equals(mode) ? "Timer Only" : "PIN Only";
            int count = GuardPrefs.getProtectedPackages(this).size();
            lockModeInfoText.setText("Mode: " + modeLabel + " • Protecting " + count + " app(s) + UninstallGuard");
            unlockPinBtn.setVisibility(hasPin ? View.VISIBLE : View.GONE);
        } else {
            setBadge(statusBadge, "UNLOCKED", COLOR_ACCENT, COLOR_ACCENT_BG);
            lockedCard.setVisibility(View.GONE);
            startLockCard.setVisibility(View.VISIBLE);
        }
        refreshBlockLogUI();
    }

    private void refreshBlockLogUI() {
        if (blockLogText == null) {
            return;
        }
        List<String> lines = GuardPrefs.getBlockLog(this);
        if (lines.isEmpty()) {
            blockLogText.setText("No blocks recorded yet.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        blockLogText.setText(sb.toString());
    }

    private void updateProtectedCountBadge(int count) {
        protectedCountText.setText(count + " selected");
        if (protectedSummaryText != null) {
            Set<String> pkgs = GuardPrefs.getProtectedPackages(this);
            if (pkgs.isEmpty()) {
                protectedSummaryText.setText("Active list: UninstallGuard only (tick BlockP below)");
            } else {
                List<String> names = new ArrayList<>();
                for (String pkg : pkgs) {
                    String lbl = pkgToLabel.get(pkg);
                    names.add(lbl != null && !lbl.isEmpty() ? lbl : pkg);
                }
                Collections.sort(names, String::compareToIgnoreCase);
                StringBuilder sb = new StringBuilder("Active list: ");
                for (int i = 0; i < names.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(names.get(i));
                }
                sb.append(" + UninstallGuard");
                protectedSummaryText.setText(sb.toString());
            }
        }
    }

    private void updateModeChipUI() {
        styleModeChip(modeTimerBtn, GuardPrefs.MODE_TIMER.equals(selectedMode));
        styleModeChip(modePinBtn, GuardPrefs.MODE_PIN.equals(selectedMode));
        styleModeChip(modeBothBtn, GuardPrefs.MODE_BOTH.equals(selectedMode));

        boolean showTimer = GuardPrefs.MODE_TIMER.equals(selectedMode)
                || GuardPrefs.MODE_BOTH.equals(selectedMode);
        boolean showPin = GuardPrefs.MODE_PIN.equals(selectedMode)
                || GuardPrefs.MODE_BOTH.equals(selectedMode);
        durationSection.setVisibility(showTimer ? View.VISIBLE : View.GONE);
        pinSection.setVisibility(showPin ? View.VISIBLE : View.GONE);
    }

    private void openDeviceAdminSettings() {
        Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                GuardDeviceAdminReceiver.getComponentName(this));
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Prevents casual uninstalling of UninstallGuard while your self-control lock is active.");
        startActivity(intent);
    }

    private void openAccessibilitySettings() {
        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    private void openOwnAppInfo() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        startActivity(intent);
    }

    // ---- UI Helper Builders ----

    private LinearLayout makeCard(int bgColor, int strokeColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        card.setBackground(roundRect(bgColor, dp(14), strokeColor));
        return card;
    }

    private LinearLayout.LayoutParams cardLayoutParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        return lp;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private TextView makeBodyText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        return tv;
    }

    private TextView makeSmallText(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setLineSpacing(dp(2), 1.0f);
        return tv;
    }

    private TextView makeBadge(String text, int textColor, int bgColor) {
        TextView tv = new TextView(this);
        setBadge(tv, text, textColor, bgColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(10), dp(4), dp(10), dp(4));
        return tv;
    }

    private void setBadge(TextView tv, String text, int textColor, int bgColor) {
        tv.setText(text);
        tv.setTextColor(textColor);
        tv.setBackground(roundRect(bgColor, dp(20), textColor));
    }

    private Button makeButton(String text, int bgColor, int textColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setBackground(roundRect(bgColor, dp(10), 0));
        return b;
    }

    private Button makeSmallButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(COLOR_TEXT);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setBackground(roundRect(COLOR_CARD_ALT, dp(8), COLOR_BORDER));
        b.setPadding(dp(10), dp(2), dp(10), dp(2));
        return b;
    }

    private Button makeModeChip(String label, String mode) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(null, Typeface.BOLD);
        b.setOnClickListener(v -> {
            selectedMode = mode;
            updateModeChipUI();
        });
        return b;
    }

    private void styleModeChip(Button b, boolean active) {
        if (active) {
            b.setTextColor(Color.WHITE);
            b.setBackground(roundRect(COLOR_INDIGO, dp(10), COLOR_INDIGO));
        } else {
            b.setTextColor(COLOR_MUTED);
            b.setBackground(roundRect(COLOR_BG, dp(10), COLOR_BORDER));
        }
    }

    private EditText makeEditText(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor("#64748B"));
        et.setTextColor(COLOR_TEXT);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setPadding(dp(12), dp(8), dp(12), dp(8));
        et.setBackground(roundRect(COLOR_BG, dp(8), COLOR_BORDER));
        return et;
    }

    private View makeDivider() {
        View v = new View(this);
        v.setBackgroundColor(COLOR_BORDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        v.setLayoutParams(lp);
        return v;
    }

    private GradientDrawable roundRect(int fillColor, int radiusPx, int strokeColor) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        if (strokeColor != 0) {
            gd.setStroke(dp(1), strokeColor);
        }
        return gd;
    }

    private void addMarginStart(View v, int px) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        lp.setMargins(px, 0, 0, 0);
        v.setLayoutParams(lp);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
