package com.fortytwo.cheker;

import java.util.Map;

import com.fortytwo.server.ClientConnection;

public abstract class MessageHandler {

    protected MessageHandler next;

    public void setNext(MessageHandler next) {
        this.next = next;
    }

    public abstract void handle(String message, Map<String, ClientConnection> routingTable);

    protected void passToNext(String message, Map<String, ClientConnection> routingTable) {
        if (this.next != null) {
            this.next.handle(message, routingTable);
        }
    }
}