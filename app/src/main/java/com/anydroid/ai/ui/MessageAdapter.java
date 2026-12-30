package com.anydroid.ai.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;
import android.widget.Toast;
import com.anydroid.ai.R;
import com.anydroid.ai.model.ChatMessage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MessageAdapter extends BaseAdapter {
    private static final int TYPE_USER = 0;
    private static final int TYPE_AI = 1;
    private static final int TYPE_TOOL = 2;

    private final Context context;
    private final LayoutInflater inflater;
    private final List<ChatMessage> items = new ArrayList<>();
    private final Set<Long> expandedToolIds = new HashSet<>();
    private final Set<Long> expandedReasoningIds = new HashSet<>();
    private ThemePalette palette = ThemePalette.DARK;
    private float bodySp = 14.5f;

    public MessageAdapter(Context context) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
    }

    public void applyTheme(ThemePalette palette, float bodySp) {
        this.palette = palette != null ? palette : ThemePalette.DARK;
        this.bodySp = bodySp;
        notifyDataSetChanged();
    }

    public void setMessages(List<ChatMessage> messages) {
        items.clear();
        if (messages != null) {
            for (ChatMessage m : messages) {
                if (shouldDisplay(m)) {
                    items.add(m);
                }
            }
        }
        notifyDataSetChanged();
    }

    public void appendMessage(ChatMessage m) {
        if (shouldDisplay(m)) {
            items.add(m);
            notifyDataSetChanged();
        }
    }

    private static boolean shouldDisplay(ChatMessage m) {
        if (m == null) return false;
        if (ChatMessage.ROLE_ASSISTANT.equals(m.role)
                && (m.content == null || m.content.trim().isEmpty())
                && (m.reasoningText == null || m.reasoningText.trim().isEmpty())) {
            return false;
        }
        return true;
    }

    @Override
    public int getCount() { return items.size(); }

    @Override
    public ChatMessage getItem(int position) { return items.get(position); }

    @Override
    public long getItemId(int position) {
        ChatMessage m = items.get(position);
        return m.id > 0 ? m.id : position;
    }

    @Override
    public int getViewTypeCount() { return 3; }

    @Override
    public int getItemViewType(int position) {
        String role = items.get(position).role;
        if (ChatMessage.ROLE_USER.equals(role)) return TYPE_USER;
        if (ChatMessage.ROLE_TOOL.equals(role)) return TYPE_TOOL;
        return TYPE_AI;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        final ChatMessage msg = items.get(position);
        int type = getItemViewType(position);

        if (type == TYPE_USER) {
            if (convertView == null) {
                convertView = inflater.inflate(R.layout.item_message_user, parent, false);
            }
            TextView tv = (TextView) convertView.findViewById(R.id.tvContent);
            tv.setText(msg.content);
            tv.setTextSize(bodySp);
            tv.setTextColor(0xFFFFFFFF);
            tv.setBackground(ThemePalette.rounded(context, palette.bgBubbleUser, 0, 14f));
            bindLongPressCopy(tv, msg.content);
            return convertView;
        }

        if (type == TYPE_AI) {
            if (convertView == null) {
                convertView = inflater.inflate(R.layout.item_message_ai, parent, false);
            }
            View bubble = convertView.findViewById(R.id.bubbleAi);
            TextView tvReasonToggle = (TextView) convertView.findViewById(R.id.tvReasoningToggle);
            TextView tvReasonBody = (TextView) convertView.findViewById(R.id.tvReasoningBody);
            TextView tvContent = (TextView) convertView.findViewById(R.id.tvContent);
            TextView tvMeta = (TextView) convertView.findViewById(R.id.tvMetaStats);

            bubble.setBackground(ThemePalette.rounded(context, palette.bgBubbleAi, palette.border, 14f));
            tvContent.setText(msg.content);
            tvContent.setTextSize(bodySp);
            tvContent.setTextColor(palette.textPrimary);
            bindLongPressCopy(tvContent, msg.content);

            final long rKey = msg.id > 0 ? msg.id : (position + 2000000L);
            boolean hasReasoning = msg.reasoningText != null && !msg.reasoningText.trim().isEmpty();
            if (hasReasoning) {
                boolean rExpanded = expandedReasoningIds.contains(rKey);
                tvReasonToggle.setVisibility(View.VISIBLE);
                tvReasonToggle.setTextColor(palette.textMuted);
                tvReasonToggle.setText(rExpanded
                        ? context.getString(R.string.reasoning_expanded)
                        : context.getString(R.string.reasoning_collapsed));
                tvReasonToggle.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (expandedReasoningIds.contains(rKey)) {
                            expandedReasoningIds.remove(rKey);
                        } else {
                            expandedReasoningIds.add(rKey);
                        }
                        notifyDataSetChanged();
                    }
                });
                if (rExpanded) {
                    tvReasonBody.setVisibility(View.VISIBLE);
                    tvReasonBody.setBackground(ThemePalette.rounded(context, palette.bgCodeBlock, 0, 8f));
                    tvReasonBody.setTextColor(palette.textMuted);
                    tvReasonBody.setTextSize(Math.max(11f, bodySp - 2.5f));
                    tvReasonBody.setText(msg.reasoningText.trim());
                } else {
                    tvReasonBody.setVisibility(View.GONE);
                }
            } else {
                tvReasonToggle.setVisibility(View.GONE);
                tvReasonBody.setVisibility(View.GONE);
            }

            String meta = formatMetaStats(msg.promptTokens, msg.completionTokens, msg.durationMs);
            if (!meta.isEmpty()) {
                tvMeta.setVisibility(View.VISIBLE);
                tvMeta.setTextColor(palette.textMuted);
                tvMeta.setText(meta);
            } else {
                tvMeta.setVisibility(View.GONE);
            }
            return convertView;
        }

        // TYPE_TOOL: Collapsible command card
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_message_tool, parent, false);
        }
        final long key = msg.id > 0 ? msg.id : (position + 1000000L);
        final boolean expanded = expandedToolIds.contains(key);

        TextView header = (TextView) convertView.findViewById(R.id.tvToolHeader);
        View body = convertView.findViewById(R.id.layoutToolBody);
        TextView cmdTv = (TextView) convertView.findViewById(R.id.tvToolCmd);
        TextView outTv = (TextView) convertView.findViewById(R.id.tvToolOut);
        TextView copyBtn = (TextView) convertView.findViewById(R.id.btnCopyTool);
        View card = convertView.findViewById(R.id.cardTool);

        card.setBackground(ThemePalette.rounded(context, palette.bgCardTool, palette.border, 10f));
        String cmdPreview = (msg.toolArgs != null ? msg.toolArgs : "").replace('\n', ' ').trim();
        if (cmdPreview.length() > 64) {
            cmdPreview = cmdPreview.substring(0, 64) + "…";
        }
        String statusBadge;
        if (msg.exitCode == 0) {
            statusBadge = "✓ 0";
            header.setTextColor(palette.green);
        } else if (msg.exitCode == -2) {
            statusBadge = "⛔";
            header.setTextColor(palette.red);
        } else {
            statusBadge = "✗ " + msg.exitCode;
            header.setTextColor(palette.amber);
        }
        header.setText((expanded ? "▾ " : "▸ ") + "[" + statusBadge + "] " + cmdPreview);

        body.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (expanded) {
            cmdTv.setBackgroundColor(palette.bgCodeBlock);
            cmdTv.setTextColor(palette.textCode);
            cmdTv.setText("$ " + (msg.toolArgs != null ? msg.toolArgs : ""));
            outTv.setBackgroundColor(palette.bgCodeBlock);
            outTv.setTextColor(palette.textMuted);
            outTv.setText(msg.content != null && !msg.content.isEmpty()
                    ? msg.content : context.getString(R.string.tool_no_output));
            copyBtn.setText(R.string.copy_tool_btn);
            copyBtn.setTextColor(palette.textPrimary);
            copyBtn.setBackground(ThemePalette.rounded(context, palette.bgPill, palette.border, 10f));
            copyBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    copyToClipboard("$ " + msg.toolArgs + "\n" + msg.content);
                }
            });
        }

        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (expandedToolIds.contains(key)) {
                    expandedToolIds.remove(key);
                } else {
                    expandedToolIds.add(key);
                }
                notifyDataSetChanged();
            }
        });
        return convertView;
    }

    public static String formatTokenCount(int tokens) {
        if (tokens >= 1000000) {
            return String.format(Locale.US, "%.1fM", tokens / 1000000.0);
        }
        if (tokens >= 1000) {
            return String.format(Locale.US, "%.1fk", tokens / 1000.0);
        }
        return String.valueOf(Math.max(0, tokens));
    }

    public static String formatMetaStats(int promptTokens, int completionTokens, long durationMs) {
        StringBuilder sb = new StringBuilder();
        if (promptTokens > 0 || completionTokens > 0) {
            sb.append("↑").append(formatTokenCount(promptTokens))
                    .append(" ↓").append(formatTokenCount(completionTokens));
        }
        if (durationMs > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(String.format(Locale.US, "%.1fs", durationMs / 1000.0));
        }
        return sb.toString();
    }

    private void bindLongPressCopy(View v, final String text) {
        v.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View view) {
                copyToClipboard(text);
                return true;
            }
        });
    }

    private void copyToClipboard(String text) {
        try {
            ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("AnyDroidAI", text != null ? text : ""));
                Toast.makeText(context, R.string.toast_copied, Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {
        }
    }
}
