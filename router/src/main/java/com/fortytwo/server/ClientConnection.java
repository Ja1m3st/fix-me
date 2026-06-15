package com.fortytwo.server;

import java.nio.channels.SocketChannel;

public class ClientConnection {
    private final String id;
    private final SocketChannel channel;
    private final String type;


    private static final String ANSI_RESET = "\u001B[0m";
    private static final String ANSI_GREEN = "\u001B[32m";
    private static final String ANSI_BLUE = "\u001B[34m";

    public ClientConnection(String id, SocketChannel channel, String type) {
        this.id = id;
        this.channel = channel;
        this.type = type;
    }

    public void printConnectionLog() {
        try {
            String remoteAddress = channel.getRemoteAddress().toString();
            
            if ("BROKER".equalsIgnoreCase(type)) {
                System.out.println(ANSI_GREEN + "+ NUEVO BROKER CONECTADO (" + remoteAddress + 
                                   "). Se le ha asignado el ID: " + this.id + ANSI_RESET);
            }
            else if ("MARKET".equalsIgnoreCase(type)) {
                System.out.println(ANSI_BLUE + "[+] NUEVO MARKET CONECTADO (" + remoteAddress + 
                                   "). Se le ha asignado el ID: " + this.id + ANSI_RESET);
            }
        } catch (Exception e) {
            System.err.println("Error al obtener la dirección del cliente: " + e.getMessage());
        }
    }

    // Getters para acceder a los datos después
    public String getId() { return id; }
    public SocketChannel getChannel() { return channel; }
    public String getType() { return type; }
}