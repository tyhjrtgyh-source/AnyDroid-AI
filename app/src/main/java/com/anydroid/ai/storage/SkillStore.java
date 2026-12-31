package com.anydroid.ai.storage;

import com.anydroid.ai.model.SkillCard;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;

public class SkillStore {
    private final File rootDir;
    private final File stateFile;
    private final Map<String, SkillCard> builtIns = new LinkedHashMap<>();

    public SkillStore(File rootDir) {
        this.rootDir = rootDir;
        if (!rootDir.exists()) {
            rootDir.mkdirs();
        }
        this.stateFile = new File(rootDir, "_enabled_state.json");
        initBuiltIns();
    }

    private void initBuiltIns() {
        addBuiltIn(new SkillCard(
                "app-governance",
                "应用治理与包管理",
                "冻结/解冻应用、静默装卸、提取 APK 到下载目录、appops 权限管理",
                "# 应用治理与包管理\n"
                        + "- 列出第三方应用：`pm list packages -3`\n"
                        + "- 冻结/解冻流氓应用：`pm disable-user --user 0 <pkg>` / `pm enable <pkg>`\n"
                        + "- 提取已装 APK：`pm path <pkg>` 后 `cp <apk_path> /sdcard/Download/<pkg>.apk`\n"
                        + "- 权限与后台限制：`appops set <pkg> RUN_IN_BACKGROUND ignore`（Android 7+）\n"
                        + "- 强停与清缓存：`am force-stop <pkg>`；清理缓存前务必核对包名，禁止误清用户数据。",
                "", false, true));

        addBuiltIn(new SkillCard(
                "battery-magisk",
                "电池温控与 Magisk 守护脚本",
                "查真实电池容量循环/电流、管理 /data/adb/service.d/ 开机脚本、修改前强制留快照",
                "# 电池温控与 Magisk 守护脚本\n"
                        + "- 电池与真实容量：`dumpsys battery` + `cat /sys/class/power_supply/battery/charge_full /sys/class/power_supply/battery/charge_counter /sys/class/power_supply/battery/cycle_count 2>/dev/null`\n"
                        + "- 耗电唤醒排查：`dumpsys batterystats --charged | head -n 60`\n"
                        + "- 编写 Magisk 开机脚本：优先使用 `write_file` 写入 `/data/adb/service.d/<name>.sh`（自动生成回滚快照），然后 `chmod 755 <path>`\n"
                        + "- 任何修改系统或 Magisk 脚本的操作，若异常可通过 `rollback_action` 还原。",
                "", false, true));

        addBuiltIn(new SkillCard(
                "system-deep-control",
                "系统深度接管（通知/Intent/显示）",
                "读取通知栏明文与验证码、am start 直达任意页面、wm 调分辨率/DPI/伪息屏",
                "# 系统深度接管\n"
                        + "- 读取通知栏明文与验证码：`dumpsys notification --noredact | grep -E 'pkg=|android.title=|android.text=' | head -n 40`\n"
                        + "- 查当前顶层页面：`dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'`\n"
                        + "- Intent 直达页面：`am start -a android.intent.action.VIEW -d '<uri>'` 或 `am start -n <pkg>/<activity>`\n"
                        + "- 分辨率与 DPI：`wm size` / `wm density`（改完随时 `wm size reset && wm density reset` 恢复）\n"
                        + "- 按键模拟（专治老机坏键）：电源 `input keyevent 26`、亮屏 `224`、返回 `4`、主页 `3`、音量 `24/25`。",
                "", false, true));

        addBuiltIn(new SkillCard(
                "net-firewall-diag",
                "网络防火墙与代理排障",
                "无线 ADB 开关、DNS/VPN 路由诊断、iptables 按应用断网与流量排查",
                "# 网络防火墙与代理排障\n"
                        + "- 开关无线 ADB(5555)：`setprop service.adb.tcp.port 5555 && stop adbd && start adbd`\n"
                        + "- 查局域网 IP 与路由：`ip -4 addr show wlan0; ip rule show`\n"
                        + "- 注意 Android 11+ 下 Root(uid=0) 默认绕过 VPN，测代理连通需降权测试或检查 `tun0/tun1`\n"
                        + "- 查应用 UID：`dumpsys package <pkg> | grep userId=`\n"
                        + "- 单应用断网（iptables）：`iptables -I OUTPUT -m owner --uid-owner <uid> -j REJECT`（恢复用 `-D`）。",
                "", false, true));

        addBuiltIn(new SkillCard(
                "legacy-kitkat-rescue",
                "老安卓 4.4–7.1 兼容急救",
                "兼容旧版 toolbox 命令、规避高版本 cmd/toybox 参数、老机极简省电与读屏",
                "# 老安卓 4.4–7.1 兼容急救\n"
                        + "- Android 4.4–6.0 无 `cmd` 命令，优先使用 `pm`、`am`、`dumpsys`、`settings`、`input`；\n"
                        + "- 缺少 `grep -E` 时改用 `busybox grep -E` 或简单 `grep` 管道；缺少 `head -n` 时改用 `sed -n '1,40p'`；\n"
                        + "- 读屏防截断：`uiautomator dump /data/local/tmp/ui.xml && cat /data/local/tmp/ui.xml`\n"
                        + "- 老机减负：`settings put global window_animation_scale 0; settings put global transition_animation_scale 0`。",
                "", false, true));
    }

