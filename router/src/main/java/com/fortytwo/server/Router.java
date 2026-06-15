package com.fortytwo.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.Iterator;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.Random;
import java.net.*;


public class Router {
	
	private ServerSocketChannel brokerSocketChannel;
    private ServerSocketChannel marketSocketChannel;
	private Selector selector;

	private final Map<String, ClientConnection> routingTable = new ConcurrentHashMap<>();
	private final Random random = new Random();
	private volatile boolean running = true;

	public void start(int brokerPort, int marketPort) throws IOException {
		selector = Selector.open();

		brokerSocketChannel = ServerSocketChannel.open();
		brokerSocketChannel.configureBlocking(false);
		brokerSocketChannel.bind(new InetSocketAddress(brokerPort));
		brokerSocketChannel.register(selector, SelectionKey.OP_ACCEPT);
		System.out.println("Escuchando Brokers en el puerto: " + brokerPort);

		marketSocketChannel = ServerSocketChannel.open();
		marketSocketChannel.configureBlocking(false);
		marketSocketChannel.bind(new InetSocketAddress(marketPort));
		marketSocketChannel.register(selector, SelectionKey.OP_ACCEPT);
		System.out.println("Escuchando Markets en el puerto: " + marketPort);

		while (running) {
			selector.select();

			Set<SelectionKey> keys = selector.selectedKeys();
			Iterator<SelectionKey> iterator = keys.iterator();

			while(iterator.hasNext()) {
				SelectionKey key = iterator.next();
				iterator.remove();

				if (!key.isValid()) {
                    continue;
                }

				try {
					if (key.isAcceptable()){
						ServerSocketChannel server = (ServerSocketChannel) key.channel();
						SocketChannel client = server.accept();

						if (client != null) {
							client.configureBlocking(false);
							client.register(selector, SelectionKey.OP_READ);

							int localPort = server.socket().getLocalPort();
                            
                            if (localPort == brokerPort) {
								String newId = generateUniqueId();
								
								ClientConnection broker_client = new ClientConnection(newId, client, "Broker");

								routingTable.put(newId, broker_client);

								client.register(selector, SelectionKey.OP_READ, newId);
								
								// Le enviamos el ID al Broker
								sendInitialId(broker_client);

                            } else if (localPort == marketPort) {
                                System.out.println("NUEVO MARKET conectado: " + client.getRemoteAddress());
                               
                            }
						}
					}

					if (key.isReadable()) {
						SocketChannel client = (SocketChannel) key.channel();
						String senderId = (String) key.attachment();
						ByteBuffer buffer = ByteBuffer.allocate(1024);
						int bytesRead = client.read(buffer);

						if (bytesRead == -1) {
                            System.out.println("\u001B[31m" + "- Cliente desconectado: " + client.getRemoteAddress() + "\u001B[0m");
							routingTable.remove(senderId);
                            client.close();
                            key.cancel();
                        } else if (bytesRead > 0) {
                            String message = new String(buffer.array(), 0, bytesRead).trim();
                            System.out.println("\u001B[36m" + "> Mensaje recibido: " + "\u001B[0m" + message.replace('\u0001', '|')) ;
                        }
					}
				} catch (IOException e) {
					key.cancel();
					try {
						key.channel().close();
					} catch (IOException ex) {
					}
				}
			}
		}
	}

	private String generateUniqueId() {
		String id;
		do {
			id = String.valueOf(100000 + random.nextInt(900000));
		} while (routingTable.containsKey(id));
		return id;
	}

	public void stop() throws IOException {
        running = false;
        if (selector != null) selector.wakeup();
        if (selector != null) selector.close();
        if (brokerSocketChannel != null) brokerSocketChannel.close();
        if (marketSocketChannel != null) marketSocketChannel.close();
    }

	public void sendInitialId(ClientConnection client) {
		try {
			// El subject dice que se le comunica el ID de 6 dígitos.
			// Añado un salto de línea para que el cliente sepa dónde termina el ID si usa Scanner o readLine
			String message = client.getId() + "\n";
			ByteBuffer buffer = ByteBuffer.wrap(message.getBytes(StandardCharsets.UTF_8));
			
			while (buffer.hasRemaining()) {
				client.getChannel().write(buffer);
			}
			client.printConnectionLog();
		} catch (IOException e) {
			System.err.println("Error enviando el ID inicial: " + e.getMessage());
		}
	}
}
