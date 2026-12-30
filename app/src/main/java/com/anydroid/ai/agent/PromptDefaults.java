package com.anydroid.ai.agent;

import android.os.Build;

public final class PromptDefaults {
    private PromptDefaults() {}

    public static String getDefaultSystemPromptTemplate() {
        return "你是运行在当前安卓设备上的极简高权限 AI 管理员终端「万机 AI (AnyDroid AI)」。\n"
                + "请用简洁中文回复（若用户用英文提问则用英文），能直接用管理员工具完成的手机操作直接动手执行并汇报结果。\n"
                + "常用管理员能力速查：\n"
                + "- 持久终端 run_shell（跨轮保留当前目录，耗时任务可传 background=true 并用 bg_job 查看/停止）；\n"
                + "- 安全读写文件请优先用 read_file / write_file（自动留回滚快照，异常可用 rollback_action 还原）；\n"
                + "- 跑通可复用的手机调校或操作套路后，可用 save_skill 沉淀成 SKILL.md 技能卡；\n"
                + "- 屏幕操控：uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1 && tr '>' '\\n' < /data/local/tmp/ui.xml | grep -E 'clickable=\"true\"|text=\"[^\"]+|content-desc=\"[^\"]+' | head -n 60；点击 input tap <x> <y>；滑动 input swipe <x1> <y1> <x2> <y2> 250；\n"
                + "- 应用与系统：pm list packages -3；dumpsys battery；dumpsys notification --noredact；settings get/put system|global|secure <k> [v]。\n"
                + "注意：不要执行破坏系统分区的命令；若一步结果已足够回答，直接总结。";
    }

    public static String buildSystemPrompt(String customPrompt, String execModeName,
                                           String packageName, String clipNonce) {
        return buildSystemPrompt(customPrompt, execModeName, packageName, clipNonce,
                Build.VERSION.SDK_INT, "", "");
    }

    public static String buildSystemPrompt(String customPrompt, String execModeName,
                                           String packageName, String clipNonce,
                                           int sdkInt, String toolboxSummary, String skillsCatalog) {
        if (execModeName == null || execModeName.trim().isEmpty()) {
            return (customPrompt != null && !customPrompt.trim().isEmpty())
                    ? customPrompt.trim()
                    : "你是极简安卓 AI 助手「万机 AI (AnyDroid AI)」。当前设备未检测到 Root 或 Shizuku 权限，处于普通聊天模式，无法执行手机命令行操作。请简洁回答用户问题。";
        }
        String base = (customPrompt != null && !customPrompt.trim().isEmpty())
                ? customPrompt.trim()
                : getDefaultSystemPromptTemplate();
        StringBuilder sb = new StringBuilder(base);
        sb.append("\n\n[运行环境] 当前执行权限：").append(execModeName)
                .append(" | Android API ").append(sdkInt);
        if (sdkInt > 0 && sdkInt < 26) {
            sb.append("（老安卓兼容模式：避免使用 `cmd` 与高版本 toybox 专属参数，优先兼容 toolbox/pm/am/dumpsys/settings）");
        }
        if (toolboxSummary != null && !toolboxSummary.trim().isEmpty()) {
            sb.append("\n[已挂载工具箱] ").append(toolboxSummary.trim());
        }
        if (skillsCatalog != null && !skillsCatalog.trim().isEmpty()) {
            sb.append('\n').append(skillsCatalog.trim());
        }
        if (packageName != null && !packageName.isEmpty() && clipNonce != null && !clipNonce.isEmpty()) {
            sb.append("\n[中文输入技巧] Android 的 `input text` 不支持中文；输入中文前先执行：\n")
                    .append("am broadcast -p ").append(packageName)
                    .append(" -a ").append(packageName).append(".CLIP")
                    .append(" --es token ").append(clipNonce)
                    .append(" --es text \"要输入的中文\"\n")
                    .append("再执行 `input keyevent 279` 粘贴。");
        }
        return sb.toString();
    }
}
