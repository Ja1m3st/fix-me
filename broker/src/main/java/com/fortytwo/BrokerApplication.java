package com.fortytwo;

import com.fortytwo.models.Broker;

public class BrokerApplication {
    public static void main(String[] args) {
    Broker myBroker = new Broker();
        
        // 1. Conectamos al Router (y se lanza el hilo de fondo)
        myBroker.connectToRouter("localhost", 5000);
        
        // 2. HACEMOS UNA PAUSA: Le damos 1 segundo al Router para que nos envíe el ID
        try {
            System.out.println("Esperando a recibir el ID...");
            Thread.sleep(1000); 
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
        
        // 3. Ahora que seguramente ya tenemos ID, enviamos la orden
        myBroker.sendMessage("D", "1", "AAPL", 100, "NYSE", 200);

    }
}