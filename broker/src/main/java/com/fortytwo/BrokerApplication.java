

package com.fortytwo;

import com.fortytwo.models.Broker;
import java.util.Scanner;

public class BrokerApplication {
    public static void main(String[] args) {
        Broker myBroker = new Broker();

        myBroker.connectToRouter("localhost", 5002);

        try { Thread.sleep(1000); } catch (InterruptedException e) { }

        Scanner scanner = new Scanner(System.in);
        System.out.println("\n\u001B[33m=====================================================\u001B[0m");
        System.out.println("\u001B[36m           [ BROKER AUTOTESTER STARTED ]             \u001B[0m");
        System.out.println("\u001B[33m=====================================================\u001B[0m");
        
        System.out.print("\u001B[37mEnter the target Market ID (e.g., 123456): \u001B[0m");
        String targetMarketId = scanner.nextLine().trim();
        scanner.close();

        System.out.println("\n\u001B[32m[INFO] Starting test suite in 2 seconds...\u001B[0m\n");
        try { Thread.sleep(2000); } catch (InterruptedException e) { }

        System.out.println("\u001B[33m\n--- STARTING MARKET LOGIC TESTS ---\n\u001B[0m");
        runTest(myBroker, "TEST 1 [MARKET]: Normal Buy (Should be EXECUTED)", "1", "AAPL", 50, targetMarketId, 150);
        runTest(myBroker, "TEST 2 [MARKET]: Normal Sell (Should be EXECUTED)", "2", "MSFT", 20, targetMarketId, 300);
        runTest(myBroker, "TEST 3 [MARKET]: Out of Stock (Should be REJECTED - OUT OF STOCK)", "1", "AAPL", 900000, targetMarketId, 150);
        runTest(myBroker, "TEST 4 [MARKET]: Fake Instrument (Should be REJECTED - INVALID INSTRUMENT)", "1", "BITCOIN", 10, targetMarketId, 50000);
        runTest(myBroker, "TEST 5 [MARKET]: Invalid Action (Should be REJECTED - INVALID SIDE)", "3", "MSFT", 10, targetMarketId, 300);
        runTest(myBroker, "TEST 6 [MARKET]: Buy 0 units (Should be handled without crash)", "1", "AAPL", 0, targetMarketId, 150);
        runTest(myBroker, "TEST 7 [MARKET]: Massive sell (Should be processed and increase stock notably)", "2", "MSFT", 5000, targetMarketId, 300);

        System.out.println("\u001B[33m\n--- STARTING ROUTER SECURITY TESTS ---\n\u001B[0m");

        runTest(myBroker, "TEST 8 [ROUTER]: Unknown Destination ID (Should fail Target Resolved)", "1", "AAPL", 10, "999999", 150);

        System.out.println("\u001B[1;34m> TEST 9 [ROUTER]: Corrupt Checksum (Should fail Checksum Validated)\u001B[0m");
        String badChecksumMsg = String.format("8=FIX.4.2|49=%s|11=TEST9|35=D|54=1|55=AAPL|38=10|56=%s|44=150|10=999|", myBroker.getBrokerId(), targetMarketId);
        myBroker.sendRawMessage(badChecksumMsg);
        try { Thread.sleep(1500); } catch (InterruptedException e) { }

        System.out.println("\u001B[1;34m> TEST 10 [ROUTER]: Missing Checksum Tag 10 (Should fail Checksum Validated)\u001B[0m");
        String missingChecksumMsg = String.format("8=FIX.4.2|49=%s|11=TEST10|35=D|54=1|55=AAPL|38=10|56=%s|44=150|", myBroker.getBrokerId(), targetMarketId);
        myBroker.sendRawMessage(missingChecksumMsg);
        try { Thread.sleep(1500); } catch (InterruptedException e) { }

        System.out.println("\u001B[1;34m> TEST 11 [ROUTER]: Garbage text format (Should fail Checksum Validated or be ignored)\u001B[0m");
        String garbageMsg = "HELLO THIS IS GARBAGE TEXT TO CRASH THE ROUTER|10=000|";
        myBroker.sendRawMessage(garbageMsg);
        try { Thread.sleep(1500); } catch (InterruptedException e) { }

        System.out.println("\u001B[1;34m> TEST 12 [ROUTER]: Format without valid delimiters (Pipes)\u001B[0m");
        String noPipesMsg = String.format("8=FIX.4.2 49=%s 11=TEST12 35=D 54=1 55=AAPL 38=10 56=%s 44=150 10=000", myBroker.getBrokerId(), targetMarketId);
        myBroker.sendRawMessage(noPipesMsg); 
        try { Thread.sleep(1500); } catch (InterruptedException e) { }

        System.out.println("\n\u001B[36m=== [ TEST SUITE FINISHED ] ===\u001B[0m");
        System.out.println("\u001B[33m[INFO] Keeping Broker open to receive the latest responses...\u001B[0m");
    }

    private static void runTest(Broker broker, String testDescription, String action, String instrument, int qty, String marketId, int price) {
        System.out.println("\u001B[1;34m> " + testDescription + "\u001B[0m");
        broker.sendMessage("D", action, instrument, qty, marketId, price);
        try { Thread.sleep(1500); } catch (InterruptedException e) { }
    }
}