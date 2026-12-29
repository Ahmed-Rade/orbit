package com.ahmed.zenallinone;

import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.nfc.NfcAdapter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.telephony.euicc.EuiccManager;
import android.util.DisplayMetrics;
import android.util.Size;
import android.view.Display;
import android.view.WindowManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Collects full device status/info without dangerous permissions.
 * Rows are String[]{label, value}; a label starting with "##" is a section header.
 * Every probe is guarded: failures report "Unavailable", never crash.
 */
public final class DeviceReport {
    private DeviceReport() {}

    private static final String[][] AR = {
            {"Device", "الجهاز"},
            {"Manufacturer", "الشركة المصنّعة"},
            {"Brand", "العلامة التجارية"},
            {"Model", "الطراز"},
            {"Product", "المنتج"},
            {"Board", "اللوحة"},
            {"Hardware", "العتاد"},
            {"Bootloader", "محمّل الإقلاع"},
            {"System", "النظام"},
            {"Android version", "إصدار Android"},
            {"API level", "مستوى API"},
            {"Security patch", "تصحيح الأمان"},
            {"Build ID", "معرّف الإصدار"},
            {"Build fingerprint", "بصمة الإصدار"},
            {"Build type", "نوع الإصدار"},
            {"Kernel", "النواة"},
            {"Kernel (full)", "النواة (كاملة)"},
            {"Font scale", "حجم الخط"},
            {"Night mode", "الوضع الليلي"},
            {"On (dark)", "مفعّل (داكن)"},
            {"Off (light)", "متوقف (فاتح)"},
            {"Locales", "اللغات والمناطق"},
            {"Thermal status", "الحالة الحرارية"},
            {"CPU & Memory", "المعالج والذاكرة"},
            {"CPU cores", "أنوية المعالج"},
            {"CPU ABIs", "معماريات المعالج"},
            {"CPU model", "طراز المعالج"},
            {"CPU hardware", "عتاد المعالج"},
            {"Per-core max freq", "أقصى تردد لكل نواة"},
            {"RAM total", "إجمالي RAM"},
            {"RAM available", "RAM المتاحة"},
            {"RAM used", "RAM المستخدمة"},
            {"Low memory", "الذاكرة منخفضة"},
            {"Yes", "نعم"},
            {"No", "لا"},
            {"Low-memory threshold", "حد انخفاض الذاكرة"},
            {"Storage", "التخزين"},
            {"Internal storage total", "إجمالي التخزين الداخلي"},
            {"Internal storage free", "التخزين الداخلي المتاح"},
            {"Internal storage used", "التخزين الداخلي المستخدم"},
            {"Internal storage", "التخزين الداخلي"},
            {"Storage volumes", "وحدات التخزين"},
            {"Locale & Time", "المنطقة والوقت"},
            {"Locale", "الإعدادات المحلية"},
            {"Language", "اللغة"},
            {"Timezone", "المنطقة الزمنية"},
            {"Uptime", "مدة التشغيل"},
            {"Boot count", "عدد مرات الإقلاع"},
            {"Battery", "البطارية"},
            {"Battery level", "مستوى البطارية"},
            {"Status", "الحالة"},
            {"Health", "صحة البطارية"},
            {"Temperature", "درجة الحرارة"},
            {"Voltage", "الجهد"},
            {"Technology", "التقنية"},
            {"Plugged", "مصدر الشحن"},
            {"Charge cycles", "دورات الشحن"},
            {"Current now", "التيار الحالي"},
            {"Charge remaining", "الشحنة المتبقية"},
            {"Full capacity (est.)", "السعة الكاملة (تقديرية)"},
            {"Energy remaining", "الطاقة المتبقية"},
            {"Charging now", "قيد الشحن الآن"},
            {"Full charge in", "يكتمل الشحن خلال"},
            {"Display", "الشاشة"},
            {"Resolution", "الدقة"},
            {"Density", "الكثافة"},
            {"Refresh rate", "معدل التحديث"},
            {"Supported refresh rates", "معدلات التحديث المدعومة"},
            {"Approx. screen size", "حجم الشاشة التقريبي"},
            {"Current mode", "الوضع الحالي"},
            {"Display modes", "أوضاع العرض"},
            {"HDR display", "شاشة HDR"},
            {"Wide color gamut", "نطاق ألوان واسع"},
            {"HDR formats", "صيغ HDR"},
            {"None", "لا يوجد"},
            {"HDR peak luminance", "ذروة سطوع HDR"},
            {"HDR max average luminance", "أقصى متوسط سطوع HDR"},
            {"Color mode", "وضع الألوان"},
            {"Default", "افتراضي"},
            {"Network", "الشبكة"},
            {"Connection", "الاتصال"},
            {"IP addresses", "عناوين IP"},
            {"On", "مفعّل"},
            {"Off", "متوقف"},
            {"Wi-Fi network", "شبكة Wi-Fi"},
            {"Not connected", "غير متصل"},
            {"Wi-Fi link speed", "سرعة اتصال Wi-Fi"},
            {"Wi-Fi frequency", "تردد Wi-Fi"},
            {"Wi-Fi signal", "قوة إشارة Wi-Fi"},
            {"Network operator", "مشغّل الشبكة"},
            {"SIM operator", "مشغّل الشريحة"},
            {"SIM state", "حالة الشريحة"},
            {"Phone type", "نوع الهاتف"},
            {"Mobile network type", "نوع شبكة الهاتف"},
            {"SIM slots / modems", "منافذ الشرائح / أجهزة المودم"},
            {"Sensors & Cameras", "المستشعرات والكاميرات"},
            {"Sensor count", "عدد المستشعرات"},
            {"Sensors", "المستشعرات"},
            {"Camera count", "عدد الكاميرات"},
            {"Capabilities", "الإمكانات"},
            {"System feature count", "عدد ميزات النظام"},
            {"NFC card emulation (HCE)", "محاكاة بطاقة NFC (HCE)"},
            {"Bluetooth LE", "Bluetooth منخفض الطاقة"},
            {"Fingerprint sensor", "مستشعر البصمة"},
            {"Face unlock hardware", "عتاد فتح القفل بالوجه"},
            {"Iris scanner", "ماسح قزحية العين"},
            {"Biometric auth", "المصادقة الحيوية"},
            {"Telephony GSM", "اتصالات GSM"},
            {"Telephony CDMA", "اتصالات CDMA"},
            {"USB host", "وضع مضيف USB"},
            {"USB accessory", "وضع ملحق USB"},
            {"Hardware keystore", "مخزن المفاتيح العتادي"},
            {"StrongBox keystore", "مخزن مفاتيح StrongBox"},
            {"Vulkan hardware level", "مستوى عتاد Vulkan"},
            {"OpenGL ES ext. pack", "حزمة إضافات OpenGL ES"},
            {"Multitouch (jazzhand)", "اللمس المتعدد (خمس أصابع أو أكثر)"},
            {"Yes · On", "نعم · مفعّل"},
            {"Yes · Off", "نعم · متوقف"},
            {"Yes · state needs permission", "نعم · معرفة الحالة تتطلب إذنًا"},
            {"Yes · enabled", "نعم · مفعّل"},
            {"Yes · disabled", "نعم · متوقف"},
            {"This App", "هذا التطبيق"},
            {"App name", "اسم التطبيق"},
            {"Package", "اسم الحزمة"},
            {"App version", "إصدار التطبيق"},
            {"First installed", "أول تثبيت"},
            {"Last updated", "آخر تحديث"},
            {"App data size", "حجم بيانات التطبيق"},
            {"App cache size", "حجم ذاكرة التطبيق المؤقتة"},
            {"None (cool)", "لا يوجد (بارد)"},
            {"Light", "خفيفة"},
            {"Moderate", "متوسطة"},
            {"Severe", "شديدة"},
            {"Critical", "حرجة"},
            {"Emergency", "طارئة"},
            {"Shutdown", "إيقاف التشغيل"},
            {"Internal", "داخلي"},
            {"Unavailable", "غير متاح"},
            {"Unavailable (needs Android 14+)", "غير متاح (يتطلب Android 14 أو أحدث)"},
            {"Level 0 (limited)", "المستوى 0 (محدود)"},
            {"Level 1 (full)", "المستوى 1 (كامل)"},
            {"Ready (enrolled)", "جاهز (مسجَّل)"},
            {"Hardware present, none enrolled", "العتاد موجود ولا توجد بيانات مسجَّلة"},
            {"No biometric hardware", "لا يوجد عتاد للمصادقة الحيوية"},
            {"Hardware unavailable", "العتاد غير متاح"},
            {"Needs security update", "يحتاج إلى تحديث أمني"},
            {"None (offline)", "لا يوجد (غير متصل)"},
            {"Unknown", "غير معروف"},
            {"Mobile data", "بيانات الهاتف"},
            {"Other", "أخرى"},
            {"Ready", "جاهز"},
            {"No SIM", "لا توجد شريحة"},
            {"PIN required", "مطلوب رمز PIN"},
            {"PUK required", "مطلوب رمز PUK"},
            {"Network locked", "مقفلة على الشبكة"},
            {"Not ready", "غير جاهزة"},
            {"Permanently disabled", "معطّلة نهائيًا"},
            {"Card I/O error", "خطأ في قراءة البطاقة"},
            {"Card restricted", "البطاقة مقيّدة"},
            {"Unknown / none", "غير معروف / لا يوجد"},
            {"Camera", "الكاميرا"},
            {"Rear", "خلفية"},
            {"Front", "أمامية"},
            {"External", "خارجية"},
            {"Charging", "يتم الشحن"},
            {"Discharging", "يتم التفريغ"},
            {"Full", "مكتملة"},
            {"Not charging", "لا يتم الشحن"},
            {"Good", "جيدة"},
            {"Overheating", "حرارة مفرطة"},
            {"Dead", "تالفة"},
            {"Over voltage", "جهد زائد"},
            {"Cold", "باردة"},
            {"AC charger", "شاحن كهربائي"},
            {"Wireless", "لاسلكي"},
            {"Not plugged in", "غير موصول"},
    };

