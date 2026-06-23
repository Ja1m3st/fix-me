package com.fortytwo.cheker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import com.fortytwo.models.ClientConnection;
import com.fortytwo.models.FixMessage;

public class ChecksumValidatorHandler extends MessageHandler {
    
    @Override
    public void handle(FixMessage msg, Map<String, ClientConnection> routingTable) throws IOException {
        boolean isValid = false;
        String actualChecksum = msg.getTag("10");

        if (actualChecksum != null) {
            String raw = msg.getRawMessage();
            int checksumIndex = raw.indexOf("10=");

            if (checksumIndex != -1) {
                String messageBody = raw.substring(0, checksumIndex);
                String expectedResult = calculateChecksum(messageBody);
                if (expectedResult.equals(actualChecksum)) {
                    isValid = true;
                }
            }
        }

        if (isValid) {
            System.out.println("\u001B[92m       |--> [OK] Checksum validated (Tag 10): " + actualChecksum + "\u001B[0m");
            passToNext(msg, routingTable);
        } else {
            System.out.println("\u001B[31m       |--> [FAIL] Invalid Checksum (Tag 10).\u001B[0m");
        }
    }

    private String calculateChecksum(String message) {
        int sum = 0;
        byte[] bytes = message.getBytes(StandardCharsets.US_ASCII);
        for (byte b : bytes) { sum += b; }
        return String.format("%03d", sum % 256);
    }
}