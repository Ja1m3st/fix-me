package com.fortytwo.models;

import java.nio.channels.SocketChannel;

public class ClientConnection {
    private final String id;
    private final SocketChannel channel;
    private final String type;

    public ClientConnection(String id, SocketChannel channel, String type) {
        this.id = id;
        this.channel = channel;
        this.type = type;
    }

    public void printConnectionLog() {
        try {
            String remoteAddress = channel.getRemoteAddress().toString();
            
            if ("BROKER".equalsIgnoreCase(type)) {
                System.out.println("\u001B[32m[CONN] [Router] New Broker connected (" + remoteAddress + "). Assigned ID: " + this.id + "\u001B[0m");
            }
            else if ("MARKET".equalsIgnoreCase(type)) {
                System.out.println("\u001B[34m[CONN] [Router] New Market connected (" + remoteAddress + "). Assigned ID: " + this.id + "\u001B[0m");
            }
        } catch (Exception e) {
            System.err.println("\u001B[31m[ERROR] [Router] Failed to retrieve client address: " + e.getMessage() + "\u001B[0m");
        }
    }

    public String getId() { return id; }
    public SocketChannel getChannel() { return channel; }
    public String getType() { return type; }
}