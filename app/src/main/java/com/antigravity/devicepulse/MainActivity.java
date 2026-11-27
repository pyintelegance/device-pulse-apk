package com.antigravity.devicepulse;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Size;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import java.io.BufferedReader;
import java.io.FileReader;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity implements SensorEventListener {
    private WebView webView;
    private SensorManager sensorManager;
    private float lastLux = -1f;
    private float[] lastAccel = new float[]{0f, 0f, 0f};
    private boolean hasAccel = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        webView = new WebView(this);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        webView.addJavascriptInterface(new SystemBridge(), "AndroidSystem");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sensorManager != null) {
            Sensor light = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
            Sensor accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (light != null) sensorManager.registerListener(this, light, SensorManager.SENSOR_DELAY_NORMAL);
            if (accel != null) sensorManager.registerListener(this, accel, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_LIGHT) {
            lastLux = event.values[0];
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            lastAccel[0] = event.values[0];
            lastAccel[1] = event.values[1];
            lastAccel[2] = event.values[2];
            hasAccel = true;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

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
                int cores = Runtime.getRuntime().availableProcessors();
                root.put("cpuCores", cores);
                root.put("cpuFreqs", readCpuFrequencies(cores));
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

                // Screen & Refresh Rate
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

                // Network Deep Info
                fillNetworkInfo(root);

                // Cameras (hardware metadata only, no camera capture)
                root.put("cameras", readCameraSummary());

                // Audio Outputs & Volume
                fillAudioInfo(root);

                // Sensors & Live Readings
                fillSensorInfo(root);
            } catch (Exception e) {
                try {
                    root.put("error", String.valueOf(e.getMessage()));
                } catch (Exception ignored) {}
            }
            return root.toString();
        }
    }

    private String readCpuFrequencies(int cores) {
        List<String> freqs = new ArrayList<>();
        for (int i = 0; i < Math.min(cores, 8); i++) {
            String cur = readSysLine("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            if (cur != null) {
                try {
                    long mhz = Long.parseLong(cur.trim()) / 1000;
                    freqs.add(mhz + "MHz");
                } catch (NumberFormatException ignored) {}
            }
        }
        if (freqs.isEmpty()) return "Защищено SELinux";
        return String.join(", ", freqs);
    }

    private String readSysLine(String path) {
        try (BufferedReader br = new BufferedReader(new FileReader(path))) {
            return br.readLine();
        } catch (Exception e) {
            return null;
        }
    }

    private void fillNetworkInfo(JSONObject root) {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) {
                root.put("network", "Unknown");
                return;
            }
            Network net = cm.getActiveNetwork();
            if (net == null) {
                root.put("network", "Offline");
                return;
            }
            NetworkCapabilities nc = cm.getNetworkCapabilities(net);
            String type = "Connected";
            boolean vpn = false;
            int downMbps = 0;
            if (nc != null) {
                if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) type = "Wi-Fi";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) type = "Mobile Data";
                else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) type = "Ethernet";
                vpn = nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN);
                downMbps = Math.round(nc.getLinkDownstreamBandwidthKbps() / 1000f);
            }
            root.put("network", type + (vpn ? " + VPN" : ""));
            root.put("downMbps", downMbps);

            LinkProperties lp = cm.getLinkProperties(net);
            if (lp != null) {
                root.put("iface", lp.getInterfaceName() != null ? lp.getInterfaceName() : "—");
                List<String> ips = new ArrayList<>();
                for (LinkAddress la : lp.getLinkAddresses()) {
                    InetAddress addr = la.getAddress();
                    if (addr != null && !addr.isLoopbackAddress()) {
                        ips.add(addr.getHostAddress());
                    }
                }
                root.put("localIps", ips.isEmpty() ? "—" : String.join(", ", ips));
                List<String> dnsList = new ArrayList<>();
                for (InetAddress d : lp.getDnsServers()) {
                    dnsList.add(d.getHostAddress());
                }
                root.put("dns", dnsList.isEmpty() ? "—" : String.join(", ", dnsList));
            }
        } catch (Exception e) {
            try { root.put("network", "Unknown"); } catch (Exception ignored) {}
        }
    }

    private JSONArray readCameraSummary() {
        JSONArray arr = new JSONArray();
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return arr;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                Size pixelSize = cc.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
                String side = (facing != null && facing == CameraCharacteristics.LENS_FACING_FRONT)
                        ? "Фронтальная"
                        : "Основная";
                String mp = pixelSize != null
                        ? String.format(Locale.US, "%.1f MP (%dx%d)", (pixelSize.getWidth() * pixelSize.getHeight()) / 1_000_000.0, pixelSize.getWidth(), pixelSize.getHeight())
                        : "—";
                arr.put(side + " #" + id + ": " + mp);
            }
        } catch (Exception ignored) {}
        return arr;
    }

    private void fillAudioInfo(JSONObject root) {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int vol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            int maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            root.put("mediaVolPct", maxVol > 0 ? Math.round((vol * 100f) / maxVol) : 0);

            List<String> outs = new ArrayList<>();
            for (AudioDeviceInfo dev : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int t = dev.getType();
                if (t == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) outs.add("Динамик");
                else if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO) outs.add("Bluetooth");
                else if (t == AudioDeviceInfo.TYPE_WIRED_HEADSET || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_USB_HEADSET) outs.add("Наушники");
            }
            root.put("audioOut", outs.isEmpty() ? "Динамик" : String.join(", ", outs));
        } catch (Exception ignored) {}
    }

    private void fillSensorInfo(JSONObject root) {
        try {
            if (sensorManager == null) return;
            List<Sensor> all = sensorManager.getSensorList(Sensor.TYPE_ALL);
            root.put("sensorCount", all != null ? all.size() : 0);
            root.put("lux", lastLux >= 0 ? Math.round(lastLux) + " lx" : "Нет данных");
            if (hasAccel) {
                root.put("accel", String.format(Locale.US, "%.2f, %.2f, %.2f м/с²", lastAccel[0], lastAccel[1], lastAccel[2]));
            } else {
                root.put("accel", "Ожидание...");
            }
        } catch (Exception ignored) {}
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
