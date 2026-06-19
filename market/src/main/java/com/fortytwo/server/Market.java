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

    private static final int MAX_HISTORY_MEMORY = 500;
    private int currentTerminalWidth = 80;

    private static final int ABSOLUTE_MIN_WIDTH = 60;
    private static final int COMPACT_THRESHOLD = 76;
    private static final int LOG_LINES = 5;

    private static final int MIN_SYMBOL_W = 8;
    private static final int MIN_INV_W = 10;
    private static final int MIN_PRICE_W = 9;
    private static final int MIN_CHG_W = 8;
    private static final int MIN_CHART_W = 10;

    private int lastFrameLineCount = 0;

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

            addLog("\u001B[33m[INFO] Worker pool initialized with " + cores + " threads.\u001B[0m");

            while (!clientChannel.finishConnect()) {
            }

            clientChannel.register(selector, SelectionKey.OP_READ);

            startLiveDashboard();
            listenForMessages();

        } catch (Exception e) {
            System.err.println("\u001B[31m[ERROR] Connection failed: " + e.getMessage() + "\u001B[0m");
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
        Integer fromStty = readWidthFromCommand("stty size < /dev/tty | awk '{print $2}'");
        if (fromStty != null && fromStty > 0) {
            currentTerminalWidth = fromStty;
            return;
        }

        Integer fromTput = readWidthFromCommand("tput cols < /dev/tty");
        if (fromTput != null && fromTput > 0) {
            currentTerminalWidth = fromTput;
            return;
        }

        String columnsEnv = System.getenv("COLUMNS");
        if (columnsEnv != null && !columnsEnv.isBlank()) {
            try {
                currentTerminalWidth = Integer.parseInt(columnsEnv.trim());
            } catch (NumberFormatException ignored) {
            }
        }
    }

    private Integer readWidthFromCommand(String shellCommand) {
        try {
            Process process = new ProcessBuilder("sh", "-c", shellCommand).start();
            java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(process.getInputStream()));
            String line = reader.readLine();
            boolean finished = process.waitFor(500, java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return null;
            }
            if (line != null && !line.isBlank()) {
                return Integer.parseInt(line.trim());
            }
        } catch (Exception e) {
        }
        return null;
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

    private static String repeatSafe(String s, int n) {
        return s.repeat(Math.max(0, n));
    }

    private Layout computeLayout(int totalWidth) {
        int safeWidth = Math.max(ABSOLUTE_MIN_WIDTH, totalWidth - 1);
        int width = safeWidth;
        int contentWidth = width - 2; 

        boolean compact = width < COMPACT_THRESHOLD;

        if (compact) {
            int separators = 3;
            int available = contentWidth - separators;
            int symbolW = MIN_SYMBOL_W;
            int invW = MIN_INV_W;
            int chgW = MIN_CHG_W;
            int priceW = Math.max(MIN_PRICE_W, available - symbolW - invW - chgW);
            return new Layout(width, contentWidth, symbolW, invW, priceW, chgW, 0, true);
        }

        int separators = 4;
        int available = contentWidth - separators;

        int symbolW = MIN_SYMBOL_W;
        int invW = MIN_INV_W;
        int priceW = MIN_PRICE_W;
        int chgW = MIN_CHG_W;

        int fixedUsed = symbolW + invW + priceW + chgW;
        int chartW = Math.max(MIN_CHART_W, available - fixedUsed);

        return new Layout(width, contentWidth, symbolW, invW, priceW, chgW, chartW, false);
    }

    private static final class Layout {
        final int width;
        final int contentWidth;
        final int symbolW;
        final int invW;
        final int priceW;
        final int chgW;
        final int chartW;
        final boolean compact;

        Layout(int width, int contentWidth, int symbolW, int invW, int priceW, int chgW, int chartW, boolean compact) {
            this.width = width;
            this.contentWidth = contentWidth;
            this.symbolW = symbolW;
            this.invW = invW;
            this.priceW = priceW;
            this.chgW = chgW;
            this.chartW = chartW;
            this.compact = compact;
        }
    }

    private synchronized void printMarketDashboard() {
        String RESET = "\u001B[0m";
        String CYAN_BOLD = "\u001B[1;36m";
        String BLUE = "\u001B[34m";
        String GRAY = "\u001B[90m";

        String timeStamp = new SimpleDateFormat("HH:mm:ss").format(new Date());

        Layout L = computeLayout(currentTerminalWidth);

        StringBuilder out = new StringBuilder();
        out.append("\033[H");

        int linesPrinted = 0;

        String topBorder = "┏" + repeatSafe("━", L.contentWidth) + "┓";
        out.append(BLUE).append(topBorder).append(RESET).append("\033[K\n");
        linesPrinted++;

        String headerText = "42 JAIME MARKET";
        String rightText = "TIME: " + timeStamp + (L.compact ? "" : "  |  MODE: " + (L.compact ? "COMPACT" : "FULL"));
        String headerLine = buildHeaderLine(headerText, rightText, L.contentWidth);
        out.append(BLUE).append("┃").append(CYAN_BOLD).append(headerLine).append(BLUE).append("┃").append(RESET).append("\033[K\n");
        linesPrinted++;

        String fullMiddleBorder = buildMiddleBorder(L);
        out.append(BLUE).append(fullMiddleBorder).append(RESET).append("\033[K\n");
        linesPrinted++;

        String statusInner;
        if (marketId != null) {
            statusInner = " MARKET ACTIVE  ·  ROUTER ID: \u001B[32m" + marketId + "\u001B[0m";
        } else {
            statusInner = " \u001B[33mMARKET OFFLINE — Awaiting Router ID...\u001B[0m";
        }
        out.append(BLUE).append("┃").append(RESET)
           .append(padAnsi(statusInner, L.contentWidth))
           .append(BLUE).append("┃").append(RESET).append("\033[K\n");
        linesPrinted++;

        out.append(BLUE).append(fullMiddleBorder).append(RESET).append("\033[K\n");
        linesPrinted++;

        out.append(BLUE).append("┃").append(CYAN_BOLD)
           .append(String.format(" %-" + (L.symbolW - 1) + "s", "SYMBOL")).append(BLUE).append("┃").append(CYAN_BOLD)
           .append(String.format(" %-" + (L.invW - 1) + "s", "INVENTORY")).append(BLUE).append("┃").append(CYAN_BOLD)
           .append(String.format(" %-" + (L.priceW - 1) + "s", "PRICE")).append(BLUE).append("┃").append(CYAN_BOLD)
           .append(String.format(" %-" + (L.chgW - 1) + "s", "%CHG"));
        if (!L.compact) {
            out.append(BLUE).append("┃").append(CYAN_BOLD)
               .append(String.format(" %-" + (L.chartW - 1) + "s", "LIVE TREND"));
        }
        out.append(BLUE).append("┃").append(RESET).append("\033[K\n");
        linesPrinted++;

        out.append(BLUE).append(fullMiddleBorder).append(RESET).append("\033[K\n");
        linesPrinted++;

        for (Map.Entry<String, Integer> entry : inventory.entrySet()) {
            String sym = entry.getKey();
            int qty = entry.getValue();
            double price = prices.get(sym);

            LinkedList<Double> hist = priceHistory.get(sym);

            double pctChange = 0.0;
            String color = GRAY;
            String icon = "▶";
            if (hist.size() >= 2) {
                double prev = hist.get(hist.size() - 2);
                double last = hist.get(hist.size() - 1);
                if (prev != 0) {
                    pctChange = ((last - prev) / prev) * 100.0;
                }
                if (last > prev) {
                    color = "\u001B[32m";
                    icon = "▲";
                } else if (last < prev) {
                    color = "\u001B[31m";
                    icon = "▼";
                } else {
                    color = "\u001B[33m";
                    icon = "▶";
                }
            }

            String rawPrice = String.format("$%.2f", price);
            String rawChg = String.format("%+.2f%%", pctChange);

            out.append(BLUE).append("┃").append(RESET)
               .append(String.format("  %-" + (L.symbolW - 2) + "s", sym)).append(BLUE).append("┃").append(RESET)
               .append(String.format("  %-" + (L.invW - 2) + "d", qty)).append(BLUE).append("┃").append(RESET)
               .append(' ').append(color).append(String.format(" %-" + (L.priceW - 2) + "s", rawPrice)).append(RESET).append(BLUE).append("┃").append(RESET)
               .append(' ').append(color).append(String.format(" %-" + (L.chgW - 2) + "s", rawChg)).append(RESET);

            if (!L.compact) {
                int chartSpace = Math.max(1, L.chartW - 3); 
                List<Double> visibleHist = hist.subList(Math.max(0, hist.size() - chartSpace), hist.size());
                String chart = generateSparkline(visibleHist);
                String paddedChart = String.format("%-" + chartSpace + "s", chart);
                out.append(BLUE).append("┃").append(RESET)
                   .append(' ').append(color).append(icon).append(' ').append(paddedChart).append(RESET);
            }

            out.append(BLUE).append("┃").append(RESET).append("\033[K\n");
            linesPrinted++;
        }

        String bottomBorder = buildBottomBorder(L);
        out.append(BLUE).append(bottomBorder).append(RESET).append("\033[K\n");
        linesPrinted++;

        out.append(CYAN_BOLD).append("  LIVE SYSTEM LOGS").append(RESET).append("\033[K\n");
        linesPrinted++;

        synchronized (recentLogs) {
            int shown = 0;
            for (String log : recentLogs) {
                out.append("  ").append(GRAY).append("❯").append(RESET).append(' ').append(log).append("\033[K\n");
                linesPrinted++;
                shown++;
            }
            for (int i = shown; i < LOG_LINES; i++) {
                out.append("\033[K\n");
                linesPrinted++;
            }
        }

        if (lastFrameLineCount > linesPrinted) {
            int extra = lastFrameLineCount - linesPrinted;
            for (int i = 0; i < extra; i++) {
                out.append("\033[K\n");
            }
        }

        lastFrameLineCount = linesPrinted;

        System.out.print(out);
        System.out.flush();
    }

    private String buildHeaderLine(String left, String right, int contentWidth) {
        int leftLen = left.length();
        int rightLen = right.length();
        int gap = contentWidth - leftLen - rightLen - 2; 
        if (gap < 1) {
            return String.format(" %-" + (contentWidth - 1) + "s", left);
        }
        return " " + left + repeatSafe(" ", gap) + right + " ";
    }

    private String padAnsi(String content, int contentWidth) {
        int visibleLen = stripAnsiLength(content);
        int padding = Math.max(0, contentWidth - visibleLen);
        return content + repeatSafe(" ", padding);
    }

    private int stripAnsiLength(String s) {
        return s.replaceAll("\u001B\\[[;\\d]*m", "").length();
    }

    private String buildMiddleBorder(Layout L) {
        if (L.compact) {
            return "┣" + repeatSafe("━", L.symbolW) + "╋" + repeatSafe("━", L.invW) + "╋"
                    + repeatSafe("━", L.priceW) + "╋" + repeatSafe("━", L.chgW) + "┫";
        }
        return "┣" + repeatSafe("━", L.symbolW) + "╋" + repeatSafe("━", L.invW) + "╋"
                + repeatSafe("━", L.priceW) + "╋" + repeatSafe("━", L.chgW) + "╋"
                + repeatSafe("━", L.chartW) + "┫";
    }

    private String buildBottomBorder(Layout L) {
        if (L.compact) {
            return "┗" + repeatSafe("━", L.symbolW) + "┻" + repeatSafe("━", L.invW) + "┻"
                    + repeatSafe("━", L.priceW) + "┻" + repeatSafe("━", L.chgW) + "┛";
        }
        return "┗" + repeatSafe("━", L.symbolW) + "┻" + repeatSafe("━", L.invW) + "┻"
                + repeatSafe("━", L.priceW) + "┻" + repeatSafe("━", L.chgW) + "┻"
                + repeatSafe("━", L.chartW) + "┛";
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
        if (recentLogs.size() > LOG_LINES) {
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
            if (running) addLog("\u001B[31m[ERROR] Listen loop failed: " + e.getMessage() + "\u001B[0m");
        }
    }

    private void handleIncomingData(SelectionKey key) throws IOException {
        SocketChannel channel = (SocketChannel) key.channel();
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        int bytesRead = channel.read(buffer);

        if (bytesRead == -1) {
            addLog("\u001B[31m[DISC] The Router has closed the connection.\u001B[0m");
            channel.close();
            running = false;
            return;
        }

        if (bytesRead > 0) {
            String message = new String(buffer.array(), 0, bytesRead).trim();

            workerPool.submit(() -> {
                if (marketId == null) {
                    marketId = message;
                    addLog("\u001B[32m[INFO] ID assigned by the Router: " + marketId + "\u001B[0m");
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
                addLog("\u001B[31m[EXEC] REJECTED: The instrument '" + instrument + "' does not exist.\u001B[0m");
                sendReply(brokerId, false, order);
                return;
            }

            if ("1".equals(side)) {
                if (inventory.get(instrument) >= quantity) {
                    inventory.put(instrument, inventory.get(instrument) - quantity);
                    isAccepted = true;
                    addLog("\u001B[32m[EXEC] BUY EXECUTED: Sold " + quantity + " of " + instrument + "\u001B[0m");
                } else {
                    addLog("\u001B[31m[EXEC] BUY REJECTED: Out of stock for " + instrument + "\u001B[0m");
                }
            }
            else if ("2".equals(side)) {
                inventory.put(instrument, inventory.get(instrument) + quantity);
                isAccepted = true;
                addLog("\u001B[32m[EXEC] SELL EXECUTED: Bought " + quantity + " of " + instrument + "\u001B[0m");
            }
            else {
                addLog("\u001B[31m[EXEC] REJECTED: Invalid Tag 54 (Side) -> " + side + "\u001B[0m");
            }

            sendReply(brokerId, isAccepted, order);

        } catch (Exception e) {
            addLog("\u001B[31m[ERROR] Failed to process FIX order.\u001B[0m");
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
            addLog("\u001B[31m[ERROR] Failed to send reply: " + e.getMessage() + "\u001B[0m");
        }
    }

    private String calculateChecksum(String message) {
        int sum = 0;
        byte[] bytes = message.getBytes(StandardCharsets.US_ASCII);
        for (byte b : bytes) { sum += b; }
        return String.format("%03d", sum % 256);
    }
}