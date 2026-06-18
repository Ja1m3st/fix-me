package com.fortytwo;

import com.fortytwo.models.Broker;
import java.util.Scanner;

public class BrokerApplication {
    public static void main(String[] args) {
        Broker myBroker = new Broker();

        myBroker.connectToRouter("localhost", 5000);

        try { Thread.sleep(1000); } catch (InterruptedException e) { }

        Scanner scanner = new Scanner(System.in);
        System.out.println("\n\u001B[33m--- TERMINAL DEL BROKER ---\u001B[0m");
        System.out.println("Formato de orden: \u001B[36mbuy/sell [Símbolo] [Cantidad] [ID_Mercado] [Precio]\u001B[0m");
        System.out.println("Ejemplo: \u001B[36mbuy AAPL 100 906049 200\u001B[0m");
        System.out.println("Escribe 'exit' para salir.\n");

        while (true) {
            String input = scanner.nextLine().trim();

            if (input.equalsIgnoreCase("exit")) {
                System.out.println("\u001B[33m[INFO] Cerrando terminal del Broker...\u001B[0m");
                break;
            }

            String[] parts = input.split(" ");

            if (parts.length == 5) {
                try {
                    String action = parts[0].equalsIgnoreCase("buy") ? "1" : "2";
                    String instrument = parts[1].toUpperCase();
                    int quantity = Integer.parseInt(parts[2]);
                    String marketId = parts[3];
                    int price = Integer.parseInt(parts[4]);

                    myBroker.sendMessage("D", action, instrument, quantity, marketId, price);

                } catch (NumberFormatException e) {
                    System.err.println("\u001B[31m[ERROR] La cantidad y el precio deben ser números enteros.\u001B[0m");
                }
            } else {
                System.err.println("\u001B[31m[ERROR] Formato incorrecto. Faltan o sobran datos.\u001B[0m");
            }
        }
        
        scanner.close();
        System.exit(0);
    }
}