package com.fortytwo.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class DatabaseManager {

	private static final String DB_URL = "jdbc:sqlite:fixme_database.db";
	private static DatabaseManager instance;

	private DatabaseManager() {
		initDatabase();
	}

	public static synchronized DatabaseManager getInstance() {
		if (instance == null) {
			instance = new DatabaseManager();
		}
		return instance;
	}


	private void initDatabase() {
		String createTransactionsTable = "CREATE TABLE IF NOT EXISTS transactions ("
				+ "id INTEGER PRIMARY KEY AUTOINCREMENT,"
				+ "broker_id TEXT NOT NULL,"
				+ "market_id TEXT NOT NULL,"
				+ "instrument TEXT NOT NULL,"
				+ "side TEXT NOT NULL,"
				+ "quantity INTEGER NOT NULL,"
				+ "price REAL NOT NULL,"
				+ "status TEXT NOT NULL,"
				+ "timestamp DATETIME DEFAULT CURRENT_TIMESTAMP"
				+ ");";

		String createInventoryTable = "CREATE TABLE IF NOT EXISTS market_inventory ("
				+ "instrument TEXT PRIMARY KEY,"
				+ "quantity INTEGER NOT NULL"
				+ ");";

		try (Connection conn = DriverManager.getConnection(DB_URL);
			Statement stmt = conn.createStatement()) {
			
			stmt.execute(createTransactionsTable);
			stmt.execute(createInventoryTable);
			System.out.println("\u001B[32m[DB] Base de datos inicializada correctamente.\u001B[0m");
			
		} catch (SQLException e) {
			System.err.println("\u001B[31m[DB ERROR] Error inicializando la BD: " + e.getMessage() + "\u001B[0m");
		}
	}

	public synchronized void logTransaction(String brokerId, String marketId, String instrument, String side, int qty, double price, String status) {
        String sql = "INSERT INTO transactions(broker_id, market_id, instrument, side, quantity, price, status) VALUES(?,?,?,?,?,?,?)";
        
        try (Connection conn = DriverManager.getConnection(DB_URL);
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setString(1, brokerId);
            pstmt.setString(2, marketId);
            pstmt.setString(3, instrument);
            pstmt.setString(4, side);
            pstmt.setInt(5, qty);
            pstmt.setDouble(6, price);
            pstmt.setString(7, status);
            
            pstmt.executeUpdate();
            
        } catch (SQLException e) {
            System.err.println("[DB ERROR] Error al guardar transacción: " + e.getMessage());
        }
    }

	public synchronized void updateInventoryState(String instrument, int newQuantity) {
        String sql = "INSERT INTO market_inventory (instrument, quantity) VALUES (?, ?) "
                   + "ON CONFLICT(instrument) DO UPDATE SET quantity = ?";
        
        try (Connection conn = DriverManager.getConnection(DB_URL);
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            
            pstmt.setString(1, instrument);
            pstmt.setInt(2, newQuantity);
            pstmt.setInt(3, newQuantity);
            
            pstmt.executeUpdate();
            
        } catch (SQLException e) {
            System.err.println("[DB ERROR] Error al actualizar inventario: " + e.getMessage());
        }
    }

    public Map<String, Integer> loadSavedInventory() {
        Map<String, Integer> savedInventory = new ConcurrentHashMap<>();
        String sql = "SELECT instrument, quantity FROM market_inventory";
        
        try (Connection conn = DriverManager.getConnection(DB_URL);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            
            while (rs.next()) {
                savedInventory.put(rs.getString("instrument"), rs.getInt("quantity"));
            }
            
        } catch (SQLException e) {
            System.err.println("[DB ERROR] Error al cargar inventario: " + e.getMessage());
        }
        return savedInventory;
    }

}
