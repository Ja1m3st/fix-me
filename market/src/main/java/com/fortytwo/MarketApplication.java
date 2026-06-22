package com.fortytwo;

import com.fortytwo.database.DatabaseManager;
import com.fortytwo.server.Market;

public class MarketApplication {
    public static void main(String[] args) {
        Market myMarket = new Market();


        myMarket.connectToRouter("localhost", 5001);
        
        try {
            System.out.println("Waiting to receive the ID...");
            Thread.sleep(1000); 
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }
}