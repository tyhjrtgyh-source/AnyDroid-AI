package com.anydroid.ai.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.anydroid.ai.exec.SandboxPolicy;
import com.anydroid.ai.model.ApiProvider;
import com.anydroid.ai.storage.ChatDbHelper;
import com.anydroid.ai.storage.ProfileStore;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Java native Usage & Quota Dashboard + Sandbox Audit Log viewer.
 */
public final class UsageDashboardDialog {
    private UsageDashboardDialog() {}

    public static void show(final Context ctx, final ChatDbHelper db, final ProfileStore store, final ThemePalette palette) {
        final float d = ctx.getResources().getDisplayMetrics().density;
        int pad = (int) (14 * d);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(palette.bgMain);
        scroll.addView(root);

        long startOfToday = startOfDayMs();
        long sevenDaysAgo = System.currentTimeMillis() - 7L * 24L * 3600L * 1000L;

        ChatDbHelper.UsageSummary today = db.getUsageSummary(startOfToday);
        ChatDbHelper.UsageSummary week = db.getUsageSummary(sevenDaysAgo);
        ChatDbHelper.UsageSummary total = db.getUsageSummary(0L);

        // 1. Summary KPI Row (Today / 7d / Total)
        LinearLayout kpiRow = new LinearLayout(ctx);
        kpiRow.setOrientation(LinearLayout.HORIZONTAL);
        kpiRow.addView(makeKpiCard(ctx, palette, "今日 / Today", today));
        kpiRow.addView(makeKpiCard(ctx, palette, "近7天 / 7d", week));
        kpiRow.addView(makeKpiCard(ctx, palette, "总计 / All", total));
        root.addView(kpiRow);

        TextView speedTv = new TextView(ctx);
        speedTv.setText(String.format(Locale.US,
                "总调用 %d 次  ·  输入 ↑%s  输出 ↓%s  ·  平均速率 %.1f tok/s",
                total.requestCount,
                MessageAdapter.formatTokenCount((int) Math.min(Integer.MAX_VALUE, total.promptTokens)),
                MessageAdapter.formatTokenCount((int) Math.min(Integer.MAX_VALUE, total.completionTokens)),
                total.avgTokensPerSec()));
        speedTv.setTextColor(palette.textMuted);
        speedTv.setTextSize(11.5f);
        speedTv.setPadding(0, (int) (10 * d), 0, (int) (10 * d));
        root.addView(speedTv);

        // 2. Provider Daily Quotas & Cost Estimates (shown for providers with quota/pricing configured)
        List<ApiProvider> providers = store.getProviders();
        boolean addedQuotaHeader = false;
        for (ApiProvider p : providers) {
            if (p.dailyQuotaTokens == null && p.pricePerMillionInput == null && p.pricePerMillionOutput == null) {
                continue;
            }
            if (!addedQuotaHeader) {
                root.addView(makeSectionTitle(ctx, palette, "渠道每日额度与估算"));
                addedQuotaHeader = true;
            }
            long usedToday = db.getProviderTokensSince(p.id, startOfToday);
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(ThemePalette.rounded(ctx, palette.bgCardTool, palette.border, 10f));
            card.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = (int) (8 * d);
            card.setLayoutParams(clp);

            TextView nameTv = new TextView(ctx);
            nameTv.setTextColor(palette.textPrimary);
            nameTv.setTextSize(12.5f);
            nameTv.setTypeface(null, Typeface.BOLD);
            if (p.dailyQuotaTokens != null && p.dailyQuotaTokens > 0) {
                double pct = Math.min(100.0, (usedToday * 100.0) / p.dailyQuotaTokens);
                long remain = Math.max(0L, p.dailyQuotaTokens - usedToday);
                nameTv.setText(String.format(Locale.US, "%s  ·  今日已用 %s / %s (剩余 %.2f%%)",
                        p.name, formatLongTokens(usedToday), formatLongTokens(p.dailyQuotaTokens), Math.max(0.0, 100.0 - pct)));
                card.addView(nameTv);
                card.addView(makeProgressBar(ctx, palette, pct / 100.0, pct > 85 ? palette.red : palette.green));
                TextView remTv = new TextView(ctx);
                remTv.setText("今日剩余约 " + formatLongTokens(remain) + " tokens");
                remTv.setTextColor(palette.textMuted);
                remTv.setTextSize(11f);
                card.addView(remTv);
            } else {
                nameTv.setText(p.name + " · 今日 " + formatLongTokens(usedToday) + " tok");
                card.addView(nameTv);
            }
            root.addView(card);
        }

        // 3. Per-Model Breakdown Bars
        List<ChatDbHelper.ModelUsageRow> rows = db.getUsageByModel(10);
        root.addView(makeSectionTitle(ctx, palette, "按模型消耗分布"));
        if (rows.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("暂无用量记录，发几条对话后这里会自动生成统计。\n（提示：在渠道编辑里可填「每日免费额度」如 100M 以显示剩余进度条）");
            empty.setTextColor(palette.textMuted);
            empty.setTextSize(12f);
            root.addView(empty);
        } else {
            long maxRowTok = 1L;
            for (ChatDbHelper.ModelUsageRow r : rows) {
                if (r.totalTokens() > maxRowTok) maxRowTok = r.totalTokens();
            }
            for (ChatDbHelper.ModelUsageRow r : rows) {
                LinearLayout rowBox = new LinearLayout(ctx);
                rowBox.setOrientation(LinearLayout.VERTICAL);
                rowBox.setPadding(0, (int) (4 * d), 0, (int) (6 * d));

                TextView label = new TextView(ctx);
                label.setText(String.format(Locale.US, "%s · %s   (%d次 · ↑%s ↓%s)",
                        r.providerName, r.model, r.requests,
                        formatLongTokens(r.promptTokens), formatLongTokens(r.completionTokens)));
                label.setTextColor(palette.textPrimary);
                label.setTextSize(12f);
                rowBox.addView(label);
                rowBox.addView(makeProgressBar(ctx, palette, (double) r.totalTokens() / maxRowTok, palette.accent));
                root.addView(rowBox);
            }
        }

        new AlertDialog.Builder(ctx)
                .setTitle("📊 用量与额度仪表盘")
                .setView(scroll)
                .setPositiveButton("关闭", null)
                .setNeutralButton("🛡 命令审计日志", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        showAuditLogsDialog(ctx, db, palette);
                    }
                })
                .setNegativeButton("清空账单", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        db.clearUsageLogs();
                        Toast.makeText(ctx, "用量账单已清空", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    public static void showAuditLogsDialog(final Context ctx, final ChatDbHelper db, final ThemePalette palette) {
        List<ChatDbHelper.AuditRow> logs = db.listAuditLogs(50);
        StringBuilder sb = new StringBuilder();
        if (logs.isEmpty()) {
            sb.append("暂无命令审计记录。");
        } else {
            SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);
            for (ChatDbHelper.AuditRow r : logs) {
                sb.append("[").append(fmt.format(new Date(r.createdAt))).append("] ")
                        .append(SandboxPolicy.levelTag(r.sandboxLevel))
                        .append(" · ").append(r.decision)
                        .append(" (rc=").append(r.exitCode).append(", ").append(r.durationMs).append("ms)\n")
                        .append("$ ").append(r.command).append("\n\n");
            }
        }
        new AlertDialog.Builder(ctx)
                .setTitle("🛡 沙箱命令审计日志（最近 50 条）")
                .setMessage(sb.toString().trim())
                .setPositiveButton("关闭", null)
                .setNegativeButton("清空审计日志", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        db.clearAuditLogs();
                        Toast.makeText(ctx, "审计日志已清空", Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private static View makeKpiCard(Context ctx, ThemePalette palette, String title, ChatDbHelper.UsageSummary sum) {
        float d = ctx.getResources().getDisplayMetrics().density;
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setBackground(ThemePalette.rounded(ctx, palette.bgCardTool, palette.border, 10f));
        card.setPadding((int) (6 * d), (int) (8 * d), (int) (6 * d), (int) (8 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = (int) (3 * d);
        lp.rightMargin = (int) (3 * d);
        card.setLayoutParams(lp);

        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextColor(palette.textMuted);
        t.setTextSize(10.5f);
        card.addView(t);

        TextView v = new TextView(ctx);
        v.setText(formatLongTokens(sum.totalTokens()));
        v.setTextColor(palette.accent);
        v.setTextSize(15f);
        v.setTypeface(null, Typeface.BOLD);
        card.addView(v);

        TextView sub = new TextView(ctx);
        sub.setText(sum.requestCount + " 次");
        sub.setTextColor(palette.textMuted);
        sub.setTextSize(10f);
        card.addView(sub);
        return card;
    }

    private static TextView makeSectionTitle(Context ctx, ThemePalette palette, String text) {
        float d = ctx.getResources().getDisplayMetrics().density;
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(palette.accent);
        tv.setTextSize(12.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, (int) (8 * d), 0, (int) (6 * d));
        return tv;
    }

    private static View makeProgressBar(Context ctx, ThemePalette palette, double ratio, int fillColor) {
        float d = ctx.getResources().getDisplayMetrics().density;
        double clamped = Math.max(0.02, Math.min(1.0, ratio));
        LinearLayout track = new LinearLayout(ctx);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(ThemePalette.rounded(ctx, palette.bgCodeBlock, 0, 4f));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (7 * d));
        tlp.topMargin = (int) (4 * d);
        tlp.bottomMargin = (int) (2 * d);
        track.setLayoutParams(tlp);

        View bar = new View(ctx);
        bar.setBackground(ThemePalette.rounded(ctx, fillColor, 0, 4f));
        bar.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (float) clamped));
        track.addView(bar);

        if (clamped < 1.0) {
            View empty = new View(ctx);
            empty.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (float) (1.0 - clamped)));
            track.addView(empty);
        }
        return track;
    }

    private static long startOfDayMs() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    public static String formatLongTokens(long tok) {
        if (tok >= 1_000_000_000L) return String.format(Locale.US, "%.2fB", tok / 1_000_000_000.0);
        if (tok >= 1_000_000L) return String.format(Locale.US, "%.2fM", tok / 1_000_000.0);
        if (tok >= 1_000L) return String.format(Locale.US, "%.1fk", tok / 1_000.0);
        return String.valueOf(Math.max(0L, tok));
    }
}
