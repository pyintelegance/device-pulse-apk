package com.antigravity.devicepulse;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import androidx.appcompat.app.AppCompatActivity;
import java.util.Arrays;
import java.util.Locale;
import org.json.JSONObject;

public class MainActivity extends AppCompatActivity {
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.addJavascriptInterface(new SystemBridge(), "AndroidSystem");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    public class SystemBridge {
        @JavascriptInterface
        public String getDeviceJson() {
            JSONObject root = new JSONObject();
            try {
                String manufacturer = capFirst(Build.MANUFACTURER);
                String model = Build.MODEL != null ? Build.MODEL : "Unknown";
                String fullTitle = model.toLowerCase(Locale.ROOT).startsWith(manufacturer.toLowerCase(Locale.ROOT))
                        ? model
                        : (manufacturer + " " + model);

                root.put("title", fullTitle.trim());
                root.put("manufacturer", manufacturer);
                root.put("brand", capFirst(Build.BRAND));
                root.put("model", model);
                root.put("device", Build.DEVICE);
                root.put("product", Build.PRODUCT);
                root.put("board", Build.BOARD);
                root.put("hardware", Build.HARDWARE);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    root.put("soc", Build.SOC_MODEL);
                } else {
                    root.put("soc", Build.HARDWARE);
                }

                root.put("androidVersion", Build.VERSION.RELEASE);
                root.put("sdkInt", Build.VERSION.SDK_INT);
                root.put("securityPatch", Build.VERSION.SECURITY_PATCH);
                root.put("buildId", Build.DISPLAY);
                root.put("abis", Arrays.toString(Build.SUPPORTED_ABIS));
                root.put("cpuCores", Runtime.getRuntime().availableProcessors());
                root.put("uptimeMin", Math.round(SystemClock.elapsedRealtime() / 60000.0));
                root.put("locale", Locale.getDefault().toString());

                // RAM
                ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    root.put("ramTotalGb", round2(mi.totalMem / (1024.0 * 1024.0 * 1024.0)));
                    root.put("ramAvailGb", round2(mi.availMem / (1024.0 * 1024.0 * 1024.0)));
                    root.put("lowMemory", mi.lowMemory);
                }

                // Internal Storage
                StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
                long totalBytes = stat.getBlockCountLong() * stat.getBlockSizeLong();
                long availBytes = stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
                root.put("storageTotalGb", round1(totalBytes / (1024.0 * 1024.0 * 1024.0)));
                root.put("storageAvailGb", round1(availBytes / (1024.0 * 1024.0 * 1024.0)));

                // Screen
                DisplayMetrics dm = getResources().getDisplayMetrics();
                root.put("screenWidth", dm.widthPixels);
                root.put("screenHeight", dm.heightPixels);
                root.put("dpi", dm.densityDpi);

                // Battery
                IntentFilter iFilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
                Intent battery = registerReceiver(null, iFilter);
                if (battery != null) {
                    int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                    int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                    int tempTenths = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                    int voltMv = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
                    boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING
                            || status == BatteryManager.BATTERY_STATUS_FULL;
                    root.put("batteryPct", scale > 0 ? Math.round((level * 100f) / scale) : -1);
                    root.put("charging", charging);
                    root.put("batteryTempC", round1(tempTenths / 10.0));
                    root.put("batteryVoltMv", voltMv);
                }

                // Network
                root.put("network", getNetworkType());
            } catch (Exception e) {
                try {
                    root.put("error", String.valueOf(e.getMessage()));
                } catch (Exception ignored) {}
            }
            return root.toString();
        }
    }

    private String getNetworkType() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return "Unknown";
            Network net = cm.getActiveNetwork();
            if (net == null) return "Offline";
            NetworkCapabilities nc = cm.getNetworkCapabilities(net);
            if (nc == null) return "Offline";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "Mobile Data";
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "Ethernet";
            return "Connected";
        } catch (Exception e) {
            return "Unknown";
        }
    }

    private static String capFirst(String s) {
        if (s == null || s.isEmpty()) return "Unknown";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
