package com.ca.field.util;

import java.sql.*;
import java.util.*;

import com.ca.field.connector.*;

public class DBHashObject {

	protected Map<String,String> data = new HashMap<String,String>();
	protected String loadQuery;
	protected Connection conn;
	protected PreparedStatement stmt;
	
	/**
	 *  
	 * @param conn - Database Connection
	 * @param query - The query to run.  This class assumes that this query will refer to two columns.  
	 *				  Column 1 will be the key and Column 2 will be the value. 				  
	 *
	 */
	public DBHashObject( Connection _conn, String query ) 
			throws SQLException {
		conn = _conn;
		loadQuery = query;
		stmt = conn.prepareStatement( query );
		update();
	}
	
	/**
	 * Updates the cached table from the DB.  It is meant to be called externally on some schedule in the main thread
	 * 
	 * @throws SQLException
	 */
	//TODO Add the scheduler to this class and maintain a collection of all of these
	private void update() throws SQLException {
		ResultSet rs = stmt.executeQuery();
		
		while (rs.next()) {
			data.put( rs.getString(1), rs.getString(2) );			
		}
		rs.close();
	}
	
	public String get( String key ) {
		return data.get( key );
	}
	
	public Map<String,String> getData() {
		return data;
	}
	
}
