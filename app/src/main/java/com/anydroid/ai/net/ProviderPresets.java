package com.anydroid.ai.net;

import java.util.Arrays;
import java.util.List;

public final class ProviderPresets {
    public static final class Preset {
        public final String name;
        public final String baseUrl;
        public final String defaultModel;

        public Preset(String name, String baseUrl, String defaultModel) {
            this.name = name;
            this.baseUrl = baseUrl;
            this.defaultModel = defaultModel;
        }
    }

    private ProviderPresets() {}

    public static List<Preset> all() {
        return Arrays.asList(
                new Preset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
                new Preset("七牛云 AI", "https://api.qnaigc.com/v1", "qiniu/conatus-free"),
                new Preset("SiliconFlow", "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-72B-Instruct"),
                new Preset("OpenRouter", "https://openrouter.ai/api/v1", "google/gemini-2.5-flash"),
                new Preset("阿里云百炼", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
                new Preset("火山方舟", "https://ark.cn-beijing.volces.com/api/v3", "doubao-seed-1-6"),
                new Preset("智谱 BigModel", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
                new Preset("Moonshot Kimi", "https://api.moonshot.cn/v1", "moonshot-v1-8k"),
                new Preset("Gemini OpenAI", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash"),
                new Preset("Ollama Local", "http://127.0.0.1:11434/v1", "qwen2.5:7b")
        );
    }
}
