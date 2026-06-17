package com.fortytwo.cheker;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.fortytwo.server.ClientConnection;

public class ChecksumValidatorHandler extends MessageHandler {
    
    @Override
    public void handle(String message, Map<String, ClientConnection> routingTable) {

        String[] values = message.split("\u0001");
        
        if (values.length == 0) {
            System.out.println("\u001B[31m[-] Mensaje vacío.\u001B[0m");
            return;
        }

        String checksumField = values[values.length - 1];
        String expectedResult = null;

        boolean isValid = false; 
        // 1. Extraer el checksum que viene al final del string 'message' (el tag 10=...)
        if (checksumField.startsWith("10=")) {
            String[] num = checksumField.split("=");
            
            // 2. Calcular el checksum real del resto del mensaje (usando módulo 256)
            if (num.length == 2) {
                int checksumIndex = message.indexOf("10=");
                String messageBody = message.substring(0, checksumIndex);

                expectedResult = calculateChecksum(messageBody); 
                String actualChecksum = num[1];

                // 3. Compararlos
                if (expectedResult.equals(actualChecksum)) {
                    isValid = true;
                }
            }
        }   

        if (isValid) {
            System.out.println("\u001B[92m[i] Checksum OK (Tag 10): " + expectedResult + "\u001B[0m");
            passToNext(message, routingTable);
        } else {
            System.out.println("\u001B[31m[!] Checksum INCORRECT (Tag 10) \u001B[0m");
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
