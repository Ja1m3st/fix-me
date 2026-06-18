package com.fortytwo.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.fortytwo.models.FixMessage;

public class Market {
    private SocketChannel clientChannel;
    private String marketId;
    private Selector selector;
    private ExecutorService workerPool;
    public volatile boolean running = true;

    private final Map<String, Integer> inventory = new ConcurrentHashMap<>();
    private final Map<String, Double> prices = new ConcurrentHashMap<>();
    private final Map<String, LinkedList<Double>> priceHistory = new ConcurrentHashMap<>();
    
    private final LinkedList<String> recentLogs = new LinkedList<>();
    private final Random random = new Random();

    // Aumentamos a 500 para soportar pantallas Ultrawide sin quedarnos sin gráfica
    private static final int MAX_HISTORY_MEMORY = 500; 
    private int currentTerminalWidth = 80;

    public Market() {
        inventory.put("AAPL", 1000);
        inventory.put("MSFT", 500);

        prices.put("AAPL", 150.0);
        prices.put("MSFT", 300.0);

        priceHistory.put("AAPL", new LinkedList<>(Collections.nCopies(MAX_HISTORY_MEMORY, 150.0)));
        priceHistory.put("MSFT", new LinkedList<>(Collections.nCopies(MAX_HISTORY_MEMORY, 300.0)));
    }

    public void connectToRouter(String host, int port) {
        try {
            selector = Selector.open();
            clientChannel = SocketChannel.open();
            clientChannel.configureBlocking(false);
            clientChannel.connect(new InetSocketAddress(host, port));

            int cores = Runtime.getRuntime().availableProcessors();
            this.workerPool = Executors.newFixedThreadPool(cores);
            
            addLog("\u001B[33m[INFO] Worker pool inicializado con " + cores + " hilos.\u001B[0m");

            while (!clientChannel.finishConnect()) {
            }

            clientChannel.register(selector, SelectionKey.OP_READ);
            
            startLiveDashboard();
            listenForMessages();

        } catch (Exception e) {
            System.err.println("\u001B[31m[ERROR] Conexión fallida: " + e.getMessage() + "\u001B[0m");
        }
    }

