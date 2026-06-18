package com.fortytwo;

import com.fortytwo.server.Market;

public class MarketApplication {
    public static void main(String[] args) {
        Market myMarket = new Market();

        myMarket.connectToRouter("localhost", 5001);
        
        try {
            System.out.println("Esperando a recibir el ID...");
            Thread.sleep(1000); 
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }
}