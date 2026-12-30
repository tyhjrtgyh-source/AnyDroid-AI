package com.anydroid.ai.model;

public class SkillCard {
    public String id;
    public String title;
    public String summary;
    public String markdownContent;
    public String scriptContent;
    public boolean enabled;
    public boolean builtIn;

    public SkillCard(String id, String title, String summary, String markdownContent,
                     String scriptContent, boolean enabled, boolean builtIn) {
        this.id = id != null ? id.trim() : "";
        this.title = title != null ? title.trim() : "";
        this.summary = summary != null ? summary.trim() : "";
        this.markdownContent = markdownContent != null ? markdownContent : "";
        this.scriptContent = scriptContent != null ? scriptContent : "";
        this.enabled = enabled;
        this.builtIn = builtIn;
    }
}
