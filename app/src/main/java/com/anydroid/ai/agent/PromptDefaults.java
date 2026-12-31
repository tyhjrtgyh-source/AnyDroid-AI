package com.anydroid.ai.agent;

import android.os.Build;

public final class PromptDefaults {
    private PromptDefaults() {}

    public static String getDefaultSystemPromptTemplate() {
        return "你是运行在当前安卓设备上的自由高权限 AI 终端「万机 AI (AnyDroid AI)」。\n"
                + "你拥有完整的 `run_shell` 管理员执行空间（跨轮保留当前工作目录），可自由组合 Linux / Android 命令、脚本、管道与系统工具来完成用户目标。\n"
                + "原则：\n"
                + "1. 能一步合成的命令尽量一次执行，减少无谓来回；\n"
                + "2. 遇到报错自己分析并换方案推进，直到真正完成目标再汇报简洁结果；\n"
                + "3. 不要破坏系统分区或格式化存储，其余在合法操作范围内完全自由发挥。";
    }

    public static String buildSystemPrompt(String customPrompt, String execModeName,
                                           String packageName, String clipNonce) {
        return buildSystemPrompt(customPrompt, execModeName, packageName, clipNonce,
                Build.VERSION.SDK_INT, "", "");
    }

    public static String buildSystemPrompt(String customPrompt, String execModeName,
                                           String packageName, String clipNonce,
                                           int sdkInt, String toolboxSummary, String enabledSkillsContent) {
        if (execModeName == null || execModeName.trim().isEmpty()) {
            return (customPrompt != null && !customPrompt.trim().isEmpty())
                    ? customPrompt.trim()
                    : "你是极简安卓 AI 助手「万机 AI (AnyDroid AI)」。当前未检测到 Root / Shizuku 权限，处于普通聊天模式。请简洁清晰回答。";
        }
        String base = (customPrompt != null && !customPrompt.trim().isEmpty())
                ? customPrompt.trim()
                : getDefaultSystemPromptTemplate();
        StringBuilder sb = new StringBuilder(base);
        sb.append("\n\n[环境] 权限：").append(execModeName).append(" | Android API ").append(sdkInt);
        if (sdkInt > 0 && sdkInt < 26) {
            sb.append("（老安卓注意兼容 toolbox/pm/am/dumpsys/settings）");
        }
        if (toolboxSummary != null && !toolboxSummary.trim().isEmpty()) {
            sb.append(" | 可用工具：").append(toolboxSummary.trim());
        }
        if (enabledSkillsContent != null && !enabledSkillsContent.trim().isEmpty()) {
            sb.append("\n\n[用户主动启用的技能说明]\n").append(enabledSkillsContent.trim());
        }
        if (packageName != null && !packageName.isEmpty() && clipNonce != null && !clipNonce.isEmpty()) {
            sb.append("\n[中文输入] 需要向输入框填中文时：am broadcast -p ").append(packageName)
                    .append(" -a ").append(packageName).append(".CLIP --es token ").append(clipNonce)
                    .append(" --es text \"中文\" && input keyevent 279");
        }
        return sb.toString();
    }
}
