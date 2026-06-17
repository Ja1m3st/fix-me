package com.fortytwo.cheker;

import java.util.Map;

import com.fortytwo.server.ClientConnection;

public class DestinationIdentifierHandler extends MessageHandler{
    
    @Override
    public void handle(String message, Map<String, ClientConnection> routingTable) {
        String[] values = message.split("\u0001");
        
        if (values.length == 0) {
            System.out.println("\u001B[31m[-] Mensaje vacío.\u001B[0m");
            return;
        }

        String targetMarket = null;
        
        for (String field : values) {
            if (field.startsWith("56=")) {
                String[] par = field.split("=");
                if (par.length == 2) {
                    targetMarket = par[1];
                }
                break;
            }
        }

        // ! CHEKEAR EL MARKET CUANDO TENGA LOS MERCADOS REGISTRADOS

        if (targetMarket != null) {
            System.out.println("\u001B[92m[i] Market OK (Tag 56): " + targetMarket + "\u001B[0m");
        } else {
            System.out.println("\u001B[33m[!] Market INCORRECT (Tag 56) \u001B[0m");
        }
        
    }

}
