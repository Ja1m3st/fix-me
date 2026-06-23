package com.fortytwo.cheker;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import com.fortytwo.models.ClientConnection;
import com.fortytwo.models.FixMessage;

public class MessageForwarderHandler extends MessageHandler {
     
    @Override
    public void handle(FixMessage msg, Map<String, ClientConnection> routingTable) throws IOException {
        boolean isValid = false;
        String targetMarket = msg.getTag("56"); 
        SocketChannel market_channel = null;

        if (targetMarket != null && routingTable.containsKey(targetMarket)) {
            market_channel = routingTable.get(targetMarket).getChannel();
        }

        if (market_channel != null) {
            ByteBuffer buffer = ByteBuffer.wrap(msg.getRawMessage().getBytes(StandardCharsets.UTF_8));
            while (buffer.hasRemaining()) {
                market_channel.write(buffer);
            }
            isValid = true;
        }

        if (isValid) {
            System.out.println("\u001B[92m       |--> [OK] Message forwarded to Target: " + targetMarket + "\u001B[0m");
        } else {
            System.out.println("\u001B[31m       |--> [FAIL] Failed to forward message.\u001B[0m");
        }
    }
}