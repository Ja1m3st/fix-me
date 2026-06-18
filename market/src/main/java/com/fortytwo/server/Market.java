package com.fortytwo.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.fortytwo.models.FixMessage;

public class Market {
    private SocketChannel clientChannel;
    private String marketId;
    private Selector selector;
    private ExecutorService workerPool;
    public volatile boolean running = true;

	private final java.util.LinkedList<String> recentLogs = new java.util.LinkedList<>();
    private final java.util.Map<String, Integer> inventory = new java.util.concurrent.ConcurrentHashMap<>();

    public Market() {
        inventory.put("AAPL", 1000);
        inventory.put("MSFT", 500);
    }

    public void connectToRouter(String host, int port) {
        try {
            selector = Selector.open();
            clientChannel = SocketChannel.open();
            clientChannel.configureBlocking(false);
            clientChannel.connect(new InetSocketAddress(host, port));

            int cores = Runtime.getRuntime().availableProcessors();
            this.workerPool = Executors.newFixedThreadPool(cores);
            System.out.println("\u001B[33m[INFO] [Market] Worker pool initialized with " + cores + " threads.\u001B[0m");

            while (!clientChannel.finishConnect()) {
                System.out.println("\u001B[33m[INFO] [Market] Waiting for Router to accept connection...\u001B[0m");
            }

            clientChannel.register(selector, SelectionKey.OP_READ);
            listenForMessages();

        } catch (Exception e) {
            System.err.println("\u001B[31m[ERROR] [Market] Connection failed: " + e.getMessage() + "\u001B[0m");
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
            if (running) System.err.println("\u001B[31m[ERROR] [Market] Listen loop failed: " + e.getMessage() + "\u001B[0m");
        }
    }

    private void handleIncomingData(SelectionKey key) throws IOException {
        SocketChannel channel = (SocketChannel) key.channel();
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        int bytesRead = channel.read(buffer);

        if (bytesRead == -1) {
            System.out.println("\u001B[31m[DISC] [Market] Router closed the connection.\u001B[0m");
            channel.close();
            running = false;
            return;
        }

        if (bytesRead > 0) {
            String message = new String(buffer.array(), 0, bytesRead).trim();

            workerPool.submit(() -> {
                System.out.println("\u001B[36m[RECV] [Market::" + Thread.currentThread().getName() + "] " + message.replace('\u0001', '|') + "\u001B[0m");

                if (marketId == null) {
                    marketId = message;
                    System.out.println("\u001B[32m[INFO] [Market] Assigned ID by Router: " + marketId + "\u001B[0m");
                } else {
                    FixMessage order = new FixMessage(message);
                    processOrder(order);
                }
            });
        }
    }

    private void processOrder(FixMessage order) {
        try {
            String brokerId = order.getTag("49");
            String instrument = order.getTag("55");
            String side = order.getTag("54");
            String qtyStr = order.getTag("38");

            int quantity = (qtyStr != null) ? Integer.parseInt(qtyStr) : 0;
            boolean isAccepted = false;

            if (!inventory.containsKey(instrument)) {
                System.out.println("\u001B[31m[EXEC] [Market] REJECTED: Instrument '" + instrument + "' not found.\u001B[0m");
                sendReply(brokerId, false, order);
                return;
            }

            if ("1".equals(side)) {
                if (inventory.get(instrument) >= quantity) {
                    inventory.put(instrument, inventory.get(instrument) - quantity);
                    isAccepted = true;
					String actionMsg = "Broker " + brokerId + " bought " + quantity + " of " + instrument;
        			printMarketDashboard(actionMsg, instrument, true, quantity);
                    // System.out.println("\u001B[32m[EXEC] [Market] BUY EXECUTED: Sold " + quantity + " " + instrument + ". Remaining stock: " + inventory.get(instrument) + "\u001B[0m");
                } else {
                    System.out.println("\u001B[31m[EXEC] [Market] BUY REJECTED: Insufficient stock for " + instrument + ".\u001B[0m");
                }
            } 
            else if ("2".equals(side)) {
                inventory.put(instrument, inventory.get(instrument) + quantity);
                isAccepted = true;
				String actionMsg = "Broker " + brokerId + " sold " + quantity + " of " + instrument;
    			printMarketDashboard(actionMsg, instrument, false, quantity);
                // System.out.println("\u001B[32m[EXEC] [Market] SELL EXECUTED: Bought " + quantity + " " + instrument + ". Total stock: " + inventory.get(instrument) + "\u001B[0m");
            } 
            else {
                System.out.println("\u001B[31m[EXEC] [Market] REJECTED: Invalid Side (Tag 54) -> " + side + "\u001B[0m");
            }

            sendReply(brokerId, isAccepted, order);

        } catch (Exception e) {
            System.err.println("\u001B[31m[ERROR] [Market] Failed to process FIX order: " + e.getMessage() + "\u001B[0m");
        }
    }

