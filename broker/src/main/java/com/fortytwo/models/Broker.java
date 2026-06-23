package com.fortytwo.models;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.Set;

public class Broker {
    private SocketChannel clientChannel;
    private String brokerId;
    private Selector selector;
    public volatile boolean running = true;

    private static final String SESSION_FILE = ".broker_session";

    public Broker() {
        loadSavedSession();
    }

    private void loadSavedSession() {
        try {
            Path path = Paths.get(SESSION_FILE);
            if (Files.exists(path)) {
                String savedId = Files.readString(path).trim();
                if (!savedId.isEmpty()) {
                    this.brokerId = savedId;
                    System.out.println("\u001B[33m[INFO] [Broker] Recovered previous session ID: " + brokerId + "\u001B[0m");
                }
            }
        } catch (IOException e) {
            System.err.println("\u001B[31m[WARN] [Broker] Could not read session file.\u001B[0m");
        }
    }

    private void saveSession() {
        try {
            if (brokerId != null) {
                Files.writeString(Paths.get(SESSION_FILE), brokerId);
            }
        } catch (IOException e) {
            System.err.println("\u001B[31m[WARN] [Broker] Could not save session file.\u001B[0m");
        }
    }

    public void connectToRouter(String host, int port) {
        try {
            selector = Selector.open();
            clientChannel = SocketChannel.open();
            clientChannel.configureBlocking(false);
            clientChannel.connect(new InetSocketAddress(host, port));

            while (!clientChannel.finishConnect()) {
                System.out.println("\u001B[33m[INFO] [Broker] Waiting for Router to accept connection...\u001B[0m");
            }

            clientChannel.register(selector, SelectionKey.OP_READ);
            new Thread(this::listenForMessages).start();

            if (brokerId != null) {
                System.out.println("\u001B[33m[INFO] [Broker] Sending LOGON to reclaim ID...\u001B[0m");
                sendMessage("A", "0", "LOGON", 0, "000000", 0);
            }

        } catch (Exception e) {
            System.err.println("\u001B[31m[ERROR] [Broker] Connection failed: " + e.getMessage() + "\u001B[0m");
        }
    }

    private void listenForMessages() {
        try {
            while (running) {
                selector.select();
                Set<SelectionKey> keys = selector.selectedKeys();
                Iterator<SelectionKey> iterator = keys.iterator();

                while (iterator.hasNext()) {
                    SelectionKey key = iterator.next();
                    iterator.remove();

                    if (!key.isValid()) continue;
                    if (key.isReadable()) {
                        handleIncomingData(key);
                    }
                }
            }
        } catch (IOException e) {
            if (running) System.err.println("\u001B[31m[ERROR] [Broker] Listen loop failed: " + e.getMessage() + "\u001B[0m");
        }
    }

    private void handleIncomingData(SelectionKey key) throws IOException {
        SocketChannel channel = (SocketChannel) key.channel();
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        int bytesRead = channel.read(buffer);

        if (bytesRead == -1) {
            System.out.println("\u001B[31m[DISC] [Broker] Router closed the connection.\u001B[0m");
            channel.close();
            running = false;
            return;
        }

        if (bytesRead > 0) {
            String message = new String(buffer.array(), 0, bytesRead).trim();

            if (message.matches("^\\d{6}$") && !message.contains("=")) {
                if (this.brokerId == null) {
                    this.brokerId = message;
                    saveSession();
                    System.out.println("\u001B[32m[INFO] [Broker] Assigned ID by Router: " + brokerId + "\u001B[0m");
                } else {
                    System.out.println("\u001B[34m[INFO] [Broker] Router offered ID " + message + ", but we are keeping our recovered ID: " + this.brokerId + "\u001B[0m");
                }
            } else {
                System.out.println("\u001B[36m[RECV] [Broker] " + message.replace('\u0001', '|') + "\u001B[0m");
            }
        }
    }

    public void sendMessage(String MsgType, String action, String instrument, int quantity, String market, int price) {
        if (brokerId == null) {
            System.out.println("\u001B[33m[WARN] [Broker] Cannot send message yet, awaiting ID from Router.\u001B[0m");
            return; 
        }

        try {
            String orderId = String.valueOf(System.currentTimeMillis());
            String rawMessage = String.format("8=FIX.4.2|49=%s|11=%s|35=%s|54=%s|55=%s|38=%d|56=%s|44=%d|", 
                                brokerId, orderId, MsgType, action, instrument, quantity, market, price).replace('|', '\u0001');
            String checksumStr = calculateChecksum(rawMessage);
            String fixMessage = rawMessage + "10=" + checksumStr + "\u0001\n";
            ByteBuffer buffer = ByteBuffer.wrap(fixMessage.getBytes(StandardCharsets.UTF_8));
            
            while (buffer.hasRemaining()) {
                clientChannel.write(buffer);
            }
            
            System.out.println("\u001B[35m[SEND] [Broker] " + fixMessage.replace('\u0001', '|').trim() + "\u001B[0m");

        } catch (IOException e) {
            System.err.println("\u001B[31m[ERROR] [Broker] Failed to send message: " + e.getMessage() + "\u001B[0m");
        }
    }

    private String calculateChecksum(String message) {
        int sum = 0;
        byte[] bytes = message.getBytes(StandardCharsets.US_ASCII);
        for (byte b : bytes) { sum += b; }
        return String.format("%03d", sum % 256);
    }

    public String getBrokerId() {
        return brokerId;
    }

    public void sendRawMessage(String rawMessageWithPipes) {
        if (brokerId == null) {
            System.out.println("\u001B[33m[WARN] [Broker] Cannot send message yet.\u001B[0m");
            return;
        }
        try {
            String fixMessage = rawMessageWithPipes.replace('|', '\u0001') + "\n";
            ByteBuffer buffer = ByteBuffer.wrap(fixMessage.getBytes(StandardCharsets.UTF_8));
            
            while (buffer.hasRemaining()) {
                clientChannel.write(buffer);
            }
            System.out.println("\u001B[31m[SEND-RAW] [Broker] " + rawMessageWithPipes + "\u001B[0m");
            
        } catch (IOException e) {
            System.err.println("\u001B[31m[ERROR] [Broker] Failed to send raw message: " + e.getMessage() + "\u001B[0m");
        }
    }
}