package com.anydroid.ai.storage;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import com.anydroid.ai.model.ChatMessage;
import com.anydroid.ai.model.ChatSession;
import java.util.ArrayList;
import java.util.List;

public class ChatDbHelper extends SQLiteOpenHelper {
    private static final String DB_NAME = "anydroid_chat.db";
    private static final int DB_VERSION = 2;
    private static final int MAX_STORED_CONTENT_CHARS = 65536;
    private static volatile ChatDbHelper instance;

    public static ChatDbHelper getInstance(Context context) {
        if (instance == null) {
            synchronized (ChatDbHelper.class) {
                if (instance == null) {
                    instance = new ChatDbHelper(context.getApplicationContext());
                }
            }
        }
        return instance;
    }

    public ChatDbHelper(Context context) {
        super(context.getApplicationContext(), DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sessions ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "title TEXT NOT NULL,"
                + "created_at INTEGER NOT NULL,"
                + "updated_at INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE messages ("
                + "id INTEGER PRIMARY KEY AUTOINCREMENT,"
                + "session_id INTEGER NOT NULL,"
                + "role TEXT NOT NULL,"
                + "content TEXT,"
                + "raw_message_json TEXT,"
                + "reasoning_text TEXT,"
                + "tool_call_id TEXT,"
                + "tool_name TEXT,"
                + "tool_args TEXT,"
                + "exit_code INTEGER DEFAULT 0,"
                + "prompt_tokens INTEGER DEFAULT 0,"
                + "completion_tokens INTEGER DEFAULT 0,"
                + "duration_ms INTEGER DEFAULT 0,"
                + "created_at INTEGER NOT NULL)");

        db.execSQL("CREATE INDEX idx_messages_session ON messages(session_id, id)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            safeAddColumn(db, "messages", "reasoning_text TEXT");
            safeAddColumn(db, "messages", "prompt_tokens INTEGER DEFAULT 0");
            safeAddColumn(db, "messages", "completion_tokens INTEGER DEFAULT 0");
            safeAddColumn(db, "messages", "duration_ms INTEGER DEFAULT 0");
        }
    }

    private static void safeAddColumn(SQLiteDatabase db, String table, String colDef) {
        try {
            db.execSQL("ALTER TABLE " + table + " ADD COLUMN " + colDef);
        } catch (Throwable ignored) {
        }
    }

    public synchronized ChatSession createSession(String title) {
        long now = System.currentTimeMillis();
        String safeTitle = (title == null || title.trim().isEmpty()) ? "New Chat" : title.trim();
        ContentValues cv = new ContentValues();
        cv.put("title", safeTitle);
        cv.put("created_at", now);
        cv.put("updated_at", now);
        long id = getWritableDatabase().insert("sessions", null, cv);
        return new ChatSession(id, safeTitle, now, now);
    }

    public synchronized void updateSessionTitle(long sessionId, String title) {
        if (title == null || title.trim().isEmpty()) return;
        String trimmed = title.trim();
        if (trimmed.length() > 24) {
            trimmed = trimmed.substring(0, 24);
        }
        ContentValues cv = new ContentValues();
        cv.put("title", trimmed);
        cv.put("updated_at", System.currentTimeMillis());
        getWritableDatabase().update("sessions", cv, "id=?", new String[]{String.valueOf(sessionId)});
    }

    public synchronized List<ChatSession> listSessions() {
        List<ChatSession> list = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, title, created_at, updated_at FROM sessions ORDER BY updated_at DESC, id DESC", null);
        try {
            while (c.moveToNext()) {
                list.add(new ChatSession(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3)));
            }
        } finally {
            c.close();
        }
        return list;
    }

    public synchronized void deleteSession(long sessionId) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("messages", "session_id=?", new String[]{String.valueOf(sessionId)});
            db.delete("sessions", "id=?", new String[]{String.valueOf(sessionId)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public synchronized void clearSession(long sessionId) {
        getWritableDatabase().delete("messages", "session_id=?", new String[]{String.valueOf(sessionId)});
    }

    public synchronized long insertMessage(ChatMessage msg) {
        String content = msg.content != null ? msg.content : "";
        if (content.length() > MAX_STORED_CONTENT_CHARS) {
            content = content.substring(0, MAX_STORED_CONTENT_CHARS) + "\n...[truncated at 64KB]";
        }
        String reasoning = msg.reasoningText != null ? msg.reasoningText : "";
        if (reasoning.length() > MAX_STORED_CONTENT_CHARS) {
            reasoning = reasoning.substring(0, MAX_STORED_CONTENT_CHARS) + "\n...[truncated]";
        }
        ContentValues cv = new ContentValues();
        cv.put("session_id", msg.sessionId);
        cv.put("role", msg.role);
        cv.put("content", content);
        cv.put("raw_message_json", msg.rawMessageJson);
        cv.put("reasoning_text", reasoning);
        cv.put("tool_call_id", msg.toolCallId);
        cv.put("tool_name", msg.toolName);
        cv.put("tool_args", msg.toolArgs);
        cv.put("exit_code", msg.exitCode);
        cv.put("prompt_tokens", msg.promptTokens);
        cv.put("completion_tokens", msg.completionTokens);
        cv.put("duration_ms", msg.durationMs);
        cv.put("created_at", msg.createdAt);

        SQLiteDatabase db = getWritableDatabase();
        long id = db.insert("messages", null, cv);
        msg.id = id;

        ContentValues scv = new ContentValues();
        scv.put("updated_at", msg.createdAt);
        db.update("sessions", scv, "id=?", new String[]{String.valueOf(msg.sessionId)});
        return id;
    }

    public synchronized List<ChatMessage> getMessages(long sessionId) {
        List<ChatMessage> list = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT id, session_id, role, content, raw_message_json, reasoning_text, "
                        + "tool_call_id, tool_name, tool_args, exit_code, "
                        + "prompt_tokens, completion_tokens, duration_ms, created_at "
                        + "FROM messages WHERE session_id=? ORDER BY id ASC",
                new String[]{String.valueOf(sessionId)});
        try {
            while (c.moveToNext()) {
                ChatMessage m = new ChatMessage();
                m.id = c.getLong(0);
                m.sessionId = c.getLong(1);
                m.role = c.getString(2);
                m.content = c.getString(3);
                m.rawMessageJson = c.getString(4);
                m.reasoningText = c.getString(5);
                m.toolCallId = c.getString(6);
                m.toolName = c.getString(7);
                m.toolArgs = c.getString(8);
                m.exitCode = c.getInt(9);
                m.promptTokens = c.getInt(10);
                m.completionTokens = c.getInt(11);
                m.durationMs = c.getLong(12);
                m.createdAt = c.getLong(13);
                list.add(m);
            }
        } finally {
            c.close();
        }
        return list;
    }

    public synchronized int getSessionTokenTotal(long sessionId) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COALESCE(SUM(prompt_tokens + completion_tokens), 0) FROM messages WHERE session_id=?",
                new String[]{String.valueOf(sessionId)});
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }

    public synchronized int getSessionMessageCount(long sessionId) {
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM messages WHERE session_id=?",
                new String[]{String.valueOf(sessionId)});
        try {
            return c.moveToFirst() ? c.getInt(0) : 0;
        } finally {
            c.close();
        }
    }
}
