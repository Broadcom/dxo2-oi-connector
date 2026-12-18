package com.ca.field.util;

import java.sql.*;

public class DBConnection {

	Connection conn;
	String dbUser, dbPw, oraSid; 
	
	public DBConnection( ) {}
	
	public Connection getConnection() {
		// TODO Check if connection is null or dead and reconnect if needed
		
		return conn;
	}
	
	public void setConnection( Connection _conn ){
		conn = _conn;
	}
	
	public void setOraSid( String _oraSid ) {
		
	}
	
}