    private void addBuiltIn(SkillCard card) {
        builtIns.put(card.id, card);
    }

    public synchronized List<SkillCard> listAll() {
        JSONObject enabledMap = loadEnabledState();
        Map<String, SkillCard> merged = new LinkedHashMap<>();

        for (SkillCard b : builtIns.values()) {
            boolean en = enabledMap.has(b.id) ? enabledMap.optBoolean(b.id, b.enabled) : b.enabled;
            merged.put(b.id, new SkillCard(b.id, b.title, b.summary, b.markdownContent, b.scriptContent, en, true));
        }

        scanDirectoryInto(rootDir, enabledMap, merged);
        return new ArrayList<>(merged.values());
    }

    public synchronized List<SkillCard> listAllWithExternalDir(File externalSkillsDir) {
        JSONObject enabledMap = loadEnabledState();
        Map<String, SkillCard> merged = new LinkedHashMap<>();
        for (SkillCard c : listAll()) {
            merged.put(c.id, c);
        }
        if (externalSkillsDir != null && externalSkillsDir.isDirectory()) {
            scanDirectoryInto(externalSkillsDir, enabledMap, merged);
        }
        return new ArrayList<>(merged.values());
    }

    private void scanDirectoryInto(File dir, JSONObject enabledMap, Map<String, SkillCard> target) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                File md = new File(f, "SKILL.md");
                if (md.isFile()) {
                    try {
                        String id = f.getName();
                        SkillCard parsed = parseFromMarkdown(id, readText(md));
                        File sh = new File(f, "run.sh");
                        if (sh.isFile()) {
                            parsed.scriptContent = readText(sh);
                        }
                        parsed.enabled = enabledMap.has(id) ? enabledMap.optBoolean(id, true) : true;
                        parsed.builtIn = false;
                        target.put(id, parsed);
                    } catch (Throwable ignored) {
                    }
                }
            } else if (f.getName().toLowerCase().endsWith(".md")) {
                try {
                    String id = sanitizeId(f.getName().substring(0, f.getName().length() - 3));
                    SkillCard parsed = parseFromMarkdown(id, readText(f));
                    parsed.enabled = enabledMap.has(id) ? enabledMap.optBoolean(id, true) : true;
                    parsed.builtIn = false;
                    target.put(id, parsed);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    public synchronized SkillCard findById(String id) {
        if (id == null || id.trim().isEmpty()) return null;
        String key = id.trim();
        for (SkillCard c : listAll()) {
            if (key.equals(c.id)) return c;
        }
        return null;
    }

    public synchronized SkillCard saveCustomSkill(String rawId, String title, String summary,
                                                  String markdownContent, String scriptContent) throws Exception {
        String id = sanitizeId(rawId);
        if (id.isEmpty()) id = "skill_" + (System.currentTimeMillis() % 100000);
        File skillDir = new File(rootDir, id);
        if (!skillDir.exists()) skillDir.mkdirs();

        SkillCard card = new SkillCard(id, title, summary, markdownContent, scriptContent, true, false);
        writeText(new File(skillDir, "SKILL.md"), exportToMarkdown(card));
        if (scriptContent != null && !scriptContent.trim().isEmpty()) {
            File sh = new File(skillDir, "run.sh");
            writeText(sh, scriptContent);
            sh.setExecutable(true, false);
        }
        setEnabled(id, true);
        return card;
    }

    public synchronized void deleteCustomSkill(String id) {
        if (id == null || builtIns.containsKey(id)) return;
        File skillDir = new File(rootDir, sanitizeId(id));
        if (skillDir.isDirectory()) {
            File[] children = skillDir.listFiles();
            if (children != null) {
                for (File c : children) c.delete();
            }
            skillDir.delete();
        }
        File flat = new File(rootDir, sanitizeId(id) + ".md");
        if (flat.isFile()) flat.delete();
    }

    public synchronized void setEnabled(String id, boolean enabled) {
        JSONObject map = loadEnabledState();
        try {
            map.put(id, enabled);
            writeText(stateFile, map.toString());
        } catch (Throwable ignored) {
        }
    }

    public File getScriptFile(String id) {
        return new File(new File(rootDir, sanitizeId(id)), "run.sh");
    }

    public synchronized int countEnabled() {
        int n = 0;
        for (SkillCard c : listAll()) {
            if (c.enabled) n++;
        }
        return n;
    }

    public synchronized String buildEnabledCatalogPrompt() {
        StringBuilder sb = new StringBuilder();
        for (SkillCard c : listAll()) {
            if (!c.enabled) continue;
            if (sb.length() == 0) {
                sb.append("\n[可用技能卡目录]：\n");
            }
            sb.append("- ").append(c.id).append("（").append(c.title).append("）：").append(c.summary).append('\n');
        }
        return sb.toString();
    }

    public synchronized String buildEnabledFullPrompt() {
        StringBuilder sb = new StringBuilder();
        for (SkillCard c : listAll()) {
            if (!c.enabled) continue;
            sb.append("### ").append(c.title).append('\n')
                    .append(c.markdownContent).append("\n\n");
        }
        return sb.toString().trim();
    }

    public static String exportToMarkdown(SkillCard card) {
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("id: ").append(card.id).append('\n');
        sb.append("title: ").append(card.title).append('\n');
        sb.append("description: ").append(card.summary).append('\n');
        sb.append("---\n\n");
        sb.append(card.markdownContent != null ? card.markdownContent.trim() : "").append('\n');
        return sb.toString();
    }

    public static SkillCard parseFromMarkdown(String fallbackId, String raw) {
        String id = sanitizeId(fallbackId);
        String title = id;
        String summary = "";
        String body = raw != null ? raw : "";

        String trimmed = body.trim();
        if (trimmed.startsWith("---")) {
            int end = trimmed.indexOf("\n---", 3);
            if (end > 0) {
                String fm = trimmed.substring(3, end).trim();
                body = trimmed.substring(end + 4).trim();
                for (String line : fm.split("\n")) {
                    int col = line.indexOf(':');
                    if (col <= 0) continue;
                    String k = line.substring(0, col).trim().toLowerCase();
                    String v = line.substring(col + 1).trim();
                    if ("id".equals(k) && !v.isEmpty()) id = sanitizeId(v);
                    else if (("title".equals(k) || "name".equals(k)) && !v.isEmpty()) title = v;
                    else if ("description".equals(k) || "summary".equals(k)) summary = v;
                }
            }
        }
        if (summary.isEmpty()) {
            for (String line : body.split("\n")) {
                String t = line.trim();
                if (!t.isEmpty() && !t.startsWith("#")) {
                    summary = t.length() > 60 ? t.substring(0, 60) : t;
                    break;
                }
            }
        }
        return new SkillCard(id, title, summary, body, "", true, false);
    }

    public static String sanitizeId(String raw) {
        if (raw == null) return "";
        return raw.trim().toLowerCase().replaceAll("[^a-z0-9._-]+", "-").replaceAll("^-+|-+$", "");
    }

    private JSONObject loadEnabledState() {
        try {
            if (stateFile.isFile()) {
                return new JSONObject(readText(stateFile));
            }
        } catch (Throwable ignored) {
        }
        return new JSONObject();
    }

    private static String readText(File f) throws Exception {
        byte[] buf = new byte[(int) Math.min(f.length(), 256 * 1024)];
        try (FileInputStream fis = new FileInputStream(f)) {
            int n = fis.read(buf);
            return n > 0 ? new String(buf, 0, n, StandardCharsets.UTF_8) : "";
        }
    }

    private static void writeText(File f, String content) throws Exception {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write((content != null ? content : "").getBytes(StandardCharsets.UTF_8));
        }
    }
}