    /** Display-only translation; rows stay English internally. */
    static String tr(String s) {
        if (!CurrencyScreen.arabic()) return s;
        for (String[] p : AR) if (p[0].equals(s)) return p[1];
        if (s.startsWith("Camera ")) return "الكاميرا " + s.substring(7);
        return s;
    }

    private static void head(List<String[]> rows, String title) {
        rows.add(new String[]{"##" + title, ""});
    }

    private static void row(List<String[]> rows, String label, Object value) {
        String v = value == null ? "" : String.valueOf(value).trim();
        rows.add(new String[]{label, v.isEmpty() || "unknown".equalsIgnoreCase(v)
                ? "Unavailable" : v});
    }

    public static List<String[]> collect(Context c) {
        List<String[]> rows = new ArrayList<>();

        head(rows, "Device");
        row(rows, "Manufacturer", Build.MANUFACTURER);
        row(rows, "Brand", Build.BRAND);
        row(rows, "Model", Build.MODEL);
        row(rows, "Device", Build.DEVICE);
        row(rows, "Product", Build.PRODUCT);
        row(rows, "Board", Build.BOARD);
        row(rows, "Hardware", Build.HARDWARE);
        row(rows, "Bootloader", Build.BOOTLOADER);

        head(rows, "System");
        row(rows, "Android version", Build.VERSION.RELEASE);
        row(rows, "API level", Build.VERSION.SDK_INT);
        row(rows, "Security patch", Build.VERSION.SECURITY_PATCH);
        row(rows, "Build ID", Build.ID);
        row(rows, "Build fingerprint", Build.FINGERPRINT);
        row(rows, "Build type", Build.TYPE);
        row(rows, "Kernel", System.getProperty("os.version"));
        row(rows, "Kernel (full)", readFirstLine("/proc/version"));
        row(rows, "OpenGL ES", glEsVersion(c));
        try {
            Configuration cfg = c.getResources().getConfiguration();
            row(rows, "Font scale", String.format(Locale.US, "%.2f×", cfg.fontScale));
            int night = cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK;
            row(rows, "Night mode", night == Configuration.UI_MODE_NIGHT_YES ? "On (dark)"
                    : night == Configuration.UI_MODE_NIGHT_NO ? "Off (light)" : null);
            row(rows, "Locales", localesList(cfg));
        } catch (Exception e) {
            row(rows, "Font scale", null);
            row(rows, "Night mode", null);
            row(rows, "Locales", null);
        }
        row(rows, "Thermal status", thermalStatus(c));

        head(rows, "CPU & Memory");
        row(rows, "CPU cores", Runtime.getRuntime().availableProcessors());
        StringBuilder abis = new StringBuilder();
        for (String abi : Build.SUPPORTED_ABIS) {
            if (abis.length() > 0) abis.append(", ");
            abis.append(abi);
        }
        row(rows, "CPU ABIs", abis.toString());
        row(rows, "CPU model", cpuInfoField("model name", "Processor", "Hardware"));
        row(rows, "CPU hardware", cpuInfoField("Hardware"));
        row(rows, "Per-core max freq", coreMaxFreqs());
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            row(rows, "RAM total", fmtBytes(mi.totalMem));
            row(rows, "RAM available", fmtBytes(mi.availMem));
            row(rows, "RAM used", fmtBytes(mi.totalMem - mi.availMem));
            row(rows, "Low memory", mi.lowMemory ? "Yes" : "No");
            row(rows, "Low-memory threshold", fmtBytes(mi.threshold));
        } catch (Exception e) {
            row(rows, "RAM", null);
        }

