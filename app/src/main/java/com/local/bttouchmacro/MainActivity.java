package com.local.bttouchmacro;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements HidTouchController.Listener {

    private static final int REQ_PERMS = 501;
    private static final int REQ_PICK_IMAGE = 502;

    private HidTouchController hid;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private List<MacroProfile> profiles = new ArrayList<>();
    private MacroProfile activeProfile;

    private int lastTapX = 5000;
    private int lastTapY = 5000;
    private boolean hasLastTap = false;

    private volatile boolean isRunning = false;
    private volatile boolean waitingForPinContinue = false;
    private final Object pinLock = new Object();

    // Persistent top header views
    private TextView hidPill;
    private TextView hostPill;
    private TextView topLogTv;

    // Tabs
    private Button tabBtn1, tabBtn2, tabBtn3;
    private LinearLayout tabConnect, tabCanvas, tabRun;

    // Tab 1
    private LinearLayout pairedDevicesBox;

    // Tab 2 (Visual Phone Canvas)
    private Spinner canvasProfileSpinner;
    private TouchCanvasView canvasView;
    private CheckBox liveTapCb;
    private CheckBox autoSaveCb;
    private TextView lastTapTv;
    private LinearLayout stepsListBox;

    // Tab 3 (Run 20x)
    private Spinner runProfileSpinner;
    private TextView runCounterTv;
    private TextView runTimerTv;
    private TextView runStatusTv;
    private Button startLoopBtn;
    private Button pinContinueBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        hid = new HidTouchController(this, this);
        loadProfilesState();
        setContentView(buildRootUi());

        requestNeededPermissions();
        refreshProfileSpinners();
        refreshPairedDevices();
        selectTab(1);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (MacroStore.applyExpiredResets(this, profiles)) {
            updateRunTabUi();
        }
        refreshPairedDevices();
    }

    @Override
    protected void onDestroy() {
        stopLoopNow("App closed");
        hid.stopHidService();
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            loadScreenshotUri(data.getData());
        }
    }

    private void loadScreenshotUri(Uri uri) {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 2;
            Bitmap bmp = BitmapFactory.decodeStream(is, null, opts);
            if (bmp != null && canvasView != null) {
                canvasView.setScreenshot(bmp);
                toast("Screenshot loaded! Just tap the buttons directly.");
            }
        } catch (Exception e) {
            toast("Could not load image: " + e.getMessage());
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && isRunning) {
            stopLoopNow("Stopped (Volume Down)");
            toast("Macro STOPPED (Volume Down)");
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP && waitingForPinContinue) {
            signalPinContinue();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void requestNeededPermissions() {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                needed.add(Manifest.permission.BLUETOOTH_SCAN);
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), REQ_PERMS);
        }
    }

    private void loadProfilesState() {
        profiles = MacroStore.loadAll(this);
        MacroStore.applyExpiredResets(this, profiles);
        String savedId = MacroStore.getActiveId(this);
        activeProfile = profiles.isEmpty() ? null : profiles.get(0);
        for (MacroProfile p : profiles) {
            if (p.id.equals(savedId)) {
                activeProfile = p;
                break;
            }
        }
    }

    // --- UI Construction ---

    private View buildRootUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(0xFF0E131D);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(24, 20, 24, 14);
        header.setBackgroundColor(0xFF141B29);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("BtTouchMacro v2");
        title.setTextSize(19f);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(0xFF00E676);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button stopBtn = pillBtn("STOP (Vol-)", 0xFFD50000, Color.WHITE);
        stopBtn.setOnClickListener(v -> stopLoopNow("Stopped by user"));
        titleRow.addView(stopBtn);
        header.addView(titleRow);

        LinearLayout pills = new LinearLayout(this);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.setPadding(0, 10, 0, 6);

        hidPill = statusPill("Touch HID: OFF", false);
        hostPill = statusPill("Target: Disconnected", false);
        pills.addView(hidPill, weightLp(1f));
        pills.addView(hostPill, weightLp(1.2f));
        header.addView(pills);

        topLogTv = new TextView(this);
        topLogTv.setText("Absolute Touchscreen + Keypad HID — Zero drift, zero homing!");
        topLogTv.setTextSize(11f);
        topLogTv.setTextColor(0xFFB0BEC5);
        header.addView(topLogTv);

        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(0, 12, 0, 0);

        tabBtn1 = pillBtn("1. Connect", 0xFF1E88E5, Color.WHITE);
        tabBtn2 = pillBtn("2. Tap Canvas", 0xFF263449, 0xFFCFD8DC);
        tabBtn3 = pillBtn("3. Run 20x", 0xFF263449, 0xFFCFD8DC);
        tabBtn1.setOnClickListener(v -> selectTab(1));
        tabBtn2.setOnClickListener(v -> selectTab(2));
        tabBtn3.setOnClickListener(v -> selectTab(3));

        tabRow.addView(tabBtn1, weightLp(1f));
        tabRow.addView(tabBtn2, weightLp(1f));
        tabRow.addView(tabBtn3, weightLp(1f));
        header.addView(tabRow);

        outer.addView(header);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(24, 16, 24, 48);
        scroll.addView(body);

        tabConnect = buildConnectTab();
        tabCanvas = buildCanvasTab();
        tabRun = buildRunTab();

        body.addView(tabConnect);
        body.addView(tabCanvas);
        body.addView(tabRun);

        outer.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        return outer;
    }

    private LinearLayout buildConnectTab() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView guide = new TextView(this);
        guide.setText(
                "IMPORTANT (Upgrading from v1 Mouse):\n"
                + "1. Forget/Unpair both phones in Bluetooth settings first (Android caches the old mouse profile).\n"
                + "2. Tap 'Start Touch HID' below.\n"
                + "3. Tap 'Make Discoverable', pair fresh from your UPI phone, then tap Connect below.\n"
                + "4. Tap 'Test Center Tap' — it sends an instant real touch with NO mouse cursor."
        );
        guide.setTextSize(12f);
        guide.setTextColor(0xFFB0BEC5);
        guide.setPadding(0, 0, 0, 14);
        col.addView(guide);

        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        Button startHidBtn = pillBtn("Start Touch HID", 0xFF00C853, 0xFF06150C);
        startHidBtn.setOnClickListener(v -> {
            requestNeededPermissions();
            hid.startHidService();
        });
        Button discBtn = pillBtn("Make Discoverable", 0xFF1E88E5, Color.WHITE);
        discBtn.setOnClickListener(v -> makeDiscoverable());
        r1.addView(startHidBtn, weightLp(1f));
        r1.addView(discBtn, weightLp(1f));
        col.addView(r1);

        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setPadding(0, 10, 0, 0);
        Button refreshBtn = pillBtn("Refresh Paired List", 0xFF263449, 0xFFCFD8DC);
        refreshBtn.setOnClickListener(v -> refreshPairedDevices());
        Button discHostBtn = pillBtn("Disconnect", 0xFF455A64, Color.WHITE);
        discHostBtn.setOnClickListener(v -> hid.disconnectHost());
        r2.addView(refreshBtn, weightLp(1f));
        r2.addView(discHostBtn, weightLp(0.7f));
        col.addView(r2);

        col.addView(sectionTitle("Paired Devices (Tap to Connect)"));
        pairedDevicesBox = new LinearLayout(this);
        pairedDevicesBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(pairedDevicesBox);

        col.addView(sectionTitle("Instant Connection Tests"));
        LinearLayout testRow = new LinearLayout(this);
        testRow.setOrientation(LinearLayout.HORIZONTAL);
        Button tapMidBtn = pillBtn("Tap Center", 0xFF00897B, Color.WHITE);
        tapMidBtn.setOnClickListener(v -> runOnWorker(() -> hid.tapAbsoluteSync(5000, 5000)));
        Button backTestBtn = pillBtn("Send Back", 0xFF546E7A, Color.WHITE);
        backTestBtn.setOnClickListener(v -> runOnWorker(() -> hid.sendBackSync()));
        Button typeTestBtn = pillBtn("Type \"10\"", 0xFF26354D, 0xFF90CAF9);
        typeTestBtn.setOnClickListener(v -> runOnWorker(() -> hid.typeStringSync("10")));
        testRow.addView(tapMidBtn, weightLp(1f));
        testRow.addView(backTestBtn, weightLp(1f));
        testRow.addView(typeTestBtn, weightLp(1f));
        col.addView(testRow);

        return col;
    }

    private LinearLayout buildCanvasTab() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        canvasProfileSpinner = new Spinner(this);
        topRow.addView(canvasProfileSpinner, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button loadImgBtn = pillBtn("Load Screenshot", 0xFF1E88E5, Color.WHITE);
        loadImgBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("image/*");
            startActivityForResult(i, REQ_PICK_IMAGE);
        });
        topRow.addView(loadImgBtn);
        col.addView(topRow);

        // Live & Auto-Save Toggles
        LinearLayout cbRow = new LinearLayout(this);
        cbRow.setOrientation(LinearLayout.HORIZONTAL);
        cbRow.setPadding(0, 6, 0, 6);

        liveTapCb = new CheckBox(this);
        liveTapCb.setText("Live Tap UPI Phone");
        liveTapCb.setTextColor(0xFF69F0AE);
        liveTapCb.setTextSize(12f);
        liveTapCb.setChecked(true);

        autoSaveCb = new CheckBox(this);
        autoSaveCb.setText("Auto-Save Every Tap");
        autoSaveCb.setTextColor(0xFFFFD54F);
        autoSaveCb.setTextSize(12f);
        autoSaveCb.setChecked(false);

        cbRow.addView(liveTapCb, weightLp(1f));
        cbRow.addView(autoSaveCb, weightLp(1f));
        col.addView(cbRow);

        // Centered Phone-Shaped Tap Canvas
        LinearLayout canvasWrap = new LinearLayout(this);
        canvasWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        canvasWrap.setPadding(0, 4, 0, 8);
        canvasView = new TouchCanvasView(this);
        canvasView.setOnCanvasTapListener((xAbs, yAbs) -> {
            lastTapX = xAbs;
            lastTapY = yAbs;
            hasLastTap = true;
            lastTapTv.setText(String.format(Locale.US,
                    "Last Tap: X=%.1f%%, Y=%.1f%%", xAbs / 100.0, yAbs / 100.0));

            if (liveTapCb.isChecked() && hid.isConnected()) {
                runOnWorker(() -> hid.tapAbsoluteSync(xAbs, yAbs));
            }
            if (autoSaveCb.isChecked() && activeProfile != null) {
                int n = activeProfile.steps.size() + 1;
                activeProfile.steps.add(new MacroStep(
                        "Tap " + n, MacroStep.ACT_TAP, xAbs, yAbs, "", false, 1500L, false));
                MacroStore.saveSingle(this, activeProfile);
                renderStepsList();
                toast("Auto-saved Step #" + n);
            }
        });
        canvasWrap.addView(canvasView);
        col.addView(canvasWrap);

        lastTapTv = new TextView(this);
        lastTapTv.setText("Tap the box above — it mirrors your UPI phone 1:1!");
        lastTapTv.setTextSize(12f);
        lastTapTv.setTextColor(0xFFFFD54F);
        lastTapTv.setGravity(Gravity.CENTER);
        lastTapTv.setPadding(0, 2, 0, 8);
        col.addView(lastTapTv);

        // Action Buttons Under Canvas
        LinearLayout bRow1 = new LinearLayout(this);
        bRow1.setOrientation(LinearLayout.HORIZONTAL);
        Button saveTapBtn = pillBtn("+ Save Last Tap", 0xFF00C853, 0xFF06150C);
        saveTapBtn.setOnClickListener(v -> {
            if (!hasLastTap) {
                toast("Tap a spot on the canvas first!");
                return;
            }
            openAddTapDialog(false);
        });
        Button savePinBtn = pillBtn("+ Tap & PIN Pause", 0xFFFF6D00, Color.WHITE);
        savePinBtn.setOnClickListener(v -> {
            if (!hasLastTap) {
                toast("Tap the Pay button spot on the canvas first!");
                return;
            }
            openAddTapDialog(true);
        });
        bRow1.addView(saveTapBtn, weightLp(1f));
        bRow1.addView(savePinBtn, weightLp(1f));
        col.addView(bRow1);

        LinearLayout bRow2 = new LinearLayout(this);
        bRow2.setOrientation(LinearLayout.HORIZONTAL);
        bRow2.setPadding(0, 8, 0, 0);
        Button addTypeBtn = pillBtn("+ Type Amount", 0xFF1E88E5, Color.WHITE);
        addTypeBtn.setOnClickListener(v -> openAddTypeDialog());
        Button addBackBtn = pillBtn("+ Back Key", 0xFF37474F, Color.WHITE);
        addBackBtn.setOnClickListener(v -> addSimpleStep("Go Back", MacroStep.ACT_BACK, 1200L));
        Button addSwipeBtn = pillBtn("+ Swipe Up", 0xFF37474F, Color.WHITE);
        addSwipeBtn.setOnClickListener(v -> addSimpleStep("Swipe Up", MacroStep.ACT_SWIPE_UP, 1000L));
        bRow2.addView(addTypeBtn, weightLp(1.2f));
        bRow2.addView(addBackBtn, weightLp(1f));
        bRow2.addView(addSwipeBtn, weightLp(1f));
        col.addView(bRow2);

        col.addView(sectionTitle("Recorded Steps (Tap 'Test' to Replay Smoothly)"));
        stepsListBox = new LinearLayout(this);
        stepsListBox.setOrientation(LinearLayout.VERTICAL);
        col.addView(stepsListBox);

        return col;
    }

    private LinearLayout buildRunTab() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout pRow = new LinearLayout(this);
        pRow.setOrientation(LinearLayout.HORIZONTAL);
        pRow.setGravity(Gravity.CENTER_VERTICAL);
        runProfileSpinner = new Spinner(this);
        pRow.addView(runProfileSpinner, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button newProfBtn = pillBtn("+ New", 0xFF1E88E5, Color.WHITE);
        newProfBtn.setOnClickListener(v -> openProfileDialog(null));
        Button editProfBtn = pillBtn("Edit", 0xFF37474F, Color.WHITE);
        editProfBtn.setOnClickListener(v -> {
            if (activeProfile != null) openProfileDialog(activeProfile);
        });
        pRow.addView(newProfBtn);
        pRow.addView(editProfBtn);
        col.addView(pRow);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(24, 22, 24, 22);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF161E2E);
        bg.setCornerRadius(20f);
        bg.setStroke(2, 0xFF28354A);
        card.setBackground(bg);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, 16, 0, 16);
        card.setLayoutParams(clp);

        runCounterTv = new TextView(this);
        runCounterTv.setText("0 / 20");
        runCounterTv.setTextSize(34f);
        runCounterTv.setTypeface(null, Typeface.BOLD);
        runCounterTv.setTextColor(0xFF00E676);
        runCounterTv.setGravity(Gravity.CENTER);
        card.addView(runCounterTv);

        runTimerTv = new TextView(this);
        runTimerTv.setText("Ready now (24h rolling alarm)");
        runTimerTv.setTextSize(12.5f);
        runTimerTv.setTextColor(0xFFFFD54F);
        runTimerTv.setGravity(Gravity.CENTER);
        runTimerTv.setPadding(0, 6, 0, 8);
        card.addView(runTimerTv);

        runStatusTv = new TextView(this);
        runStatusTv.setText("Open your UPI app on the target phone, then tap START LOOP.");
        runStatusTv.setTextSize(12.5f);
        runStatusTv.setTextColor(0xFFCFD8DC);
        runStatusTv.setGravity(Gravity.CENTER);
        card.addView(runStatusTv);
        col.addView(card);

        startLoopBtn = pillBtn("START 20x LOOP", 0xFF00C853, 0xFF06150C);
        startLoopBtn.setTextSize(16f);
        startLoopBtn.setPadding(24, 26, 24, 26);
        startLoopBtn.setOnClickListener(v -> startMacroLoop());
        col.addView(startLoopBtn);

        pinContinueBtn = pillBtn("PIN DONE — CONTINUE (or Press Vol+)", 0xFFFF6D00, Color.WHITE);
        pinContinueBtn.setTextSize(15f);
        pinContinueBtn.setPadding(24, 28, 24, 28);
        pinContinueBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.setMargins(0, 14, 0, 0);
        pinContinueBtn.setLayoutParams(plp);
        pinContinueBtn.setOnClickListener(v -> signalPinContinue());
        col.addView(pinContinueBtn);

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setPadding(0, 16, 0, 0);

        Button alarmBtn = pillBtn("Set 24h Alarm Now", 0xFF26354D, 0xFF90CAF9);
        alarmBtn.setOnClickListener(v -> {
            if (activeProfile == null) return;
            activeProfile.nextResetAtMs = System.currentTimeMillis() + activeProfile.cooldownHours * 3600_000L;
            MacroStore.saveSingle(this, activeProfile);
            AlarmHelper.schedule(this, activeProfile);
            updateRunTabUi();
            toast(activeProfile.cooldownHours + "h alarm armed for " + activeProfile.name);
        });

        Button resetBtn = pillBtn("Reset Count to 0", 0xFF37474F, Color.WHITE);
        resetBtn.setOnClickListener(v -> {
            if (activeProfile == null) return;
            activeProfile.completedLoops = 0;
            activeProfile.nextResetAtMs = 0L;
            AlarmHelper.cancel(this, activeProfile);
            MacroStore.saveSingle(this, activeProfile);
            updateRunTabUi();
        });

        subRow.addView(alarmBtn, weightLp(1.2f));
        subRow.addView(resetBtn, weightLp(1f));
        col.addView(subRow);

        return col;
    }

    private void selectTab(int which) {
        tabConnect.setVisibility(which == 1 ? View.VISIBLE : View.GONE);
        tabCanvas.setVisibility(which == 2 ? View.VISIBLE : View.GONE);
        tabRun.setVisibility(which == 3 ? View.VISIBLE : View.GONE);

        styleTabBtn(tabBtn1, which == 1);
        styleTabBtn(tabBtn2, which == 2);
        styleTabBtn(tabBtn3, which == 3);

        if (which == 2) renderStepsList();
        if (which == 3) updateRunTabUi();
    }

    private void styleTabBtn(Button b, boolean active) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(14f);
        d.setColor(active ? 0xFF1E88E5 : 0xFF232E42);
        b.setBackground(d);
        b.setTextColor(active ? Color.WHITE : 0xFFB0BEC5);
    }

    // --- Bluetooth Pairing & Connection ---

    private void makeDiscoverable() {
        requestNeededPermissions();
        try {
            Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
            startActivity(i);
        } catch (Exception e) {
            toast("Could not make discoverable: " + e.getMessage());
        }
    }

    private void refreshPairedDevices() {
        if (pairedDevicesBox == null) return;
        pairedDevicesBox.removeAllViews();

        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            TextView tv = new TextView(this);
            tv.setText("Bluetooth is OFF. Turn Bluetooth ON first.");
            tv.setTextColor(0xFFFF8A80);
            pairedDevicesBox.addView(tv);
            return;
        }

        Set<BluetoothDevice> bonded;
        try {
            bonded = adapter.getBondedDevices();
        } catch (SecurityException se) {
            TextView tv = new TextView(this);
            tv.setText("Grant Nearby Devices / Bluetooth permission first.");
            tv.setTextColor(0xFFFF8A80);
            pairedDevicesBox.addView(tv);
            return;
        }

        if (bonded == null || bonded.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("No paired devices. Tap 'Make Discoverable' and pair from your UPI phone.");
            tv.setTextColor(0xFF90A4AE);
            pairedDevicesBox.addView(tv);
            return;
        }

        for (BluetoothDevice dev : bonded) {
            String name = "Unknown";
            try {
                if (dev.getName() != null) name = dev.getName();
            } catch (SecurityException ignored) {}

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(18, 14, 18, 14);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF161E2E);
            bg.setCornerRadius(14f);
            bg.setStroke(1, 0xFF28354A);
            row.setBackground(bg);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(0, 0, 0, 10);
            row.setLayoutParams(rlp);

            TextView nameTv = new TextView(this);
            nameTv.setText(name + "\n" + dev.getAddress());
            nameTv.setTextColor(Color.WHITE);
            nameTv.setTextSize(13f);
            row.addView(nameTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Button connBtn = pillBtn("Connect", 0xFF00C853, 0xFF06150C);
            connBtn.setOnClickListener(v -> {
                if (!hid.isRegistered()) {
                    toast("Tap 'Start Touch HID' first!");
                    return;
                }
                topLogTv.setText("Connecting to " + dev.getAddress() + "...");
                hid.connectTo(dev);
            });
            row.addView(connBtn);
            pairedDevicesBox.addView(row);
        }
    }

    @Override
    public void onHidStatusChanged(boolean registered, String message) {
        updatePill(hidPill, registered ? "Touch HID: READY" : "Touch HID: OFF", registered);
        topLogTv.setText(message);
    }

    @Override
    public void onConnectionChanged(BluetoothDevice device, int state) {
        String name = "Target";
        try {
            if (device != null && device.getName() != null) name = device.getName();
        } catch (SecurityException ignored) {}

        if (state == BluetoothProfile.STATE_CONNECTED) {
            updatePill(hostPill, "Connected: " + name, true);
            topLogTv.setText("Connected to " + name + "! Tap 'Tap Center' or go to Tab 2.");
            toast("Touch HID Connected to " + name);
        } else if (state == BluetoothProfile.STATE_CONNECTING) {
            updatePill(hostPill, "Connecting...", false);
        } else {
            updatePill(hostPill, "Target: Disconnected", false);
            if (isRunning) stopLoopNow("Bluetooth disconnected");
            topLogTv.setText("Disconnected from " + name + ".");
        }
    }

    // --- Step Recording Dialogs ---

    private void addSimpleStep(String label, String action, long delayMs) {
        if (activeProfile == null) return;
        activeProfile.steps.add(new MacroStep(label, action, 5000, 5000, "", false, delayMs, false));
        MacroStore.saveSingle(this, activeProfile);
        renderStepsList();
        toast("Added " + label);
    }

    private void openAddTapDialog(final boolean defaultPinPause) {
        if (activeProfile == null) return;
        int n = activeProfile.steps.size() + 1;

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(36, 20, 36, 16);

        form.addView(fieldLabel("Step Name"));
        EditText lblEt = darkInput("e.g. Select Merchant");
        lblEt.setText(defaultPinPause ? "Pay (Open PIN)" : "Tap " + n);
        form.addView(lblEt);

        form.addView(fieldLabel("Wait After Tap (ms — e.g. 1500 = 1.5s)"));
        EditText delayEt = darkInput("1500");
        delayEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        delayEt.setText("1500");
        form.addView(delayEt);

        CheckBox pinCb = new CheckBox(this);
        pinCb.setText("Pause after tap for manual UPI PIN / fingerprint");
        pinCb.setTextColor(Color.WHITE);
        pinCb.setChecked(defaultPinPause);
        form.addView(pinCb);

        new AlertDialog.Builder(this)
                .setTitle(String.format(Locale.US, "Save Tap (%.1f%%, %.1f%%)", lastTapX / 100.0, lastTapY / 100.0))
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    String lbl = lblEt.getText().toString().trim();
                    if (lbl.isEmpty()) lbl = "Tap " + n;
                    long delay = 1500L;
                    try { delay = Math.max(150L, Long.parseLong(delayEt.getText().toString().trim())); }
                    catch (Exception ignored) {}
                    activeProfile.steps.add(new MacroStep(
                            lbl, MacroStep.ACT_TAP, lastTapX, lastTapY, "", false, delay, pinCb.isChecked()));
                    MacroStore.saveSingle(this, activeProfile);
                    renderStepsList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openAddTypeDialog() {
        if (activeProfile == null) return;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(36, 20, 36, 16);

        form.addView(fieldLabel("Amount / Text to Type (e.g. '10' or '11,12,13')"));
        EditText txtEt = darkInput("10");
        txtEt.setText("10");
        form.addView(txtEt);

        CheckBox varyCb = new CheckBox(this);
        varyCb.setText("Auto-vary amount (+0 to +4 across loops)");
        varyCb.setTextColor(Color.WHITE);
        varyCb.setChecked(true);
        form.addView(varyCb);

        form.addView(fieldLabel("Wait After Typing (ms)"));
        EditText delayEt = darkInput("800");
        delayEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        delayEt.setText("800");
        form.addView(delayEt);

        new AlertDialog.Builder(this)
                .setTitle("Add Keyboard Typing Step")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    String payload = txtEt.getText().toString().trim();
                    if (payload.isEmpty()) payload = "10";
                    long delay = 800L;
                    try { delay = Math.max(150L, Long.parseLong(delayEt.getText().toString().trim())); }
                    catch (Exception ignored) {}
                    activeProfile.steps.add(new MacroStep(
                            "Type ₹" + payload, MacroStep.ACT_TYPE, 5000, 5000, payload, varyCb.isChecked(), delay, false));
                    MacroStore.saveSingle(this, activeProfile);
                    renderStepsList();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void renderStepsList() {
        if (canvasView != null && activeProfile != null) {
            canvasView.setSteps(activeProfile.steps);
        }
        if (stepsListBox == null) return;
        stepsListBox.removeAllViews();

        if (activeProfile == null || activeProfile.steps.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("No steps yet. Tap the box above to hit Button 1 on your UPI phone, then tap '+ Save Last Tap'.");
            tv.setTextColor(0xFF90A4AE);
            tv.setPadding(8, 10, 8, 10);
            stepsListBox.addView(tv);
            return;
        }

        for (int i = 0; i < activeProfile.steps.size(); i++) {
            final int idx = i;
            final MacroStep s = activeProfile.steps.get(i);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(16, 12, 16, 12);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF161E2E);
            bg.setCornerRadius(14f);
            bg.setStroke(1, s.pauseForPin ? 0xFFFF6D00 : 0xFF28354A);
            card.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, 10);
            card.setLayoutParams(lp);

            TextView txt = new TextView(this);
            txt.setText((idx + 1) + ". " + s.describe());
            txt.setTextColor(Color.WHITE);
            txt.setTextSize(12.5f);
            card.addView(txt);

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.setPadding(0, 8, 0, 0);

            Button testBtn = pillBtn("Test", 0xFF00897B, Color.WHITE);
            testBtn.setOnClickListener(v -> runOnWorker(() -> executeStepSync(s, 0)));

            Button delayBtn = pillBtn("Delay", 0xFF26354D, 0xFF90CAF9);
            delayBtn.setOnClickListener(v -> {
                long next = (s.delayAfterMs < 1000L) ? 1500L : (s.delayAfterMs < 2000L) ? 2500L : 800L;
                s.delayAfterMs = next;
                MacroStore.saveSingle(this, activeProfile);
                renderStepsList();
            });

            Button delBtn = pillBtn("Del", 0xFF8E2424, Color.WHITE);
            delBtn.setOnClickListener(v -> {
                activeProfile.steps.remove(idx);
                MacroStore.saveSingle(this, activeProfile);
                renderStepsList();
            });

            btns.addView(testBtn, weightLp(1f));
            btns.addView(delayBtn, weightLp(0.9f));
            btns.addView(delBtn, weightLp(0.7f));
            card.addView(btns);
            stepsListBox.addView(card);
        }
    }

    // --- Loop Execution Engine ---

    private void startMacroLoop() {
        if (isRunning) {
            toast("Already running! Tap STOP to cancel.");
            return;
        }
        if (!hid.isConnected()) {
            toast("Connect to your UPI phone in Tab 1 first.");
            selectTab(1);
            return;
        }
        if (activeProfile == null || activeProfile.steps.isEmpty()) {
            toast("Record at least one step in Tab 2 first.");
            selectTab(2);
            return;
        }

        if (activeProfile.completedLoops >= activeProfile.targetLoops) {
            activeProfile.completedLoops = 0;
        }

        isRunning = true;
        waitingForPinContinue = false;
        hid.clearAbort();
        ui.post(() -> {
            startLoopBtn.setEnabled(false);
            pinContinueBtn.setVisibility(View.GONE);
            runStatusTv.setText("Running loop " + (activeProfile.completedLoops + 1) + "/" + activeProfile.targetLoops + "...");
        });

        final MacroProfile prof = activeProfile;
        worker.execute(() -> {
            try {
                while (isRunning && !hid.isAbortRequested() && prof.completedLoops < prof.targetLoops) {
                    int loopIdx = prof.completedLoops;
                    int cycleNum = loopIdx + 1;
                    for (int i = 0; i < prof.steps.size(); i++) {
                        if (!isRunning || hid.isAbortRequested() || !hid.isConnected()) break;
                        MacroStep step = prof.steps.get(i);
                        final int stepNo = i + 1;
                        ui.post(() -> runStatusTv.setText(
                                "Loop " + cycleNum + "/" + prof.targetLoops
                                        + " • Step " + stepNo + "/" + prof.steps.size()
                                        + ": " + step.label));

                        if (!executeStepSync(step, loopIdx)) break;

                        if (step.pauseForPin) {
                            if (!waitForPinManualResume(cycleNum, prof.targetLoops)) break;
                        } else {
                            if (!hid.sleepInterruptible(step.delayAfterMs)) break;
                        }
                    }

                    if (!isRunning || hid.isAbortRequested() || !hid.isConnected()) break;

                    int prev = prof.completedLoops;
                    prof.completedLoops++;
                    long now = System.currentTimeMillis();
                    if (prev == 0 || prof.nextResetAtMs <= now) {
                        prof.nextResetAtMs = now + prof.cooldownHours * 3600_000L;
                        AlarmHelper.schedule(MainActivity.this, prof);
                    }
                    MacroStore.saveSingle(MainActivity.this, prof);
                    ui.post(this::updateRunTabUi);

                    if (prof.completedLoops < prof.targetLoops) {
                        ui.post(() -> runStatusTv.setText("Completed #" + prof.completedLoops + " — next loop..."));
                        if (!hid.sleepInterruptible(prof.loopGapMs)) break;
                    }
                }
            } finally {
                final boolean finishedAll = (prof.completedLoops >= prof.targetLoops) && isRunning;
                isRunning = false;
                waitingForPinContinue = false;
                ui.post(() -> {
                    startLoopBtn.setEnabled(true);
                    pinContinueBtn.setVisibility(View.GONE);
                    updateRunTabUi();
                    if (finishedAll) {
                        runStatusTv.setText("DONE! Completed " + prof.targetLoops + " loops. " + prof.cooldownHours + "h alarm set.");
                        toast("All " + prof.targetLoops + " loops finished!");
                    }
                });
            }
        });
    }

    private boolean executeStepSync(MacroStep s, int loopIdx) {
        if (!hid.isConnected() || hid.isAbortRequested()) return false;
        switch (s.action) {
            case MacroStep.ACT_BACK:
                return hid.sendBackSync();
            case MacroStep.ACT_SWIPE_UP:
                return hid.swipeUpSync();
            case MacroStep.ACT_TYPE:
                return hid.typeStringSync(s.resolveTextForLoop(loopIdx));
            case MacroStep.ACT_WAIT:
                return true;
            case MacroStep.ACT_TAP:
            default:
                return hid.tapAbsoluteSync(s.xAbs, s.yAbs);
        }
    }

    private boolean waitForPinManualResume(int cycle, int total) {
        waitingForPinContinue = true;
        ui.post(() -> {
            runStatusTv.setText("PAUSED (Loop " + cycle + "/" + total + "): Enter PIN / Fingerprint on UPI phone, then tap CONTINUE (or Vol+).");
            pinContinueBtn.setVisibility(View.VISIBLE);
        });
        synchronized (pinLock) {
            while (waitingForPinContinue && isRunning && !hid.isAbortRequested()) {
                try { pinLock.wait(250L); } catch (InterruptedException ignored) {}
            }
        }
        ui.post(() -> pinContinueBtn.setVisibility(View.GONE));
        return isRunning && !hid.isAbortRequested();
    }

    private void signalPinContinue() {
        synchronized (pinLock) {
            waitingForPinContinue = false;
            pinLock.notifyAll();
        }
        runStatusTv.setText("Resuming...");
    }

    private void stopLoopNow(String reason) {
        isRunning = false;
        hid.requestAbort();
        synchronized (pinLock) {
            waitingForPinContinue = false;
            pinLock.notifyAll();
        }
        ui.post(() -> {
            if (startLoopBtn != null) startLoopBtn.setEnabled(true);
            if (pinContinueBtn != null) pinContinueBtn.setVisibility(View.GONE);
            if (runStatusTv != null) runStatusTv.setText(reason);
        });
    }

    private void runOnWorker(Runnable r) {
        if (!hid.isConnected()) {
            toast("Connect to your UPI phone first (Tab 1).");
            return;
        }
        hid.clearAbort();
        worker.execute(r);
    }

    // --- Profile Management ---

    private void refreshProfileSpinners() {
        String[] names = new String[profiles.size()];
        int sel = 0;
        for (int i = 0; i < profiles.size(); i++) {
            names[i] = profiles.get(i).name;
            if (activeProfile != null && profiles.get(i).id.equals(activeProfile.id)) sel = i;
        }
        ArrayAdapter<String> ad1 = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names);
        ArrayAdapter<String> ad2 = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names);

        AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos >= 0 && pos < profiles.size()) {
                    activeProfile = profiles.get(pos);
                    MacroStore.setActiveId(MainActivity.this, activeProfile.id);
                    if (canvasProfileSpinner.getSelectedItemPosition() != pos) canvasProfileSpinner.setSelection(pos);
                    if (runProfileSpinner.getSelectedItemPosition() != pos) runProfileSpinner.setSelection(pos);
                    renderStepsList();
                    updateRunTabUi();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        };

        canvasProfileSpinner.setAdapter(ad1);
        runProfileSpinner.setAdapter(ad2);
        canvasProfileSpinner.setSelection(sel);
        runProfileSpinner.setSelection(sel);
        canvasProfileSpinner.setOnItemSelectedListener(listener);
        runProfileSpinner.setOnItemSelectedListener(listener);
    }

    private void updateRunTabUi() {
        if (activeProfile == null || runCounterTv == null) return;
        runCounterTv.setText(activeProfile.completedLoops + " / " + activeProfile.targetLoops);
        startLoopBtn.setText("START " + activeProfile.targetLoops + "x LOOP");

        long now = System.currentTimeMillis();
        if (activeProfile.nextResetAtMs > now) {
            long remMin = (activeProfile.nextResetAtMs - now + 59_999L) / 60_000L;
            SimpleDateFormat fmt = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault());
            runTimerTv.setText("Resets in " + (remMin / 60) + "h " + (remMin % 60) + "m (" + fmt.format(new Date(activeProfile.nextResetAtMs)) + ")");
        } else {
            runTimerTv.setText("Ready now (" + activeProfile.cooldownHours + "h alarm • " + activeProfile.steps.size() + " steps)");
        }
    }

    private void openProfileDialog(final MacroProfile existing) {
        final boolean isNew = (existing == null);
        final MacroProfile p = isNew ? new MacroProfile() : existing;
        if (isNew) {
            p.id = "prof_" + System.currentTimeMillis();
            p.name = "New UPI App (20x)";
            p.targetLoops = 20;
            p.loopGapMs = 1800L;
            p.cooldownHours = 24L;
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(36, 20, 36, 16);

        form.addView(fieldLabel("Profile Name (Any Current or Future App)"));
        EditText nameEt = darkInput("e.g. Shriram One (20x)");
        nameEt.setText(p.name);
        form.addView(nameEt);

        form.addView(fieldLabel("Target Loops"));
        EditText loopsEt = darkInput("20");
        loopsEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        loopsEt.setText(String.valueOf(p.targetLoops));
        form.addView(loopsEt);

        form.addView(fieldLabel("Cooldown Alarm (Hours)"));
        EditText hrsEt = darkInput("24");
        hrsEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        hrsEt.setText(String.valueOf(p.cooldownHours));
        form.addView(hrsEt);

        form.addView(fieldLabel("Gap Between Loops (ms)"));
        EditText gapEt = darkInput("1800");
        gapEt.setInputType(InputType.TYPE_CLASS_NUMBER);
        gapEt.setText(String.valueOf(p.loopGapMs));
        form.addView(gapEt);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(isNew ? "New Profile" : "Edit Profile")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    p.name = nameEt.getText().toString().trim();
                    if (p.name.isEmpty()) p.name = "UPI Profile";
                    try { p.targetLoops = Math.max(1, Integer.parseInt(loopsEt.getText().toString().trim())); }
                    catch (Exception ignored) { p.targetLoops = 20; }
                    try { p.cooldownHours = Math.max(1L, Long.parseLong(hrsEt.getText().toString().trim())); }
                    catch (Exception ignored) { p.cooldownHours = 24L; }
                    try { p.loopGapMs = Math.max(400L, Long.parseLong(gapEt.getText().toString().trim())); }
                    catch (Exception ignored) { p.loopGapMs = 1800L; }

                    if (isNew) profiles.add(p);
                    activeProfile = p;
                    MacroStore.saveAll(this, profiles);
                    MacroStore.setActiveId(this, p.id);
                    refreshProfileSpinners();
                    updateRunTabUi();
                })
                .setNegativeButton("Cancel", null);

        if (!isNew && profiles.size() > 1) {
            b.setNeutralButton("Delete", (d, w) -> {
                AlarmHelper.cancel(this, p);
                profiles.remove(p);
                activeProfile = profiles.get(0);
                MacroStore.saveAll(this, profiles);
                refreshProfileSpinners();
                updateRunTabUi();
            });
        }
        b.show();
    }

    // --- UI Helpers ---

    private TextView statusPill(String txt, boolean ok) {
        TextView tv = new TextView(this);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(12, 8, 12, 8);
        tv.setTextSize(11.5f);
        tv.setTypeface(null, Typeface.BOLD);
        updatePill(tv, txt, ok);
        return tv;
    }

    private void updatePill(TextView tv, String txt, boolean ok) {
        if (tv == null) return;
        tv.setText(txt);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(12f);
        d.setColor(ok ? 0xFF102E1F : 0xFF331B1B);
        d.setStroke(1, ok ? 0xFF1F6B44 : 0xFF6B2D2D);
        tv.setBackground(d);
        tv.setTextColor(ok ? 0xFF69F0AE : 0xFFFF8A80);
    }

    private TextView sectionTitle(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextSize(12.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(0xFF90CAF9);
        tv.setPadding(0, 14, 0, 6);
        return tv;
    }

    private TextView fieldLabel(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextSize(12f);
        tv.setTextColor(0xFF90CAF9);
        tv.setPadding(0, 12, 0, 4);
        return tv;
    }

    private EditText darkInput(String hint) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(0xFF6B7B93);
        et.setTextColor(Color.WHITE);
        et.setTextSize(13f);
        et.setBackgroundColor(0xFF1C2536);
        et.setPadding(16, 12, 16, 12);
        return et;
    }

    private Button pillBtn(String label, int bgColor, int txtColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(txtColor);
        b.setTextSize(12f);
        b.setTypeface(null, Typeface.BOLD);
        GradientDrawable d = new GradientDrawable();
        d.setColor(bgColor);
        d.setCornerRadius(14f);
        b.setBackground(d);
        b.setPadding(14, 10, 14, 10);
        return b;
    }

    private LinearLayout.LayoutParams weightLp(float weight) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(4, 0, 4, 0);
        return lp;
    }

    private void toast(String msg) {
        ui.post(() -> Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show());
    }
}
