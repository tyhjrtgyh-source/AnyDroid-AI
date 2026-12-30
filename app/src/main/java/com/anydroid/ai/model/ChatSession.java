package com.anydroid.ai.model;

public class ChatSession {
    public long id;
    public String title;
    public long createdAt;
    public long updatedAt;

    public ChatSession(long id, String title, long createdAt, long updatedAt) {
        this.id = id;
        this.title = title;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }
}
