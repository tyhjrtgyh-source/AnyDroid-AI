package com.anydroid.ai.storage;

import android.content.Context;
import android.content.SharedPreferences;
import com.anydroid.ai.model.QuickChip;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

public class ChipStore {
    private static final String PREF = "anydroid_chips";
    private static final String KEY_LIST = "chips_json";
    private final SharedPreferences prefs;

    public ChipStore(Context ctx) {
        this.prefs = ctx.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
        ensureDefaults();
    }

    private void ensureDefaults() {
        if (!prefs.contains(KEY_LIST)) {
            List<QuickChip> list = new ArrayList<>();
            list.add(new QuickChip("c_bat", "!查电量", "!dumpsys battery | grep -E 'level|temperature|status'"));
            list.add(new QuickChip("c_health", "电池体检", "帮我检查手机电池健康、温度和当前耗电情况"));
            list.add(new QuickChip("c_notif", "读最新通知", "帮我读取通知栏里最近的几条关键通知和验证码"));
            list.add(new QuickChip("c_clean", "后台体检", "查一下有哪些占内存或常驻后台的第三方应用，列出清单先别乱杀"));
            list.add(new QuickChip("c_adb", "!开无线ADB", "!setprop service.adb.tcp.port 5555 && stop adbd && start adbd && ip -4 addr show wlan0 | grep inet"));
            saveAll(list);
        }
    }

    public List<QuickChip> listAll() {
        List<QuickChip> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs.getString(KEY_LIST, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(QuickChip.fromJson(o));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public void saveAll(List<QuickChip> chips) {
        JSONArray arr = new JSONArray();
        for (QuickChip c : chips) {
            try { arr.put(c.toJson()); } catch (Throwable ignored) {}
        }
        prefs.edit().putString(KEY_LIST, arr.toString()).apply();
    }

    public void addChip(String label, String prompt) {
        List<QuickChip> list = listAll();
        list.add(new QuickChip(UUID.randomUUID().toString(), label.trim(), prompt.trim()));
        saveAll(list);
    }

    public void deleteChip(String id) {
        List<QuickChip> list = listAll();
        for (int i = 0; i < list.size(); i++) {
            if (id != null && id.equals(list.get(i).id)) {
                list.remove(i);
                break;
            }
        }
        saveAll(list);
    }
}
