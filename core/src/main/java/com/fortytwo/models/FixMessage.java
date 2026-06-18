package com.fortytwo.models; // O el paquete que prefieras

import java.util.HashMap;
import java.util.Map;

public class FixMessage {

    private final String rawMessage;
    private final Map<String, String> tags;

    public FixMessage(String rawMessage) {
        this.rawMessage = rawMessage;
        this.tags = new HashMap<>();
        parse();
    }

    private void parse() {
        String[] fields = rawMessage.split("\u0001");
        for (String field : fields) {
            String[] parts = field.split("=");
            if (parts.length == 2) {
                tags.put(parts[0], parts[1]);
            }
        }
    }

    public String getTag(String tagId) {
        return tags.get(tagId);
    }

    public String getRawMessage() {
        return rawMessage;
    }
}