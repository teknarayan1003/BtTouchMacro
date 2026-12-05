package com.local.bttouchmacro;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class HidTouchController {

    public interface Listener {
        void onHidStatusChanged(boolean registered, String message);
        void onConnectionChanged(BluetoothDevice device, int state);
    }

    public static final int REPORT_ID_TOUCH = 1;
    public static final int REPORT_ID_KEYBOARD = 2;
    public static final int REPORT_ID_CONSUMER = 3;
    public static final int REPORT_ID_MAX_CONTACTS = 4;

    // Composite HID Report Descriptor:
    //  - Report ID 1: Absolute Single-Touch Screen Digitizer (X=0..10000, Y=0..10000) — ZERO pointer acceleration, ZERO drift!
    //  - Report ID 4: Feature Report (Contact Count Maximum = 1) for Linux/Android hid-multitouch
    //  - Report ID 2: Standard HID Keyboard (for instant amount typing & Enter)
    //  - Report ID 3: Consumer Control (0x0224 = Android native Back key)
    private static final byte[] COMPOSITE_DESCRIPTOR = new byte[]{
            // === 1. ABSOLUTE TOUCH SCREEN DIGITIZER ===
            (byte) 0x05, (byte) 0x0D,       // Usage Page (Digitizers)
            (byte) 0x09, (byte) 0x04,       // Usage (Touch Screen)
            (byte) 0xA1, (byte) 0x01,       // Collection (Application)
            (byte) 0x85, (byte) 0x01,       //   Report ID (1)
            (byte) 0x09, (byte) 0x22,       //   Usage (Finger)
            (byte) 0xA1, (byte) 0x02,       //   Collection (Logical)
            (byte) 0x09, (byte) 0x42,       //     Usage (Tip Switch)
            (byte) 0x09, (byte) 0x32,       //     Usage (In Range)
            (byte) 0x15, (byte) 0x00,       //     Logical Minimum (0)
            (byte) 0x25, (byte) 0x01,       //     Logical Maximum (1)
            (byte) 0x75, (byte) 0x01,       //     Report Size (1)
            (byte) 0x95, (byte) 0x02,       //     Report Count (2)
            (byte) 0x81, (byte) 0x02,       //     Input (Data, Var, Abs)
            (byte) 0x95, (byte) 0x06,       //     Report Count (6) — padding bits
            (byte) 0x81, (byte) 0x03,       //     Input (Const, Var, Abs)
            (byte) 0x09, (byte) 0x51,       //     Usage (Contact Identifier)
            (byte) 0x15, (byte) 0x00,       //     Logical Minimum (0)
            (byte) 0x25, (byte) 0x0F,       //     Logical Maximum (15)
            (byte) 0x75, (byte) 0x08,       //     Report Size (8)
            (byte) 0x95, (byte) 0x01,       //     Report Count (1)
            (byte) 0x81, (byte) 0x02,       //     Input (Data, Var, Abs)
            (byte) 0x05, (byte) 0x01,       //     Usage Page (Generic Desktop)
            (byte) 0x09, (byte) 0x30,       //     Usage (X)
            (byte) 0x09, (byte) 0x31,       //     Usage (Y)
            (byte) 0x15, (byte) 0x00,       //     Logical Minimum (0)
            (byte) 0x26, (byte) 0x10, (byte) 0x27, // Logical Maximum (10000)
            (byte) 0x35, (byte) 0x00,       //     Physical Minimum (0)
            (byte) 0x46, (byte) 0x10, (byte) 0x27, // Physical Maximum (10000)
            (byte) 0x75, (byte) 0x10,       //     Report Size (16)
            (byte) 0x95, (byte) 0x02,       //     Report Count (2)
            (byte) 0x81, (byte) 0x02,       //     Input (Data, Var, Abs)
            (byte) 0xC0,                    //   End Collection (Logical)
            (byte) 0x05, (byte) 0x0D,       //   Usage Page (Digitizers)
            (byte) 0x09, (byte) 0x54,       //   Usage (Contact Count)
            (byte) 0x15, (byte) 0x00,       //   Logical Minimum (0)
            (byte) 0x25, (byte) 0x01,       //   Logical Maximum (1)
            (byte) 0x75, (byte) 0x08,       //   Report Size (8)
            (byte) 0x95, (byte) 0x01,       //   Report Count (1)
            (byte) 0x81, (byte) 0x02,       //   Input (Data, Var, Abs)
            (byte) 0x85, (byte) 0x04,       //   Report ID (4) — Feature
            (byte) 0x09, (byte) 0x55,       //   Usage (Contact Count Maximum)
            (byte) 0x15, (byte) 0x00,       //   Logical Minimum (0)
            (byte) 0x25, (byte) 0x01,       //   Logical Maximum (1)
            (byte) 0x75, (byte) 0x08,       //   Report Size (8)
            (byte) 0x95, (byte) 0x01,       //   Report Count (1)
            (byte) 0xB1, (byte) 0x02,       //   Feature (Data, Var, Abs)
            (byte) 0xC0,                    // End Collection (Application)

            // === 2. KEYBOARD (FOR TYPING AMOUNTS) ===
            (byte) 0x05, (byte) 0x01,       // Usage Page (Generic Desktop)
            (byte) 0x09, (byte) 0x06,       // Usage (Keyboard)
            (byte) 0xA1, (byte) 0x01,       // Collection (Application)
            (byte) 0x85, (byte) 0x02,       //   Report ID (2)
            (byte) 0x05, (byte) 0x07,       //   Usage Page (Keyboard/Keypad)
            (byte) 0x19, (byte) 0xE0,       //   Usage Minimum (Left Control)
            (byte) 0x29, (byte) 0xE7,       //   Usage Maximum (Right GUI)
            (byte) 0x15, (byte) 0x00,       //   Logical Minimum (0)
            (byte) 0x25, (byte) 0x01,       //   Logical Maximum (1)
            (byte) 0x75, (byte) 0x01,       //   Report Size (1)
            (byte) 0x95, (byte) 0x08,       //   Report Count (8)
            (byte) 0x81, (byte) 0x02,       //   Input (Data, Var, Abs) — Modifiers
            (byte) 0x95, (byte) 0x01,       //   Report Count (1)
            (byte) 0x75, (byte) 0x08,       //   Report Size (8)
            (byte) 0x81, (byte) 0x01,       //   Input (Const, Array, Abs) — Reserved
            (byte) 0x95, (byte) 0x06,       //   Report Count (6)
            (byte) 0x75, (byte) 0x08,       //   Report Size (8)
            (byte) 0x15, (byte) 0x00,       //   Logical Minimum (0)
            (byte) 0x25, (byte) 0x65,       //   Logical Maximum (101)
            (byte) 0x05, (byte) 0x07,       //   Usage Page (Keyboard/Keypad)
            (byte) 0x19, (byte) 0x00,       //   Usage Minimum (0)
            (byte) 0x29, (byte) 0x65,       //   Usage Maximum (101)
            (byte) 0x81, (byte) 0x00,       //   Input (Data, Array, Abs) — 6 Keys
            (byte) 0xC0,                    // End Collection

            // === 3. CONSUMER CONTROL (ANDROID BACK KEY) ===
            (byte) 0x05, (byte) 0x0C,       // Usage Page (Consumer)
            (byte) 0x09, (byte) 0x01,       // Usage (Consumer Control)
            (byte) 0xA1, (byte) 0x01,       // Collection (Application)
            (byte) 0x85, (byte) 0x03,       //   Report ID (3)
            (byte) 0x15, (byte) 0x00,       //   Logical Minimum (0)
            (byte) 0x26, (byte) 0x9C, (byte) 0x02, // Logical Maximum (0x029C)
            (byte) 0x19, (byte) 0x00,       //   Usage Minimum (0)
            (byte) 0x2A, (byte) 0x9C, (byte) 0x02, // Usage Maximum (0x029C)
            (byte) 0x75, (byte) 0x10,       //   Report Size (16)
            (byte) 0x95, (byte) 0x01,       //   Report Count (1)
            (byte) 0x81, (byte) 0x00,       //   Input (Data, Array, Abs)
            (byte) 0xC0                     // End Collection
    };

    private final Context appCtx;
    private final Listener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService hidExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean abortFlag = new AtomicBoolean(false);

    private BluetoothAdapter adapter;
    private BluetoothHidDevice hidDevice;
    private BluetoothDevice connectedHost;
    private boolean appRegistered = false;

    public HidTouchController(Context ctx, Listener listener) {
        this.appCtx = ctx.getApplicationContext();
        this.listener = listener;
        this.adapter = BluetoothAdapter.getDefaultAdapter();
    }

    public boolean isRegistered() {
        return appRegistered && hidDevice != null;
    }

    public boolean isConnected() {
        return isRegistered() && connectedHost != null;
    }

    public void requestAbort() {
        abortFlag.set(true);
    }

    public void clearAbort() {
        abortFlag.set(false);
    }

    public boolean isAbortRequested() {
        return abortFlag.get();
    }

    public void startHidService() {
        adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            notifyStatus(false, "No Bluetooth hardware found.");
            return;
        }
        if (!adapter.isEnabled()) {
            notifyStatus(false, "Turn ON Bluetooth first, then tap Start Touch HID.");
            return;
        }
        if (hidDevice != null && appRegistered) {
            notifyStatus(true, "Touch HID already active & ready.");
            return;
        }
        notifyStatus(false, "Starting Absolute Touch HID...");
        try {
            boolean ok = adapter.getProfileProxy(appCtx, profileListener, BluetoothProfile.HID_DEVICE);
            if (!ok) {
                notifyStatus(false, "This device does not support Bluetooth HID Device mode.");
            }
        } catch (SecurityException se) {
            notifyStatus(false, "Grant Nearby Devices / Bluetooth permissions first.");
        } catch (Exception e) {
            notifyStatus(false, "HID init failed: " + e.getMessage());
        }
    }

    public void stopHidService() {
        abortFlag.set(true);
        try {
            if (hidDevice != null) {
                if (connectedHost != null) hidDevice.disconnect(connectedHost);
                if (appRegistered) hidDevice.unregisterApp();
                if (adapter != null) adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hidDevice);
            }
        } catch (Exception ignored) {}
        hidDevice = null;
        connectedHost = null;
        appRegistered = false;
        notifyStatus(false, "Touch HID stopped.");
    }

    public void connectTo(BluetoothDevice device) {
        if (hidDevice == null || !appRegistered || device == null) {
            notifyStatus(appRegistered, "Tap 'Start Touch HID' first.");
            return;
        }
        try {
            boolean ok = hidDevice.connect(device);
            if (!ok) {
                notifyStatus(true, "Connect returned false. Unpair both phones and pair fresh while Touch HID is active.");
            }
        } catch (SecurityException se) {
            notifyStatus(appRegistered, "Missing BLUETOOTH_CONNECT permission.");
        }
    }

    public void disconnectHost() {
        if (hidDevice != null && connectedHost != null) {
            try {
                hidDevice.disconnect(connectedHost);
            } catch (SecurityException ignored) {}
        }
    }

    private final BluetoothProfile.ServiceListener profileListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile != BluetoothProfile.HID_DEVICE) return;
            hidDevice = (BluetoothHidDevice) proxy;
            registerHidSdp();
        }

        @Override
        public void onServiceDisconnected(int profile) {
            if (profile != BluetoothProfile.HID_DEVICE) return;
            hidDevice = null;
            connectedHost = null;
            appRegistered = false;
            notifyStatus(false, "Android HID proxy disconnected.");
        }
    };

    private void registerHidSdp() {
        if (hidDevice == null) return;
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "BT Touch Pad",
                "Absolute Touch & Keypad",
                "Generic",
                BluetoothHidDevice.SUBCLASS2_DIGITIZER_TABLET,
                COMPOSITE_DESCRIPTOR
        );
        try {
            boolean callOk = hidDevice.registerApp(sdp, null, null, hidExecutor, hidCallback);
            if (!callOk) {
                notifyStatus(false, "registerApp failed — close old BtMacroMouse or toggle Bluetooth.");
            }
        } catch (SecurityException se) {
            notifyStatus(false, "Grant Nearby Devices / Bluetooth permissions first.");
        }
    }

    private final BluetoothHidDevice.Callback hidCallback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
            appRegistered = registered;
            if (registered) {
                notifyStatus(true, "Touch HID Ready! Unpair old v1 pairing, pair fresh, then Connect.");
            } else {
                connectedHost = null;
                notifyStatus(false, "Touch HID unregistered.");
            }
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                connectedHost = device;
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (connectedHost != null && device != null
                        && connectedHost.getAddress().equals(device.getAddress())) {
                    connectedHost = null;
                }
            }
            mainHandler.post(() -> {
                if (listener != null) listener.onConnectionChanged(device, state);
            });
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            if (hidDevice == null) return;
            try {
                if (id == REPORT_ID_MAX_CONTACTS) {
                    hidDevice.replyReport(device, type, id, new byte[]{1});
                } else if (id == REPORT_ID_TOUCH) {
                    hidDevice.replyReport(device, type, id, new byte[]{0, 0, 0, 0, 0, 0, 0});
                } else if (id == REPORT_ID_KEYBOARD) {
                    hidDevice.replyReport(device, type, id, new byte[]{0, 0, 0, 0, 0, 0, 0, 0});
                } else {
                    hidDevice.replyReport(device, type, id, new byte[]{0, 0});
                }
            } catch (SecurityException ignored) {}
        }
    };

    // --- Instant, Zero-Drift Absolute Touchscreen Primitives ---

    private boolean sendTouchPacket(boolean tipDown, int xAbs, int yAbs, int contactCount) {
        BluetoothHidDevice dev = hidDevice;
        BluetoothDevice host = connectedHost;
        if (dev == null || host == null) return false;

        int cx = Math.max(0, Math.min(10000, xAbs));
        int cy = Math.max(0, Math.min(10000, yAbs));
        byte flags = tipDown ? (byte) 0x03 : (byte) 0x00; // Tip Switch (bit 0) | In Range (bit 1)
        byte[] report = new byte[]{
                flags,
                (byte) 0x00,                // Contact Identifier = 0
                (byte) (cx & 0xFF),         // X LSB
                (byte) ((cx >> 8) & 0xFF),  // X MSB
                (byte) (cy & 0xFF),         // Y LSB
                (byte) ((cy >> 8) & 0xFF),  // Y MSB
                (byte) contactCount         // Contact Count = 1 on both press & release frames
        };
        try {
            return dev.sendReport(host, REPORT_ID_TOUCH, report);
        } catch (SecurityException se) {
            return false;
        }
    }

    /** Instant pinpoint tap at exact (0..10000, 0..10000) screen coordinates — 60ms total! */
    public boolean tapAbsoluteSync(int xAbs, int yAbs) {
        if (!isConnected() || abortFlag.get()) return false;
        if (!sendTouchPacket(true, xAbs, yAbs, 1)) return false;
        sleepQuiet(55L);
        boolean upOk = sendTouchPacket(false, xAbs, yAbs, 1);
        sleepQuiet(25L);
        return upOk;
    }

    /** Smooth vertical swipe up (scroll down on screen). */
    public boolean swipeUpSync() {
        if (!isConnected() || abortFlag.get()) return false;
        int x = 5000;
        int startY = 7200;
        int endY = 3000;
        int steps = 14;
        for (int i = 0; i <= steps; i++) {
            if (abortFlag.get() || !isConnected()) break;
            int y = startY + ((endY - startY) * i) / steps;
            sendTouchPacket(true, x, y, 1);
            sleepQuiet(16L);
        }
        sendTouchPacket(false, x, endY, 1);
        sleepQuiet(35L);
        return !abortFlag.get();
    }

    // --- Native Android Back Key (Consumer Usage 0x0224 AC Back) ---

    public boolean sendBackSync() {
        BluetoothHidDevice dev = hidDevice;
        BluetoothDevice host = connectedHost;
        if (dev == null || host == null || abortFlag.get()) return false;
        try {
            dev.sendReport(host, REPORT_ID_CONSUMER, new byte[]{(byte) 0x24, (byte) 0x02});
            sleepQuiet(55L);
            dev.sendReport(host, REPORT_ID_CONSUMER, new byte[]{0x00, 0x00});
            sleepQuiet(35L);
            return true;
        } catch (SecurityException se) {
            return false;
        }
    }

    // --- Bluetooth HID Keyboard Typing (Instant Amounts like "10", "11", "12") ---

    public boolean typeStringSync(String text) {
        BluetoothHidDevice dev = hidDevice;
        BluetoothDevice host = connectedHost;
        if (dev == null || host == null || text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            if (abortFlag.get() || !isConnected()) return false;
            byte usage = charToHidUsage(text.charAt(i));
            if (usage == 0) continue;
            try {
                dev.sendReport(host, REPORT_ID_KEYBOARD, new byte[]{0, 0, usage, 0, 0, 0, 0, 0});
                sleepQuiet(35L);
                dev.sendReport(host, REPORT_ID_KEYBOARD, new byte[]{0, 0, 0, 0, 0, 0, 0, 0});
                sleepQuiet(45L);
            } catch (SecurityException se) {
                return false;
            }
        }
        return true;
    }

    private byte charToHidUsage(char c) {
        if (c >= '1' && c <= '9') return (byte) (0x1E + (c - '1'));
        if (c == '0') return (byte) 0x27;
        if (c == '.') return (byte) 0x37;
        if (c == '\n') return (byte) 0x28; // Enter
        if (c >= 'a' && c <= 'z') return (byte) (0x04 + (c - 'a'));
        if (c >= 'A' && c <= 'Z') return (byte) (0x04 + (c - 'A'));
        return 0;
    }

    public boolean sleepInterruptible(long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (abortFlag.get()) return false;
            long slice = Math.min(50L, end - System.currentTimeMillis());
            if (slice > 0) sleepQuiet(slice);
        }
        return !abortFlag.get();
    }

    private void sleepQuiet(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {}
    }

    private void notifyStatus(boolean registered, String msg) {
        mainHandler.post(() -> {
            if (listener != null) listener.onHidStatusChanged(registered, msg);
        });
    }
}