    private void sendReply(String brokerId, boolean isAccepted, FixMessage order) {
        if (this.marketId == null) {
            System.err.println("\u001B[33m[WARN] [Market] Cannot send reply, missing Router ID.\u001B[0m");
            return;
        }

        try {
            String instrument = order.getTag("55");
            String quantity = order.getTag("38");
            String price = order.getTag("44");
            String side = order.getTag("54");
            String clOrdId = order.getTag("11");
            String orderStatus = isAccepted ? "2" : "8";

            String rawMessage = String.format(
                "8=FIX.4.2|49=%s|56=%s|35=8|39=%s|11=%s|54=%s|55=%s|38=%s|44=%s|", 
                this.marketId, brokerId, orderStatus, clOrdId, side, instrument, quantity, price
            ).replace('|', '\u0001');
            
            String checksumStr = calculateChecksum(rawMessage);
            String fixMessage = rawMessage + "10=" + checksumStr + "\u0001\n";

            ByteBuffer buffer = ByteBuffer.wrap(fixMessage.getBytes(StandardCharsets.UTF_8));
            while (buffer.hasRemaining()) {
                clientChannel.write(buffer);
            }
            
            System.out.println("\u001B[35m[SEND] [Market] " + fixMessage.replace('\u0001', '|').trim() + "\u001B[0m");

        } catch (IOException e) {
            System.err.println("\u001B[31m[ERROR] [Market] Failed to send reply to Router: " + e.getMessage() + "\u001B[0m");
        }
    }

    private String calculateChecksum(String message) {
        int sum = 0;
        byte[] bytes = message.getBytes(StandardCharsets.US_ASCII);
        for (byte b : bytes) { sum += b; }
        return String.format("%03d", sum % 256);
    }

	private void printMarketDashboard(String lastAction, String targetSymbol, boolean isBuy, int quantityStr) {

		String RESET = "\u001B[0m";
		String YELLOW = "\u001B[33m";
		String CYAN_BOLD = "\u001B[1;36m";
		String GREEN = "\u001B[32m";
		String RED = "\u001B[31m";
		String PURPLE = "\u001B[35m";

		System.out.println(YELLOW + "======================================================" + RESET);
		System.out.printf(CYAN_BOLD + " %-12s | %-15s | %-15s " + RESET + "\n", "SYMBOL", "AVAILABLE STOCK", "LATEST TREND");
		System.out.println("------------------------------------------------------");

		for (Map.Entry<String, Integer> entry : inventory.entrySet()) {
			String sym = entry.getKey();
			int qty = entry.getValue();
			String trend = "      -";

			if (sym.equals(targetSymbol)) {
				if (isBuy) {

					trend = GREEN + "▲ BUY (" + quantityStr + ")" + RESET;
				} else {
					trend = RED + "▼ SELL (" + quantityStr + ")" + RESET;
				}
			}

			System.out.printf(" %-12s | %-15d | %-15s \n", sym, qty, trend);
		}

		System.out.println(YELLOW + "======================================================" + RESET);
		System.out.println(PURPLE + " [LATEST EVENT] " + RESET + lastAction);
		System.out.println(YELLOW + "======================================================\n" + RESET);
	}
}