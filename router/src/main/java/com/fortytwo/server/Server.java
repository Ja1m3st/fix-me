package com.fortytwo.server;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.Set;
import java.util.Iterator;
import java.net.*;


public class Server {
	
	private ServerSocketChannel brokerSocketChannel;
    private ServerSocketChannel marketSocketChannel;
	private Selector selector;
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
                                System.out.println("NUEVO BROKER conectado: " + client.getRemoteAddress());
                                // TODO: Asignar ID de Broker, guardarlo en la tabla y enviar bienvenida
                            } else if (localPort == marketPort) {
                                System.out.println("NUEVO MARKET conectado: " + client.getRemoteAddress());
                                // TODO: Asignar ID de Market, guardarlo en la tabla y enviar bienvenida
                            }
						}
					}

					if (key.isReadable()) {
						SocketChannel client = (SocketChannel) key.channel();
						ByteBuffer buffer = ByteBuffer.allocate(1024);
						int bytesRead = client.read(buffer);

						if (bytesRead == -1) {
                            System.out.println("Cliente desconectado: " + client.getRemoteAddress());
                            client.close();
                            key.cancel();
                            // TODO: Eliminar al cliente de tu tabla de enrutamiento
                        } else if (bytesRead > 0) {
                            String message = new String(buffer.array(), 0, bytesRead).trim();
                            System.out.println("Mensaje recibido: " + message);
                        }
					}
				} catch (IOException e) {
					key.cancel();
					try {
						key.channel().close();
					} catch (IOException ex) {
						// Ignorar error al cerrar
					}
				}
			}
		}
	}

	public void stop() throws IOException {
        running = false;
        if (selector != null) selector.wakeup();
        if (selector != null) selector.close();
        if (brokerSocketChannel != null) brokerSocketChannel.close();
        if (marketSocketChannel != null) marketSocketChannel.close();
    }
}
