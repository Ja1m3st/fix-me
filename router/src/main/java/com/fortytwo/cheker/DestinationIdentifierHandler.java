package com.fortytwo.cheker;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

import com.fortytwo.models.ClientConnection;
import com.fortytwo.models.FixMessage;
import com.fortytwo.server.Router;

public class DestinationIdentifierHandler extends MessageHandler{
    
    @Override
    public void handle(FixMessage msg, Map<String, ClientConnection> routingTable) throws IOException {
        String targetMarket = msg.getTag("56");
        
        if (targetMarket != null && routingTable.containsKey(targetMarket)) {
            System.out.println("\u001B[92m       |--> [OK] Target resolved (Tag 56): " + targetMarket + "\u001B[0m");
            passToNext(msg, routingTable);
        } else {
            System.out.println("\u001B[33m       |--> [WARN] Target disconnected. Queuing message for ID: " + targetMarket + "\u001B[0m");
            Router.pendingMessages.putIfAbsent(targetMarket, new ConcurrentLinkedQueue<>());
            Router.pendingMessages.get(targetMarket).add(msg.getRawMessage());
        }
    }
}