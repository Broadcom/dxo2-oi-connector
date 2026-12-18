package com.ca.field.connector.data;

import java.util.*;
import java.sql.*;

import org.apache.log4j.*;

public class DBResultSet extends AMdrResultSet implements IMdrResultSet {

	ResultSet rs;
	String[] columnNames;
	int numCols = -1;
	
	Logger logger = Logger.getLogger(getClass());
	
	public DBResultSet( ResultSet _rs ) {
		rs = _rs;
	}
	
	public DBResultSet( ResultSet _rs, String[] columns ) {
		rs = _rs;
	}
	
	public void setFilter( String filter ) {
		//TODO Implement if needed
	}
	
	@Override
	public Map<String, String> next() {
		Map<String,String> map = null;
		
		try {
			if ( rs.next() ) {
				map = new HashMap<String,String>();
				if ( numCols == -1 )
					setColumnNamesFromMetaData();
				
				for ( int j = 1; j <= numCols; ++j )
					map.put( columnNames[j-1], rs.getString( j ) );
			
			}
		}
		catch ( SQLException ex ) {
			logger.error( ex );
		}
		
		return map;
	}

	public void close() {
		try {
			rs.close();
		}
		catch (SQLException ex) {
			logger.error( "SQLException closing result set", ex );
		}
	}
	
	void setColumnNamesFromMetaData() throws SQLException {
		ResultSetMetaData meta = rs.getMetaData();
		numCols = meta.getColumnCount();
		
		columnNames = new String[numCols];
		
		for ( int j = 1; j <= numCols; ++j )
			columnNames[j-1] = meta.getColumnName( j ).toLowerCase();
		
	}
}