    private void startLiveDashboard() {
        System.out.print("\033[?25l\033[2J");
        
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.print("\033[?25h\n");
        }));

        new Thread(() -> {
            while (running) {
                updateTerminalWidth();
                simulateMarketFluctuations();
                printMarketDashboard();
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }, "UI-Ticker-Thread").start();
    }

    private void updateTerminalWidth() {
        try {
            // Truco < /dev/tty para que funcione correctamente en Java/Docker
            Process process = new ProcessBuilder("sh", "-c", "tput cols < /dev/tty").start();
            java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(process.getInputStream()));
            String line = reader.readLine();
            process.waitFor();
            
            if (line != null && !line.isEmpty()) {
                currentTerminalWidth = Integer.parseInt(line.trim());
                return;
            }
            
            // Fallback robusto usando stty
            Process process2 = new ProcessBuilder("sh", "-c", "stty size < /dev/tty | cut -d' ' -f2").start();
            java.io.BufferedReader reader2 = new java.io.BufferedReader(new java.io.InputStreamReader(process2.getInputStream()));
            String line2 = reader2.readLine();
            process2.waitFor();
            
            if (line2 != null && !line2.isEmpty()) {
                currentTerminalWidth = Integer.parseInt(line2.trim());
            }
        } catch (Exception e) {
            // Mantiene el tamaño anterior si falla
        }
    }

    private void simulateMarketFluctuations() {
        for (String sym : prices.keySet()) {
            double currentPrice = prices.get(sym);
            double change = currentPrice * (random.nextDouble() * 0.02 - 0.01);
            double newPrice = Math.max(1.0, currentPrice + change); 
            prices.put(sym, newPrice);

            LinkedList<Double> hist = priceHistory.get(sym);
            hist.addLast(newPrice);
            
            while (hist.size() > MAX_HISTORY_MEMORY) {
                hist.removeFirst();
            }
        }
    }

    private synchronized void printMarketDashboard() {
        String RESET = "\u001B[0m";
        String CYAN_BOLD = "\u001B[1;36m";
        String BLUE = "\u001B[34m";
        
        String timeStamp = new SimpleDateFormat("HH:mm:ss").format(new Date());
        
        int width = Math.max(60, currentTerminalWidth);
        int contentWidth = width - 2; 

        System.out.print("\033[H");

        String topBorder = "┏" + "━".repeat(contentWidth) + "┓";
        String middleBorder = "┣" + "━".repeat(10) + "╋" + "━".repeat(14) + "╋" + "━".repeat(12) + "╋" + "━".repeat(contentWidth - 39) + "┫";
        String bottomBorder = "┗" + "━".repeat(10) + "┻" + "━".repeat(14) + "┻" + "━".repeat(12) + "┻" + "━".repeat(contentWidth - 39) + "┛";

        System.out.println(BLUE + topBorder + RESET);
        String headerText = "            42 JAIME MARKET   |  TIME: " + timeStamp;
        System.out.println(BLUE + "┃" + CYAN_BOLD + String.format(" %-" + (contentWidth - 1) + "s", headerText) + BLUE + "┃" + RESET);
        System.out.println(BLUE + middleBorder + RESET);
        
        String rawStatus = (marketId != null) ? "   MARKET ACTIVE - ID: " + marketId : "  MARKET OFFLINE - Awaiting Router ID...";
        String coloredStatus = (marketId != null) ? "  MARKET ACTIVE - ID: \u001B[32m" + marketId + "\u001B[0m" : "  \u001B[33mMARKET OFFLINE - Awaiting Router ID...\u001B[0m";
        
        int paddingLength = contentWidth - rawStatus.length();
        String padding = " ".repeat(Math.max(0, paddingLength));
        
        System.out.println(BLUE + "┃" + RESET + coloredStatus + padding + BLUE + "┃" + RESET);
        System.out.println(BLUE + middleBorder + RESET);
        
        int chartTitleWidth = Math.max(10, contentWidth - 40);
        System.out.printf(BLUE + "┃" + CYAN_BOLD + " %-8s " + BLUE + "┃" + CYAN_BOLD + " %-12s " + BLUE + "┃" + CYAN_BOLD + " %-10s " + BLUE + "┃" + CYAN_BOLD + " %-" + chartTitleWidth + "s" + BLUE + "┃" + RESET + "\n", 
                        "SYMBOL", "INVENTORY", "PRICE", "LIVE TREND CHART");
        System.out.println(BLUE + middleBorder + RESET);

        for (Map.Entry<String, Integer> entry : inventory.entrySet()) {
            String sym = entry.getKey();
            int qty = entry.getValue();
            double price = prices.get(sym);
            
            LinkedList<Double> hist = priceHistory.get(sym);
            
            int chartSpace = chartTitleWidth - 2; 
            List<Double> visibleHist = hist.subList(Math.max(0, hist.size() - chartSpace), hist.size());
            String chart = generateSparkline(visibleHist);
            
            String color = "\u001B[32m";
            String icon = "▲";
            if (visibleHist.size() >= 2 && visibleHist.get(0) > visibleHist.get(visibleHist.size()-1)) {
                color = "\u001B[31m";
                icon = "▼";
            } else if (visibleHist.size() >= 2 && visibleHist.get(0).equals(visibleHist.get(visibleHist.size()-1))) {
                color = "\u001B[33m";
                icon = "▶";
            }

            String rawPrice = String.format("$%.2f", price);
            String paddedPrice = String.format("%-9s", rawPrice);
            String paddedChart = String.format("%-" + chartSpace + "s", chart);

            System.out.println(BLUE + "┃" + RESET + String.format(" %-8s ", sym) + BLUE + "┃" + RESET + 
                               String.format(" %-12d ", qty) + BLUE + "┃ " + 
                               color + paddedPrice + BLUE + "  ┃ " + 
                               color + icon + " " + paddedChart + BLUE + "┃" + RESET);
        }

        System.out.println(BLUE + bottomBorder + RESET);
        
        System.out.println(CYAN_BOLD + "  [LIVE SYSTEM LOGS]" + RESET + " ".repeat(Math.max(0, width - 22)));
        synchronized (recentLogs) {
            for (String log : recentLogs) {
                System.out.println("  \u001B[90m❯\u001B[0m " + log + "\033[K");
            }
        }
        
        for (int i = recentLogs.size(); i < 5; i++) {
            System.out.println("\033[K");
        }
        System.out.flush();
    }

    private String generateSparkline(List<Double> history) {
        if (history == null || history.isEmpty()) return "";

        char[] blocks = {' ', '▂', '▃', '▄', '▅', '▆', '▇', '█'};
        double min = Collections.min(history);
        double max = Collections.max(history);
        
        StringBuilder sparkline = new StringBuilder();
        for (double value : history) {
            if (max == min) {
                sparkline.append('━');
            } else {
                int index = (int) Math.round((value - min) * 7 / (max - min));
                index = Math.max(0, Math.min(7, index));
                sparkline.append(blocks[index]);
            }
        }
        return sparkline.toString();
    }

    private synchronized void addLog(String log) {
        recentLogs.addFirst(log);
        if (recentLogs.size() > 5) {
            recentLogs.removeLast();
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
            if (running) addLog("\u001B[31m[ERROR] Bucle de escucha fallido: " + e.getMessage() + "\u001B[0m");
        }
    }

    private void handleIncomingData(SelectionKey key) throws IOException {
        SocketChannel channel = (SocketChannel) key.channel();
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        int bytesRead = channel.read(buffer);

        if (bytesRead == -1) {
            addLog("\u001B[31m[DISC] El Router ha cerrado la conexión.\u001B[0m");
            channel.close();
            running = false;
            return;
        }

        if (bytesRead > 0) {
            String message = new String(buffer.array(), 0, bytesRead).trim();

            workerPool.submit(() -> {
                if (marketId == null) {
                    marketId = message;
                    addLog("\u001B[32m[INFO] ID asignado por el Router: " + marketId + "\u001B[0m");
                } else {
                    addLog("\u001B[36m[RECV] " + message.replace('\u0001', '|') + "\u001B[0m");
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
                addLog("\u001B[31m[EXEC] RECHAZADO: El instrumento '" + instrument + "' no existe.\u001B[0m");
                sendReply(brokerId, false, order);
                return;
            }

            if ("1".equals(side)) {
                if (inventory.get(instrument) >= quantity) {
                    inventory.put(instrument, inventory.get(instrument) - quantity);
                    isAccepted = true;
                    addLog("\u001B[32m[EXEC] COMPRA EJECUTADA: Vendidos " + quantity + " de " + instrument + "\u001B[0m");
                } else {
                    addLog("\u001B[31m[EXEC] COMPRA RECHAZADA: Sin stock de " + instrument + "\u001B[0m");
                }
            } 
            else if ("2".equals(side)) {
                inventory.put(instrument, inventory.get(instrument) + quantity);
                isAccepted = true;
                addLog("\u001B[32m[EXEC] VENTA EJECUTADA: Comprados " + quantity + " de " + instrument + "\u001B[0m");
            } 
            else {
                addLog("\u001B[31m[EXEC] RECHAZADO: Tag 54 (Side) inválido -> " + side + "\u001B[0m");
            }

            sendReply(brokerId, isAccepted, order);

        } catch (Exception e) {
            addLog("\u001B[31m[ERROR] Fallo al procesar la orden FIX.\u001B[0m");
        }
    }

    private void sendReply(String brokerId, boolean isAccepted, FixMessage order) {
        if (this.marketId == null) return;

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
            
            addLog("\u001B[35m[SEND] " + fixMessage.replace('\u0001', '|').trim() + "\u001B[0m");

        } catch (IOException e) {
            addLog("\u001B[31m[ERROR] Fallo al enviar respuesta: " + e.getMessage() + "\u001B[0m");
        }
    }

    private String calculateChecksum(String message) {
        int sum = 0;
        byte[] bytes = message.getBytes(StandardCharsets.US_ASCII);
        for (byte b : bytes) { sum += b; }
        return String.format("%03d", sum % 256);
    }
}