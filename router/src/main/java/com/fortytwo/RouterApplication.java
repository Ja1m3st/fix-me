package com.fortytwo;
import java.io.BufferedReader;
import java.io.IOException;


import com.fortytwo.server.Router;

public class RouterApplication {
    public static void main(String[] args) throws IOException {
        System.out.println("Hello Router");
        
        Router server=new Router();
        server.start(5000, 5001);
    }
}