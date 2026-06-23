package com.fortytwo.cheker;

import java.io.IOException;
import java.util.Map;

import com.fortytwo.models.ClientConnection;
import com.fortytwo.models.FixMessage;

public abstract class MessageHandler {

    protected MessageHandler next;

    public void setNext(MessageHandler next) {
        this.next = next;
    }

    public abstract void handle(FixMessage msg, Map<String, ClientConnection> routingTable) throws IOException;

    protected void passToNext(FixMessage msg, Map<String, ClientConnection> routingTable) throws IOException {
        if (this.next != null) {
            this.next.handle(msg, routingTable);
        }
    }
}