package com.fortytwo;
import java.io.BufferedReader;
import java.io.IOException;


import com.fortytwo.server.Server;

public class RouterApplication {
    public static void main(String[] args) throws IOException {
        System.out.println("Hello Router");

        Server server=new Server();
        server.start(5002, 5001);
    }
}