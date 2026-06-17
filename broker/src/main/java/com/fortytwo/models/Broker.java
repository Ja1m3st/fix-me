package com.fortytwo.models;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Set;

public class Broker {
	private SocketChannel clientChannel;
	private String brokerId;
	private Selector selector;
	public volatile boolean running = true;

	public void connectToRouter(String host, int port) {
		try {
			selector = Selector.open();

			clientChannel = SocketChannel.open();

			clientChannel.configureBlocking(false);

			clientChannel.connect(new InetSocketAddress(host, port));

			while (!clientChannel.finishConnect()) {
				System.out.println("Broker: Esperando a que el Router acepte la conexión...");
			}

			clientChannel.register(selector, SelectionKey.OP_READ);

			new Thread(this::listenForMessages).start();

		} catch (Exception e) {
			System.err.println("Error al conectar con el Router: " + e.getMessage());
		}
	}

	// Este es el bucle infinito del Selector que correrá en segundo plano
    private void listenForMessages() {
        try {
            while (running) {
                selector.select(); // Se bloquea aquí (sin gastar CPU) hasta que llega un mensaje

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
            if (running) System.err.println("Error en el bucle de escucha: " + e.getMessage());
        }
    }

	// Función que procesa lo que entra
    private void handleIncomingData(SelectionKey key) throws IOException {
        SocketChannel channel = (SocketChannel) key.channel();
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        int bytesRead = channel.read(buffer);

        if (bytesRead == -1) {
            System.out.println("\u001B[31m[-] El Router ha cerrado la conexión.\u001B[0m");
            channel.close();
            running = false;
            return;
        }

        if (bytesRead > 0) {
            String message = new String(buffer.array(), 0, bytesRead).trim();

            // Lógica sencilla: Si brokerId es nulo, el primer mensaje DEBE ser el ID.
            if (brokerId == null) {
                brokerId = message; // Asignamos el ID
                System.out.println("\u001B[32mBroker: El Router me ha asignado el ID -> " + brokerId + "\u001B[0m");
            } else {
                // Si ya tenemos ID, entonces es una respuesta del Market (Executed / Rejected)
                System.out.println("\u001B[34mBroker: Respuesta recibida -> " + message.replace('\u0001', '|') + "\u001B[0m");
            }
        }
    }

	public void sendMessage(String MsgType, String action, String instrument, int quantity, String market, int price) {
        if (brokerId == null) {
            System.err.println("Aún no tengo un ID del Router. Esperando...");
            return; 
        }

        try {
            String orderId = String.valueOf(System.currentTimeMillis());

            String rawMessage = String.format("8=FIX.4.2|49=%s|11=%s|35=%s|54=%s|55=%s|38=%d|56=%s|44=%d|", 
                                brokerId, orderId, MsgType, action, instrument, quantity, market, price).replace('|', '\u0001');
            
            String checksumStr = calculateChecksum(rawMessage);
            String fixMessage = rawMessage + "10=" + checksumStr + "\u0001\n";

            ByteBuffer buffer = ByteBuffer.wrap(fixMessage.getBytes(StandardCharsets.UTF_8));
            
            while (buffer.hasRemaining()) {
                clientChannel.write(buffer);
            }
            
            System.out.println("Broker: Mensaje enviado -> " + fixMessage.replace('\u0001', '|').trim());

        } catch (IOException e) {
            System.err.println("Error enviando el mensaje: " + e.getMessage());
        }
    }

	private String calculateChecksum(String message) {
		int sum = 0;
		
		// Sumamos el valor ASCII de cada carácter del mensaje
		byte[] bytes = message.getBytes(StandardCharsets.US_ASCII);
		for (byte b : bytes) {
			sum += b;
		}
		
		// Calculamos el módulo 256
		int checksum = sum % 256;
		
		// Lo formateamos para que SIEMPRE tenga 3 dígitos (rellenando con ceros a la izquierda)
		return String.format("%03d", checksum);
	}

    
}
