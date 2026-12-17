package com.mayur.desktop;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

public class NotifService extends NotificationListenerService {
    static NotifService inst;

    MediaSessionManager msm;
    MediaSessionManager.OnActiveSessionsChangedListener sessListener;
    MediaController mc;
    final Handler main = new Handler(Looper.getMainLooper());
    final MediaController.Callback mcb = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            pushMedia();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            pushMedia();
        }

        @Override
        public void onSessionDestroyed() {
            pick(null);
        }
    };

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        inst = this;
        push();
        setupMedia();
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        try {
            if (msm != null && sessListener != null) msm.removeOnActiveSessionsChangedListener(sessListener);
        } catch (Exception ignored) {
        }
        if (mc != null) mc.unregisterCallback(mcb);
        mc = null;
        if (inst == this) inst = null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        JSONObject o = toJson(sbn);
        if (o != null) MainActivity.emit("onNotifPosted", o.toString());
        push();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        push();
    }

    void push() {
        MainActivity.emit("onNotifs", listJson());
    }

    String label(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception e) {
            return pkg;
        }
    }

    JSONObject toJson(StatusBarNotification sbn) {
        try {
            if (sbn.getPackageName().equals(getPackageName())) return null;
            Notification n = sbn.getNotification();
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
            if (sbn.isOngoing()) return null;
            Bundle ex = n.extras;
            CharSequence t = ex.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence x = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (x == null) x = ex.getCharSequence(Notification.EXTRA_TEXT);
            if (t == null && x == null) return null;
            JSONObject o = new JSONObject();
            o.put("k", sbn.getKey());
            o.put("p", sbn.getPackageName());
            o.put("n", label(sbn.getPackageName()));
            o.put("t", t == null ? "" : t.toString());
            o.put("x", x == null ? "" : x.toString());
            o.put("w", sbn.getPostTime());
            o.put("c", sbn.isClearable());
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    String listJson() {
        JSONArray arr = new JSONArray();
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) {
                for (int i = all.length - 1; i >= 0; i--) {
                    JSONObject o = toJson(all[i]);
                    if (o != null) arr.put(o);
                }
            }
        } catch (Exception ignored) {
        }
        return arr.toString();
    }

    StatusBarNotification find(String key) {
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all != null) for (StatusBarNotification s : all) if (s.getKey().equals(key)) return s;
        } catch (Exception ignored) {
        }
        return null;
    }

    void open(String key) {
        main.post(() -> {
            StatusBarNotification s = find(key);
            if (s == null) return;
            Notification n = s.getNotification();
            PendingIntent pi = n.contentIntent;
            boolean ok = false;
            if (pi != null) {
                try {
                    if (Build.VERSION.SDK_INT >= 34) {
                        ActivityOptions o = ActivityOptions.makeBasic();
                        o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                        pi.send(this, 0, null, null, null, null, o.toBundle());
                    } else {
                        pi.send();
                    }
                    ok = true;
                } catch (Exception ignored) {
                }
            }
            if (!ok) {
                Intent li = getPackageManager().getLaunchIntentForPackage(s.getPackageName());
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(li);
                    } catch (Exception ignored) {
                    }
                }
            }
            if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) {
                try {
                    cancelNotification(key);
                } catch (Exception ignored) {
                }
            }
        });
    }

    void dismiss(String key) {
        main.post(() -> {
            try {
                cancelNotification(key);
            } catch (Exception ignored) {
            }
        });
    }

    void clearAll() {
        main.post(() -> {
            try {
                cancelAllNotifications();
            } catch (Exception ignored) {
            }
        });
    }

    void setupMedia() {
        try {
            msm = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(this, NotifService.class);
            sessListener = this::pick;
            msm.addOnActiveSessionsChangedListener(sessListener, cn, main);
            pick(msm.getActiveSessions(cn));
        } catch (Exception ignored) {
        }
    }

    void pick(List<MediaController> list) {
        if (list == null && msm != null) {
            try {
                list = msm.getActiveSessions(new ComponentName(this, NotifService.class));
            } catch (Exception ignored) {
            }
        }
        MediaController best = null;
        if (list != null) {
            for (MediaController c : list) {
                PlaybackState ps = c.getPlaybackState();
                if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) {
                    best = c;
                    break;
                }
            }
            if (best == null && !list.isEmpty()) best = list.get(0);
        }
        if (mc != null) {
            try {
                mc.unregisterCallback(mcb);
            } catch (Exception ignored) {
            }
        }
        mc = best;
        if (mc != null) mc.registerCallback(mcb, main);
        pushMedia();
    }

    void pushMedia() {
        MainActivity.emit("onMedia", mediaJson());
    }

    String mediaJson() {
        MediaController c = mc;
        if (c == null) return "null";
        try {
            JSONObject o = new JSONObject();
            MediaMetadata md = c.getMetadata();
            String title = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_TITLE);
            String artist = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_ARTIST);
            long dur = md == null ? 0 : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
            PlaybackState ps = c.getPlaybackState();
            o.put("t", title == null ? "" : title);
            o.put("ar", artist == null ? "" : artist);
            o.put("app", label(c.getPackageName()));
            o.put("pk", c.getPackageName());
            o.put("pl", ps != null && ps.getState() == PlaybackState.STATE_PLAYING);
            o.put("pos", ps == null ? 0 : ps.getPosition());
            o.put("dur", dur);
            return o.toString();
        } catch (Exception e) {
            return "null";
        }
    }

    void mediaCmd(String cmd) {
        main.post(() -> {
            MediaController c = mc;
            if (c == null) return;
            MediaController.TransportControls tc = c.getTransportControls();
            switch (cmd) {
                case "play":
                    tc.play();
                    break;
                case "pause":
                    tc.pause();
                    break;
                case "next":
                    tc.skipToNext();
                    break;
                case "prev":
                    tc.skipToPrevious();
                    break;
                case "open":
                    Intent li = getPackageManager().getLaunchIntentForPackage(c.getPackageName());
                    if (li != null) {
                        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        try {
                            startActivity(li);
                        } catch (Exception ignored) {
                        }
                    }
                    break;
            }
        });
    }
}
