package com.fortytwo.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.fortytwo.cheker.ChecksumValidatorHandler;
import com.fortytwo.cheker.DestinationIdentifierHandler;
import com.fortytwo.cheker.MessageForwarderHandler;
import com.fortytwo.cheker.MessageHandler;
import com.fortytwo.models.ClientConnection;
import com.fortytwo.models.FixMessage;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.Iterator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Random;
import java.util.Queue;

public class Router {
    
    private ServerSocketChannel brokerSocketChannel;
    private ServerSocketChannel marketSocketChannel;
    private Selector selector;
    private ExecutorService workerPool;

    private final Map<String, ClientConnection> routingTable = new ConcurrentHashMap<>();
    public static final Map<String, Queue<String>> pendingMessages = new ConcurrentHashMap<>();
    
    private final Random random = new Random();
    private volatile boolean running = true;

    private int brokerPort;
    private int marketPort;

    private final MessageHandler chain = new ChecksumValidatorHandler();
    private final MessageHandler destinationHandler = new DestinationIdentifierHandler();
    private final MessageHandler messageHandler = new MessageForwarderHandler();

    public void start(int brokerPort, int marketPort) throws IOException {
        this.brokerPort = brokerPort;
        this.marketPort = marketPort;
        
        selector = Selector.open();

        int cores = Runtime.getRuntime().availableProcessors();
        this.workerPool = Executors.newFixedThreadPool(cores);
        System.out.println("\u001B[33m[INFO] [Router] Worker pool initialized with " + cores + " threads.\u001B[0m");

        brokerSocketChannel = ServerSocketChannel.open();
        brokerSocketChannel.configureBlocking(false);
        brokerSocketChannel.socket().setReuseAddress(true);
        brokerSocketChannel.bind(new InetSocketAddress(brokerPort));
        brokerSocketChannel.register(selector, SelectionKey.OP_ACCEPT);
        System.out.println("\u001B[36m[INFO] [Router] Listening for Brokers on port " + brokerPort + "\u001B[0m");

        marketSocketChannel = ServerSocketChannel.open();
        marketSocketChannel.configureBlocking(false);
        marketSocketChannel.socket().setReuseAddress(true);
        marketSocketChannel.bind(new InetSocketAddress(marketPort));
        marketSocketChannel.register(selector, SelectionKey.OP_ACCEPT);
        System.out.println("\u001B[36m[INFO] [Router] Listening for Markets on port " + marketPort + "\u001B[0m");

        init_handler();

        while (running) {
            selector.select();

            Set<SelectionKey> keys = selector.selectedKeys();
            Iterator<SelectionKey> iterator = keys.iterator();

            while(iterator.hasNext()) {
                SelectionKey key = iterator.next();
                iterator.remove();

                if (!key.isValid()) {
                    continue;
                }

                try {
                    if (key.isAcceptable()) {
                        connectionController(key);
                    }
                    if (key.isReadable()) {
                        messageController(key);
                    }
                } catch (IOException e) {
                    key.cancel();
                    try {
                        key.channel().close();
                    } catch (IOException ex) {
                    }
                }
            }
        }
    }

    private void connectionController(SelectionKey key) throws IOException {
        ServerSocketChannel server = (ServerSocketChannel) key.channel();
        SocketChannel client = server.accept();

        if (client != null) {
            client.configureBlocking(false);
            client.register(selector, SelectionKey.OP_READ);

            int localPort = server.socket().getLocalPort();
            
            if (localPort == brokerPort) {
                String newId = generateUniqueId();
                ClientConnection broker_client = new ClientConnection(newId, client, "Broker");
                routingTable.put(newId, broker_client);
                client.register(selector, SelectionKey.OP_READ, newId);
                sendInitialId(broker_client);

            } else if (localPort == marketPort) {
                String newId = generateUniqueId();
                ClientConnection broker_client = new ClientConnection(newId, client, "Market");
                routingTable.put(newId, broker_client);
                client.register(selector, SelectionKey.OP_READ, newId);
                sendInitialId(broker_client);
            }
        }
    }

    private void messageController(SelectionKey key) throws IOException {
        SocketChannel client = (SocketChannel) key.channel();
        String senderId = (String) key.attachment();
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        int bytesRead = client.read(buffer);

        if (bytesRead == -1) {
            System.out.println("\u001B[31m[DISC] [Router] Client disconnected: " + client.getRemoteAddress() + "\u001B[0m");
            routingTable.remove(senderId);
            client.close();
            key.cancel();
        } else if (bytesRead > 0) {
            String message = new String(buffer.array(), 0, bytesRead).trim();
            workerPool.submit(() -> {
                FixMessage fix = new FixMessage(message);

                if ("A".equals(fix.getTag("35"))) {
                    String oldId = fix.getTag("49");
                    System.out.println("\u001B[33m       |--> [LOGON] Reclaiming ID: " + oldId + "\u001B[0m");
                    
                    ClientConnection conn = routingTable.remove(senderId);
                    if (conn != null) {
                        routingTable.put(oldId, conn);
                        key.attach(oldId);
                    }
                    
                    Queue<String> queue = pendingMessages.get(oldId);
                    if (queue != null && !queue.isEmpty()) {
                        System.out.println("\u001B[32m       |--> [INFO] Delivering pending messages to " + oldId + "\u001B[0m");
                        while (!queue.isEmpty()) {
                            String pendingMsg = queue.poll();
                            try {
                                ByteBuffer outBuffer = ByteBuffer.wrap((pendingMsg + "\n").getBytes(StandardCharsets.UTF_8));
                                while (outBuffer.hasRemaining()) {
                                    client.write(outBuffer);
                                }
                            } catch (IOException e) {
                                e.printStackTrace();
                            }
                        }
                    }
                    return;
                }

                System.out.println("\u001B[36m[RECV] [Router::" + Thread.currentThread().getName() + "] " + message.replace('\u0001', '|') + "\u001B[0m");
                System.out.println("\u001B[90m       |--- [ROUTING CHAIN START] ---\u001B[0m");
                try {
                    chain.handle(fix, routingTable);
                } catch (IOException e) {
                    e.printStackTrace();
                }
                System.out.println("\u001B[90m       |--- [ROUTING CHAIN END] ---\u001B[0m");
            });
        }
    }

    private void init_handler() {
        chain.setNext(destinationHandler);
        destinationHandler.setNext(messageHandler);
    }

    private String generateUniqueId() {
        String id;
        do {
            id = String.valueOf(100000 + random.nextInt(900000));
        } while (routingTable.containsKey(id));
        return id;
    }

    public void stop() throws IOException {
        running = false;
        if (workerPool != null) {
            workerPool.shutdown();
            try {
                if (!workerPool.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    workerPool.shutdownNow();
                }
            } catch (InterruptedException e) {
                workerPool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        if (selector != null) selector.wakeup();
        if (selector != null) selector.close();
        if (brokerSocketChannel != null) brokerSocketChannel.close();
        if (marketSocketChannel != null) marketSocketChannel.close();
    }

    public void sendInitialId(ClientConnection client) {
        try {
            String message = client.getId() + "\n";
            ByteBuffer buffer = ByteBuffer.wrap(message.getBytes(StandardCharsets.UTF_8));
            
            while (buffer.hasRemaining()) {
                client.getChannel().write(buffer);
            }
            client.printConnectionLog();
        } catch (IOException e) {
            System.err.println("\u001B[31m[ERROR] [Router] Failed to send initial ID: " + e.getMessage() + "\u001B[0m");
        }
    }
}