        head(rows, "Storage");
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            long total = sf.getTotalBytes();
            long free = sf.getAvailableBytes();
            row(rows, "Internal storage total", fmtBytes(total));
            row(rows, "Internal storage free", fmtBytes(free));
            row(rows, "Internal storage used", fmtBytes(total - free)
                    + " (" + Math.round(100.0 * (total - free) / Math.max(1, total)) + "%)");
        } catch (Exception e) {
            row(rows, "Internal storage", null);
        }
        storageVolumes(c, rows);
        batterySection(c, rows);
        displaySection(c, rows);
        networkSection(c, rows);

        head(rows, "Locale & Time");
        row(rows, "Locale", Locale.getDefault().toString());
        row(rows, "Language", Locale.getDefault().getDisplayLanguage(Locale.ENGLISH));
        TimeZone tz = TimeZone.getDefault();
        row(rows, "Timezone", tz.getID() + " (" + tz.getDisplayName(Locale.ENGLISH) + ")");
        row(rows, "Uptime", fmtDuration(SystemClock.elapsedRealtime()));
        try {
            int boots = Settings.Global.getInt(c.getContentResolver(), Settings.Global.BOOT_COUNT);
            row(rows, "Boot count", boots);
        } catch (Exception e) {
            row(rows, "Boot count", null);
        }

        sensorsCamerasSection(c, rows);
        featuresSection(c, rows);
        appSection(c, rows);
        return rows;
    }

    // ---- Sections ----

    private static void batterySection(Context c, List<String[]> rows) {
        head(rows, "Battery");
        int levelPct = -1;
        try {
            Intent bat = c.registerReceiver(null,
                    new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat == null) throw new IllegalStateException("no battery intent");
            int level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) levelPct = Math.round(100f * level / scale);
            row(rows, "Battery level", levelPct >= 0 ? levelPct + "%" : null);
            row(rows, "Status", batteryStatus(bat.getIntExtra(BatteryManager.EXTRA_STATUS, -1)));
            row(rows, "Health", batteryHealth(bat.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)));
            int temp = bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            row(rows, "Temperature", temp == Integer.MIN_VALUE ? null
                    : String.format(Locale.US, "%.1f °C", temp / 10f));
            int volt = bat.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
            row(rows, "Voltage", volt > 0 ? volt + " mV" : null);
            row(rows, "Technology", bat.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY));
            row(rows, "Plugged", pluggedType(bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)));
            // Cycle count rides the sticky battery intent from API 34
            // (EXTRA_CYCLE_COUNT; there is no BATTERY_PROPERTY_* for it).
            int cycles = Build.VERSION.SDK_INT >= 34
                    ? bat.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1) : -1;
            row(rows, "Charge cycles", cycleCountLabel(Build.VERSION.SDK_INT, cycles));
        } catch (Exception e) {
            row(rows, "Battery", null);
        }
        try {
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            int currentUa = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
            row(rows, "Current now", currentUa == Integer.MIN_VALUE ? null
                    : String.format(Locale.US, "%+.0f mA", currentUa / 1000f));
            int chargeUah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
            int capacity = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            if (capacity <= 0 || capacity > 100) capacity = levelPct;
            row(rows, "Charge remaining", chargeUah <= 0 ? null
                    : String.format(Locale.US, "%.0f mAh", chargeUah / 1000f));
            row(rows, "Full capacity (est.)",
                    (chargeUah <= 0 || capacity <= 0) ? null
                            : String.format(Locale.US, "%.0f mAh",
                                    chargeUah / 1000f / (capacity / 100f)));
            long energyNwh = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER);
            row(rows, "Energy remaining", energyNwh <= 0 ? null
                    : String.format(Locale.US, "%.2f Wh", energyNwh / 1_000_000_000f));
            row(rows, "Charging now", bm.isCharging() ? "Yes" : "No");
            if (Build.VERSION.SDK_INT >= 28) {
                long etaMs = bm.computeChargeTimeRemaining();
                row(rows, "Full charge in", etaMs <= 0 ? null : fmtDuration(etaMs));
            }
        } catch (Exception e) {
            row(rows, "Current now", null);
            row(rows, "Charge remaining", null);
            row(rows, "Full capacity (est.)", null);
        }
    }

    private static void displaySection(Context c, List<String[]> rows) {
        head(rows, "Display");
        try {
            WindowManager wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            Display display = wm.getDefaultDisplay();
            DisplayMetrics dm = new DisplayMetrics();
            display.getRealMetrics(dm);
            row(rows, "Resolution", dm.widthPixels + " × " + dm.heightPixels + " px");
            row(rows, "Density", dm.densityDpi + " dpi (" + densityBucket(dm.densityDpi) + ")");
            row(rows, "Refresh rate", String.format(Locale.US, "%.0f Hz", display.getRefreshRate()));
            row(rows, "Supported refresh rates", supportedRefreshRates(display));
            if (dm.xdpi > 0 && dm.ydpi > 0) {
                double wIn = dm.widthPixels / dm.xdpi;
                double hIn = dm.heightPixels / dm.ydpi;
                row(rows, "Approx. screen size",
                        String.format(Locale.US, "%.1f inches", Math.hypot(wIn, hIn)));
            } else {
                row(rows, "Approx. screen size", null);
            }
            try {
                Display.Mode mode = display.getMode();
                row(rows, "Current mode", modeLabel(mode.getPhysicalWidth(),
                        mode.getPhysicalHeight(), mode.getRefreshRate()));
                row(rows, "Display modes", displayModesLabel(display));
            } catch (Exception e) {
                row(rows, "Display modes", null);
            }
            try {
                row(rows, "HDR display", display.isHdr() ? "Yes" : "No");
                row(rows, "Wide color gamut", display.isWideColorGamut() ? "Yes" : "No");
                Display.HdrCapabilities hdr = display.getHdrCapabilities();
                int[] hdrTypes = hdr.getSupportedHdrTypes();
                row(rows, "HDR formats", hdrTypes.length == 0 ? "None" : hdrFormatNames(hdrTypes));
                float maxLum = hdr.getDesiredMaxLuminance();
                row(rows, "HDR peak luminance", maxLum <= 0 ? null
                        : String.format(Locale.US, "%.0f nits", maxLum));
                float maxAvg = hdr.getDesiredMaxAverageLuminance();
                row(rows, "HDR max average luminance", maxAvg <= 0 ? null
                        : String.format(Locale.US, "%.0f nits", maxAvg));
            } catch (Exception e) {
                row(rows, "HDR display", null);
                row(rows, "Wide color gamut", null);
            }
            try {
                // Window color mode (API 26+); needs the Activity window.
                if (c instanceof android.app.Activity) {
                    row(rows, "Color mode", colorModeName(
                            ((android.app.Activity) c).getWindow().getColorMode()));
                }
            } catch (Exception e) {
                row(rows, "Color mode", null);
            }
        } catch (Exception e) {
            row(rows, "Display", null);
        }
    }

    private static void networkSection(Context c, List<String[]> rows) {
        head(rows, "Network");
        row(rows, "Connection", networkType(c));
        row(rows, "IP addresses", ipAddresses());
        wifiRows(c, rows);
        telephonyRows(c, rows);
    }

    private static void wifiRows(Context c, List<String[]> rows) {
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext()
                    .getSystemService(Context.WIFI_SERVICE);
            if (wm == null) throw new IllegalStateException("no wifi");
            row(rows, "Wi-Fi", wm.isWifiEnabled() ? "On" : "Off");
            WifiInfo info = wm.getConnectionInfo();
            if (info == null || info.getNetworkId() == -1) {
                row(rows, "Wi-Fi network", "Not connected");
                return;
            }
            String ssid = info.getSSID();
            if (ssid != null) ssid = ssid.replace("\"", "").trim();
            row(rows, "Wi-Fi SSID", (ssid == null || ssid.isEmpty()
                    || "<unknown ssid>".equals(ssid)) ? null : ssid);
            int speed = info.getLinkSpeed();
            row(rows, "Wi-Fi link speed", speed > 0 ? speed + " Mbps" : null);
            int freq = info.getFrequency();
            row(rows, "Wi-Fi frequency", freq > 0
                    ? freq + " MHz (" + bandName(freq) + ", ch " + wifiChannel(freq) + ")"
                    : null);
            int rssi = info.getRssi();
            row(rows, "Wi-Fi signal", rssi != 0 && rssi > -127 ? rssi + " dBm" : null);
        } catch (Exception e) {
            row(rows, "Wi-Fi", null);
        }
    }

    private static void telephonyRows(Context c, List<String[]> rows) {
        try {
            TelephonyManager tm = (TelephonyManager)
                    c.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm == null) throw new IllegalStateException("no telephony");
            row(rows, "Network operator", tm.getNetworkOperatorName());
            row(rows, "SIM operator", tm.getSimOperatorName());
            row(rows, "SIM state", simStateName(tm.getSimState()));
            row(rows, "Phone type", phoneTypeName(tm.getPhoneType()));
            try {
                row(rows, "Mobile network type", networkTypeName(tm.getDataNetworkType()));
            } catch (Exception e) {
                row(rows, "Mobile network type", null);
            }
            try {
                int modems = Build.VERSION.SDK_INT >= 30
                        ? tm.getActiveModemCount() : tm.getPhoneCount();
                row(rows, "SIM slots / modems", modems > 0 ? modems : null);
            } catch (Exception e) {
                row(rows, "SIM slots / modems", null);
            }
            row(rows, "eSIM", esimLabel(c));
        } catch (Exception e) {
            row(rows, "Network operator", null);
            row(rows, "SIM state", null);
        }
    }

    private static void sensorsCamerasSection(Context c, List<String[]> rows) {
        head(rows, "Sensors & Cameras");
        try {
            SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
            List<Sensor> sensors = sm.getSensorList(Sensor.TYPE_ALL);
            row(rows, "Sensor count", sensors.size());
            StringBuilder names = new StringBuilder();
            for (Sensor s : sensors) {
                if (names.length() > 0) names.append(", ");
                names.append(s.getName());
            }
            row(rows, "Sensors", names.toString());
        } catch (Exception e) {
            row(rows, "Sensors", null);
        }
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            String[] ids = cm.getCameraIdList();
            row(rows, "Camera count", ids.length);
            for (String id : ids) {
                try {
                    CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                    Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                    Size px = ch.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
                    StringBuilder v = new StringBuilder(facingName(facing));
                    if (px != null) {
                        double mp = px.getWidth() * (double) px.getHeight() / 1_000_000.0;
                        v.append(String.format(Locale.US, " · %.1f MP (%d × %d)",
                                mp, px.getWidth(), px.getHeight()));
                    }
                    row(rows, "Camera " + id, v.toString());
                } catch (Exception e) {
                    row(rows, "Camera " + id, null);
                }
            }
        } catch (Exception e) {
            row(rows, "Camera count", null);
        }
    }

    /**
     * Detailed capability rows. Presence comes from PackageManager system
     * features (no permission); live state is added only where it is
     * readable without a dangerous permission.
     */
    private static void featuresSection(Context c, List<String[]> rows) {
        head(rows, "Capabilities");
        PackageManager pm = c.getPackageManager();
        java.util.Map<String, Integer> featureVersions = new java.util.HashMap<>();
        try {
            FeatureInfo[] feats = pm.getSystemAvailableFeatures();
            for (FeatureInfo f : feats) {
                if (f.name != null) featureVersions.put(f.name, f.version);
            }
            row(rows, "System feature count", featureVersions.size());
        } catch (Exception e) {
            row(rows, "System feature count", null);
        }
        java.util.function.Function<String, Boolean> has =
                name -> featureVersions.containsKey(name);

        row(rows, "NFC", nfcLabel(c, has.apply(PackageManager.FEATURE_NFC)));
        row(rows, "NFC card emulation (HCE)",
                yesNo(has.apply(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)));
        row(rows, "Bluetooth", bluetoothLabel(c, has.apply(PackageManager.FEATURE_BLUETOOTH)));
        row(rows, "Bluetooth LE", yesNo(has.apply(PackageManager.FEATURE_BLUETOOTH_LE)));
        row(rows, "UWB (ultra-wideband)", yesNo(has.apply(PackageManager.FEATURE_UWB)));
        row(rows, "Fingerprint sensor", yesNo(has.apply(PackageManager.FEATURE_FINGERPRINT)));
        row(rows, "Face unlock hardware", yesNo(has.apply(PackageManager.FEATURE_FACE)));
        row(rows, "Iris scanner", yesNo(has.apply(PackageManager.FEATURE_IRIS)));
        row(rows, "Biometric auth", biometricLabel(c));
        row(rows, "GPS", yesNo(has.apply(PackageManager.FEATURE_LOCATION_GPS)));
        row(rows, "Wi-Fi Direct", yesNo(has.apply(PackageManager.FEATURE_WIFI_DIRECT)));
        row(rows, "Wi-Fi Aware", yesNo(has.apply(PackageManager.FEATURE_WIFI_AWARE)));
        row(rows, "Telephony GSM", yesNo(has.apply(PackageManager.FEATURE_TELEPHONY_GSM)));
        row(rows, "Telephony CDMA", yesNo(has.apply(PackageManager.FEATURE_TELEPHONY_CDMA)));
        row(rows, "USB host", yesNo(has.apply(PackageManager.FEATURE_USB_HOST)));
        row(rows, "USB accessory", yesNo(has.apply(PackageManager.FEATURE_USB_ACCESSORY)));
        row(rows, "MIDI", yesNo(has.apply(PackageManager.FEATURE_MIDI)));
        row(rows, "Hardware keystore",
                yesNo(has.apply(PackageManager.FEATURE_HARDWARE_KEYSTORE)));
        if (Build.VERSION.SDK_INT >= 28) {
            row(rows, "StrongBox keystore",
                    yesNo(has.apply(PackageManager.FEATURE_STRONGBOX_KEYSTORE)));
        }
        Integer vulkanVer = featureVersions.get(
                PackageManager.FEATURE_VULKAN_HARDWARE_VERSION);
        row(rows, "Vulkan", vulkanVer == null ? "No" : vulkanVersionName(vulkanVer));
        Integer vulkanLevel = featureVersions.get(
                PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL);
        if (vulkanLevel != null) {
            row(rows, "Vulkan hardware level", vulkanLevelName(vulkanLevel));
        }
        row(rows, "OpenGL ES ext. pack",
                yesNo(has.apply(PackageManager.FEATURE_OPENGLES_EXTENSION_PACK)));
        row(rows, "Multitouch (jazzhand)", yesNo(has.apply(
                PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND)));
    }

    private static String nfcLabel(Context c, boolean featurePresent) {
        if (!featurePresent) return "No";
        try {
            NfcAdapter adapter = NfcAdapter.getDefaultAdapter(c);
            if (adapter == null) return "Yes";
            return adapter.isEnabled() ? "Yes · On" : "Yes · Off";
        } catch (Exception e) {
            return "Yes";
        }
    }

    private static String bluetoothLabel(Context c, boolean featurePresent) {
        if (!featurePresent) return "No";
        try {
            BluetoothManager bm = (BluetoothManager)
                    c.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter adapter = bm == null ? null : bm.getAdapter();
            if (adapter == null) return "Yes";
            // Android 12+ gates adapter state behind BLUETOOTH_CONNECT,
            // which Orbit deliberately does not request.
            if (Build.VERSION.SDK_INT >= 31 && c.checkSelfPermission(
                    "android.permission.BLUETOOTH_CONNECT")
                    != PackageManager.PERMISSION_GRANTED) {
                return "Yes · state needs permission";
            }
            return adapter.isEnabled() ? "Yes · On" : "Yes · Off";
        } catch (Exception e) {
            return "Yes";
        }
    }

    private static String biometricLabel(Context c) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            BiometricManager bm = c.getSystemService(BiometricManager.class);
            if (bm == null) return null;
            int result = Build.VERSION.SDK_INT >= 30
                    ? bm.canAuthenticate(
                            BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    : bm.canAuthenticate();
            return biometricStatusName(result);
        } catch (Exception e) {
            return null;
        }
    }

    private static String esimLabel(Context c) {
        boolean feature = c.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_TELEPHONY_EUICC);
        if (!feature) return "No";
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                EuiccManager em = (EuiccManager)
                        c.getSystemService(Context.EUICC_SERVICE);
                if (em != null) return em.isEnabled() ? "Yes · enabled" : "Yes · disabled";
            } catch (Exception ignored) {}
        }
        return "Yes";
    }

    private static void appSection(Context c, List<String[]> rows) {
        head(rows, "This App");
        row(rows, "App name", "Orbit");
        row(rows, "Package", c.getPackageName());
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            row(rows, "App version", pi.versionName + " (" + pi.getLongVersionCode() + ")");
            row(rows, "First installed", new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH)
                    .format(new Date(pi.firstInstallTime)));
            row(rows, "Last updated", new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH)
                    .format(new Date(pi.lastUpdateTime)));
        } catch (Exception e) {
            row(rows, "App version", null);
        }
        try {
            row(rows, "App data size", fmtBytes(dirSize(c.getFilesDir(), new int[]{4000})));
        } catch (Exception e) {
            row(rows, "App data size", null);
        }
        try {
            row(rows, "App cache size", fmtBytes(dirSize(c.getCacheDir(), new int[]{4000})));
        } catch (Exception e) {
            row(rows, "App cache size", null);
        }
    }

    // ---- Probes & helpers ----

    private static String readFirstLine(String path) {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            String line = br.readLine();
            return line == null ? null : line.trim();
        } catch (Exception e) {
            return null;
        }
    }

    private static String cpuInfoField(String... keys) {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
            String line;
            java.util.Map<String, String> found = new java.util.HashMap<>();
            while ((line = br.readLine()) != null) {
                int colon = line.indexOf(':');
                if (colon <= 0) continue;
                String k = line.substring(0, colon).trim();
                String v = line.substring(colon + 1).trim();
                if (!v.isEmpty() && !found.containsKey(k)) found.put(k, v);
            }
            for (String key : keys) {
                String v = found.get(key);
                if (v != null && !v.isEmpty()) return v;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String coreMaxFreqs() {
        try {
            int cores = Runtime.getRuntime().availableProcessors();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < cores; i++) {
                String raw = readFirstLine("/sys/devices/system/cpu/cpu" + i
                        + "/cpufreq/cpuinfo_max_freq");
                if (sb.length() > 0) sb.append(", ");
                if (raw == null) {
                    sb.append("?");
                } else {
                    long khz = Long.parseLong(raw.trim());
                    sb.append(String.format(Locale.US, "%.2f GHz", khz / 1_000_000f));
                }
            }
            String s = sb.toString();
            return s.replace("?", "").replace(",", "").trim().isEmpty() ? null : s;
        } catch (Exception e) {
            return null;
        }
    }

    private static String thermalStatus(Context c) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
            switch (pm.getCurrentThermalStatus()) {
                case PowerManager.THERMAL_STATUS_NONE: return "None (cool)";
                case PowerManager.THERMAL_STATUS_LIGHT: return "Light";
                case PowerManager.THERMAL_STATUS_MODERATE: return "Moderate";
                case PowerManager.THERMAL_STATUS_SEVERE: return "Severe";
                case PowerManager.THERMAL_STATUS_CRITICAL: return "Critical";
                case PowerManager.THERMAL_STATUS_EMERGENCY: return "Emergency";
                case PowerManager.THERMAL_STATUS_SHUTDOWN: return "Shutdown";
                default: return null;
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static String glEsVersion(Context c) {
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            int v = am.getDeviceConfigurationInfo().reqGlEsVersion;
            if (v == 0) return null;
            return (v >> 16) + "." + (v & 0xFFFF);
        } catch (Exception e) {
            return null;
        }
    }

    private static String localesList(Configuration cfg) {
        try {
            android.os.LocaleList list = cfg.getLocales();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < list.size(); i++) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(list.get(i).toLanguageTag());
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static void storageVolumes(Context c, List<String[]> rows) {
        try {
            StorageManager sm = (StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
            List<StorageVolume> vols = sm.getStorageVolumes();
            row(rows, "Storage volumes", vols.size());
            for (StorageVolume v : vols) {
                StringBuilder sb = new StringBuilder();
                try { sb.append(v.getDescription(c)); } catch (Exception ignored) {}
                if (sb.length() == 0) sb.append(v.isPrimary() ? "Internal" : "Volume");
                sb.append(" · ").append(v.getState());
                if (v.isRemovable()) sb.append(" · removable");
                if (Build.VERSION.SDK_INT >= 30) {
                    try {
                        File dir = v.getDirectory();
                        if (dir != null) {
                            StatFs sf = new StatFs(dir.getPath());
                            sb.append(" · ").append(fmtBytes(sf.getAvailableBytes()))
                                    .append(" free of ").append(fmtBytes(sf.getTotalBytes()));
                        }
                    } catch (Exception ignored) {}
                }
                row(rows, "Volume: " + (v.isPrimary() ? "primary" : "secondary"),
                        sb.toString());
            }
        } catch (Exception e) {
            row(rows, "Storage volumes", null);
        }
    }

    private static String ipAddresses() {
        try {
            List<String> v4 = new ArrayList<>();
            List<String> v6 = new ArrayList<>();
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface ni = ifs.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr.isLoopbackAddress()) continue;
                    String host = addr.getHostAddress();
                    if (host == null) continue;
                    int pct = host.indexOf('%');
                    if (pct > 0) host = host.substring(0, pct);
                    String entry = host + " (" + ni.getName() + ")";
                    if (addr instanceof Inet4Address) v4.add(entry);
                    else if (addr instanceof Inet6Address) v6.add(entry);
                }
            }
            List<String> all = new ArrayList<>(v4);
            all.addAll(v6);
            return all.isEmpty() ? null : String.join(", ", all);
        } catch (Exception e) {
            return null;
        }
    }

    private static String supportedRefreshRates(Display display) {
        try {
            Set<Integer> rates = new LinkedHashSet<>();
            for (Display.Mode m : display.getSupportedModes()) {
                rates.add(Math.round(m.getRefreshRate()));
            }
            if (rates.isEmpty()) return null;
            List<Integer> sorted = new ArrayList<>(rates);
            Collections.sort(sorted);
            StringBuilder sb = new StringBuilder();
            for (int r : sorted) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(r).append(" Hz");
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** Distinct "1440 × 3120 @ 120 Hz" modes, highest refresh first. */
    private static String displayModesLabel(Display display) {
        Set<String> seen = new LinkedHashSet<>();
        List<Display.Mode> modes = new ArrayList<>();
        Collections.addAll(modes, display.getSupportedModes());
        Collections.sort(modes, (x, y) -> {
            int byRate = Float.compare(y.getRefreshRate(), x.getRefreshRate());
            if (byRate != 0) return byRate;
            return Integer.compare(y.getPhysicalWidth() * y.getPhysicalHeight(),
                    x.getPhysicalWidth() * x.getPhysicalHeight());
        });
        for (Display.Mode m : modes) {
            seen.add(modeLabel(m.getPhysicalWidth(), m.getPhysicalHeight(),
                    m.getRefreshRate()));
        }
        return seen.isEmpty() ? null : String.join(", ", seen);
    }

    private static String colorModeName(int mode) {
        // ActivityInfo.COLOR_MODE_* values, as returned by Window.getColorMode().
        switch (mode) {
            case 0: return "Default";
            case 1: return "Wide color gamut";
            case 2: return "HDR";
            default: return "Mode " + mode;
        }
    }

    // ---- Pure label helpers (package-private for WidgetDeviceTest) ----

    static String yesNo(boolean present) {
        return present ? "Yes" : "No";
    }

    /** -1/unknown cycles stay honest; pre-34 explains itself. */
    static String cycleCountLabel(int sdkInt, int cycles) {
        if (sdkInt < 34) return "Unavailable (needs Android 14+)";
        return cycles >= 0 ? String.valueOf(cycles) : null;
    }

    static String modeLabel(int widthPx, int heightPx, float refreshHz) {
        return widthPx + " × " + heightPx + " @ "
                + Math.round(refreshHz) + " Hz";
    }

    /**
     * Vulkan feature version packing: major in bits 31..22, minor in
     * 21..12, patch in 11..0 (VK_MAKE_VERSION layout).
     */
    static String vulkanVersionName(int packed) {
        if (packed <= 0) return "Yes";
        int major = (packed >> 22) & 0x3FF;
        int minor = (packed >> 12) & 0x3FF;
        int patch = packed & 0xFFF;
        return "Yes · Vulkan " + major + "." + minor
                + (patch > 0 ? "." + patch : "");
    }

    static String vulkanLevelName(int level) {
        switch (level) {
            case 0: return "Level 0 (limited)";
            case 1: return "Level 1 (full)";
            default: return "Level " + level;
        }
    }

    static String biometricStatusName(int result) {
        switch (result) {
            case BiometricManager.BIOMETRIC_SUCCESS:
                return "Ready (enrolled)";
            case BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED:
                return "Hardware present, none enrolled";
            case BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE:
                return "No biometric hardware";
            case BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE:
                return "Hardware unavailable";
            case BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED:
                return "Needs security update";
            default:
                return "Status " + result;
        }
    }

    static String hdrFormatNames(int[] types) {
        StringBuilder sb = new StringBuilder();
        for (int t : types) {
            if (sb.length() > 0) sb.append(", ");
            switch (t) {
                case Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION: sb.append("Dolby Vision"); break;
                case Display.HdrCapabilities.HDR_TYPE_HDR10: sb.append("HDR10"); break;
                case Display.HdrCapabilities.HDR_TYPE_HLG: sb.append("HLG"); break;
                case Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS: sb.append("HDR10+"); break;
                default: sb.append("Type ").append(t); break;
            }
        }
        return sb.toString();
    }

    /** Recursive size with a file-count budget so it stays fast. */
    private static long dirSize(File f, int[] budget) {
        if (f == null || budget[0]-- <= 0) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) total += dirSize(k, budget);
        return total;
    }

    private static String densityBucket(int dpi) {
        if (dpi <= 120) return "ldpi";
        if (dpi <= 160) return "mdpi";
        if (dpi <= 240) return "hdpi";
        if (dpi <= 320) return "xhdpi";
        if (dpi <= 480) return "xxhdpi";
        return "xxxhdpi";
    }

    private static String networkType(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network net = cm.getActiveNetwork();
            if (net == null) return "None (offline)";
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            if (caps == null) return "Unknown";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "Mobile data";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return "VPN";
            return "Other";
        } catch (Exception e) {
            return null;
        }
    }

    private static String bandName(int freqMhz) {
        if (freqMhz < 3000) return "2.4 GHz";
        if (freqMhz < 5925) return "5 GHz";
        return "6 GHz";
    }

    private static int wifiChannel(int freqMhz) {
        if (freqMhz == 2484) return 14;
        if (freqMhz < 3000) return (freqMhz - 2407) / 5;
        if (freqMhz < 5925) return (freqMhz - 5000) / 5;
        return (freqMhz - 5950) / 5;
    }

    private static String simStateName(int s) {
        switch (s) {
            case TelephonyManager.SIM_STATE_READY: return "Ready";
            case TelephonyManager.SIM_STATE_ABSENT: return "No SIM";
            case TelephonyManager.SIM_STATE_PIN_REQUIRED: return "PIN required";
            case TelephonyManager.SIM_STATE_PUK_REQUIRED: return "PUK required";
            case TelephonyManager.SIM_STATE_NETWORK_LOCKED: return "Network locked";
            case TelephonyManager.SIM_STATE_NOT_READY: return "Not ready";
            case TelephonyManager.SIM_STATE_PERM_DISABLED: return "Permanently disabled";
            case TelephonyManager.SIM_STATE_CARD_IO_ERROR: return "Card I/O error";
            case TelephonyManager.SIM_STATE_CARD_RESTRICTED: return "Card restricted";
            default: return null;
        }
    }

    private static String phoneTypeName(int t) {
        switch (t) {
            case TelephonyManager.PHONE_TYPE_GSM: return "GSM";
            case TelephonyManager.PHONE_TYPE_CDMA: return "CDMA";
            case TelephonyManager.PHONE_TYPE_SIP: return "SIP";
            case TelephonyManager.PHONE_TYPE_NONE: return "None";
            default: return null;
        }
    }

    private static String networkTypeName(int t) {
        switch (t) {
            case TelephonyManager.NETWORK_TYPE_LTE: return "LTE (4G)";
            case TelephonyManager.NETWORK_TYPE_NR: return "NR (5G)";
            case TelephonyManager.NETWORK_TYPE_UMTS: return "UMTS (3G)";
            case TelephonyManager.NETWORK_TYPE_HSPA: return "HSPA (3G)";
            case TelephonyManager.NETWORK_TYPE_HSPAP: return "HSPA+ (3G)";
            case TelephonyManager.NETWORK_TYPE_EDGE: return "EDGE (2G)";
            case TelephonyManager.NETWORK_TYPE_GPRS: return "GPRS (2G)";
            case TelephonyManager.NETWORK_TYPE_IWLAN: return "IWLAN (Wi-Fi calling)";
            case TelephonyManager.NETWORK_TYPE_UNKNOWN: return "Unknown / none";
            default: return "Type " + t;
        }
    }

    private static String facingName(Integer facing) {
        if (facing == null) return "Camera";
        switch (facing) {
            case CameraCharacteristics.LENS_FACING_BACK: return "Rear";
            case CameraCharacteristics.LENS_FACING_FRONT: return "Front";
            case CameraCharacteristics.LENS_FACING_EXTERNAL: return "External";
            default: return "Camera";
        }
    }

    static String fmtDuration(long ms) {
        long sec = ms / 1000;
        long d = sec / 86400;
        long h = (sec % 86400) / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        if (d > 0) return d + "d " + h + "h " + m + "m";
        if (h > 0) return h + "h " + m + "m " + s + "s";
        if (m > 0) return m + "m " + s + "s";
        return s + "s";
    }

    /** Clean plain-text report for clipboard/share, from the same rows shown on screen. */
    public static String toPlainText(List<String[]> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(SettingsScreen.t("Orbit device report", "تقرير جهاز Orbit")).append("\n");
        sb.append(SettingsScreen.t("Generated ", "أُنشئ في: ")).append(new SimpleDateFormat("d MMM yyyy, HH:mm:ss", Locale.ENGLISH)
                .format(new Date())).append("\n");
        for (String[] r : rows) {
            if (r[0].startsWith("##")) {
                sb.append("\n").append(tr(r[0].substring(2)).toUpperCase(Locale.ENGLISH)).append("\n");
            } else {
                sb.append(tr(r[0])).append(": ").append(tr(r[1])).append("\n");
            }
        }
        return sb.toString().trim();
    }

    private static String batteryStatus(int s) {
        switch (s) {
            case BatteryManager.BATTERY_STATUS_CHARGING: return "Charging";
            case BatteryManager.BATTERY_STATUS_DISCHARGING: return "Discharging";
            case BatteryManager.BATTERY_STATUS_FULL: return "Full";
            case BatteryManager.BATTERY_STATUS_NOT_CHARGING: return "Not charging";
            default: return null;
        }
    }

    private static String batteryHealth(int h) {
        switch (h) {
            case BatteryManager.BATTERY_HEALTH_GOOD: return "Good";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: return "Overheating";
            case BatteryManager.BATTERY_HEALTH_DEAD: return "Dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "Over voltage";
            case BatteryManager.BATTERY_HEALTH_COLD: return "Cold";
            default: return null;
        }
    }

    private static String pluggedType(int p) {
        switch (p) {
            case BatteryManager.BATTERY_PLUGGED_AC: return "AC charger";
            case BatteryManager.BATTERY_PLUGGED_USB: return "USB";
            case BatteryManager.BATTERY_PLUGGED_WIRELESS: return "Wireless";
            case 0: return "Not plugged in";
            default: return null;
        }
    }

    static String fmtBytes(long bytes) {
        if (bytes < 0) return "Unavailable";
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        double v = bytes;
        int u = 0;
        while (v >= 1024 && u < units.length - 1) { v /= 1024; u++; }
        return String.format(Locale.US, u == 0 ? "%.0f %s" : "%.2f %s", v, units[u]);
    }
}
