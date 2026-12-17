package com.mayur.desktop;

import android.Manifest;
import android.app.ActivityOptions;
import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Process;
import android.os.StatFs;
import android.provider.Settings;
import android.webkit.JavascriptInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Bridge {
    final MainActivity a;
    boolean torchOn = false;

    Bridge(MainActivity a) {
        this.a = a;
    }

    @JavascriptInterface
    public String getApps() {
        JSONArray arr = new JSONArray();
        try {
            PackageManager pm = a.getPackageManager();
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
            for (ResolveInfo r : list) {
                ActivityInfo ai = r.activityInfo;
                if (ai.packageName.equals(a.getPackageName())) continue;
                long v = 0;
                try {
                    v = pm.getPackageInfo(ai.packageName, 0).lastUpdateTime;
                } catch (Exception ignored) {
                }
                JSONObject o = new JSONObject();
                o.put("p", ai.packageName);
                o.put("a", ai.name);
                o.put("n", String.valueOf(r.loadLabel(pm)));
                o.put("v", v);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        return arr.toString();
    }

    @JavascriptInterface
    public boolean launch(String pkg, String act, boolean free, int x, int y, int w, int h) {
        final Intent i = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(new ComponentName(pkg, act))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        Bundle opts = null;
        if (free) {
            try {
                float d = a.getResources().getDisplayMetrics().density;
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setLaunchBounds(new Rect(Math.round(x * d), Math.round(y * d),
                        Math.round((x + w) * d), Math.round((y + h) * d)));
                try {
                    ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(o, 5);
                } catch (Throwable ignored) {
                }
                opts = o.toBundle();
            } catch (Throwable ignored) {
            }
        }
        final Bundle fo = opts;
        a.runOnUiThread(() -> {
            try {
                a.startActivity(i, fo);
            } catch (Exception e) {
                try {
                    a.startActivity(i);
                } catch (Exception ignored) {
                }
            }
        });
        return true;
    }

    @JavascriptInterface
    public void appInfo(String pkg) {
        start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg)));
    }

    @JavascriptInterface
    public void uninstall(String pkg) {
        start(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
    }

    void start(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.runOnUiThread(() -> {
            try {
                a.startActivity(i);
            } catch (Exception ignored) {
            }
        });
    }

    @JavascriptInterface
    public void openSettings(String which) {
        Intent i;
        switch (which) {
            case "notif":
                i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
                break;
            case "usage":
                i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
                break;
            case "write":
                i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + a.getPackageName()));
                break;
            case "home":
                i = new Intent(Settings.ACTION_HOME_SETTINGS);
                break;
            case "dev":
                i = new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
                break;
            case "wifi":
                i = Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                        : new Intent(Settings.ACTION_WIFI_SETTINGS);
                break;
            case "bt":
                i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                break;
            case "dnd":
                i = new Intent("android.settings.ZEN_MODE_SETTINGS");
                break;
            case "display":
                i = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
                break;
            case "volume":
                i = Build.VERSION.SDK_INT >= 29 ? new Intent(Settings.Panel.ACTION_VOLUME)
                        : new Intent(Settings.ACTION_SOUND_SETTINGS);
                break;
            default:
                i = new Intent(Settings.ACTION_SETTINGS);
        }
        start(i);
    }

    boolean hasUsage() {
        try {
            AppOpsManager ao = (AppOpsManager) a.getSystemService(Context.APP_OPS_SERVICE);
            int m;
            if (Build.VERSION.SDK_INT >= 29) {
                m = ao.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), a.getPackageName());
            } else {
                m = ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), a.getPackageName());
            }
            return m == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    boolean hasNotif() {
        String flat = Settings.Secure.getString(a.getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(a.getPackageName());
    }

    @JavascriptInterface
    public String permStatus() {
        JSONObject o = new JSONObject();
        try {
            PackageManager pm = a.getPackageManager();
            ContentResolver cr = a.getContentResolver();
            o.put("notif", hasNotif());
            o.put("usage", hasUsage());
            o.put("loc", a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED);
            o.put("write", Settings.System.canWrite(a));
            ResolveInfo home = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
            o.put("home", home != null && home.activityInfo != null && a.getPackageName().equals(home.activityInfo.packageName));
            boolean free = pm.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
                    || Settings.Global.getInt(cr, "enable_freeform_support", 0) == 1
                    || Settings.Global.getInt(cr, "force_resizable_activities", 0) == 1;
            o.put("free", free);
            o.put("sdk", Build.VERSION.SDK_INT);
            o.put("brand", Build.MANUFACTURER + " " + Build.MODEL);
        } catch (Exception ignored) {
        }
        return o.toString();
    }

    @JavascriptInterface
    public String getRunning() {
        if (!hasUsage()) return "null";
        try {
            UsageStatsManager um = (UsageStatsManager) a.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            UsageEvents ev = um.queryEvents(now - 8 * 3600_000L, now);
            Map<String, Integer> last = new HashMap<>();
            Map<String, Long> lastT = new HashMap<>();
            UsageEvents.Event e = new UsageEvents.Event();
            String me = a.getPackageName();
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                int t = e.getEventType();
                if (t == 1 || t == 2 || t == 23 || t == 24) {
                    String p = e.getPackageName();
                    if (p.equals(me)) continue;
                    last.put(p, t);
                    lastT.put(p, e.getTimeStamp());
                }
            }
            JSONArray vis = new JSONArray();
            String top = null;
            long topT = 0;
            for (Map.Entry<String, Integer> en : last.entrySet()) {
                int t = en.getValue();
                if (t == 1 || t == 2) {
                    vis.put(en.getKey());
                    long ts = lastT.get(en.getKey());
                    if (t == 1 && ts > topT) {
                        topT = ts;
                        top = en.getKey();
                    }
                }
            }
            JSONObject o = new JSONObject();
            o.put("run", vis);
            o.put("top", top == null ? "" : top);
            return o.toString();
        } catch (Exception e) {
            return "null";
        }
    }

    @JavascriptInterface
    public void requestLocation() {
        a.runOnUiThread(() -> a.requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, 3));
    }

    @JavascriptInterface
    public String getLocation() {
        if (a.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            return "";
        try {
            LocationManager lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER}) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                } catch (Exception ignored) {
                }
            }
            if (best == null) return "";
            return best.getLatitude() + "," + best.getLongitude();
        } catch (Exception e) {
            return "";
        }
    }

    @JavascriptInterface
    public boolean torch(boolean on) {
        try {
            CameraManager cm = (CameraManager) a.getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean f = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (f != null && f) {
                    cm.setTorchMode(id, on);
                    torchOn = on;
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    @JavascriptInterface
    public int getBrightness() {
        try {
            return Math.round(Settings.System.getInt(a.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) * 100f / 255f);
        } catch (Exception e) {
            return 70;
        }
    }

    @JavascriptInterface
    public boolean setBrightness(int pct) {
        if (!Settings.System.canWrite(a)) {
            openSettings("write");
            return false;
        }
        try {
            ContentResolver cr = a.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, Math.max(5, Math.min(255, Math.round(pct * 255f / 100f))));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public void expandNotifications() {
        a.runOnUiThread(() -> {
            try {
                Object sb = a.getSystemService("statusbar");
                Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sb);
            } catch (Throwable ignored) {
            }
        });
    }

    @JavascriptInterface
    public String getStorage() {
        try {
            StatFs s = new StatFs(Environment.getDataDirectory().getPath());
            double t = s.getTotalBytes() / 1e9, f = s.getAvailableBytes() / 1e9;
            return "{\"u\":" + Math.round(t - f) + ",\"t\":" + Math.round(t) + "}";
        } catch (Exception e) {
            return "null";
        }
    }

    @JavascriptInterface
    public String getBattery() {
        return a.lastBattery;
    }

    @JavascriptInterface
    public void setImmersive(boolean on) {
        a.prefs.edit().putBoolean("immersive", on).apply();
        a.runOnUiThread(a::applyBars);
    }

    @JavascriptInterface
    public boolean getImmersive() {
        return a.immersive();
    }

    @JavascriptInterface
    public String getNotifs() {
        NotifService s = NotifService.inst;
        return s == null ? "[]" : s.listJson();
    }

    @JavascriptInterface
    public void openNotif(String key) {
        NotifService s = NotifService.inst;
        if (s != null) s.open(key);
    }

    @JavascriptInterface
    public void dismissNotif(String key) {
        NotifService s = NotifService.inst;
        if (s != null) s.dismiss(key);
    }

    @JavascriptInterface
    public void clearNotifs() {
        NotifService s = NotifService.inst;
        if (s != null) s.clearAll();
    }

    @JavascriptInterface
    public String getMedia() {
        NotifService s = NotifService.inst;
        return s == null ? "null" : s.mediaJson();
    }

    @JavascriptInterface
    public void media(String cmd) {
        NotifService s = NotifService.inst;
        if (s != null) s.mediaCmd(cmd);
    }
}
