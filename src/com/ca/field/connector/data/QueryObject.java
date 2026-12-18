package com.ca.field.connector.data;

import java.sql.*;
import java.util.*;

import org.apache.log4j.*;

public class QueryObject extends AMdrResultSet implements IMdrResultSet {
	
	Connection conn;
	String[] columnNames;
	int numCols;
	String queryStr;
	PreparedStatement stmt;
	ResultSet rs;
	Map<String,String> columnMap;
	Map<Integer,String> rsColumnNames;
	ResultSetMetaData metaData;
	
	Logger logger = Logger.getLogger(getClass());
	
	public QueryObject( String sql ) {
		queryStr = sql;
	}
	
	public QueryObject( String sql, Map<String,String> map ) {
		queryStr = sql;
		columnMap = map;
	}
	
	public QueryObject( Connection _conn, String sql ) {
		queryStr = sql;
		conn = _conn;
	}
	
	public void setConnection( Connection _conn ) {
		conn = _conn;
	}
	
	public void setColumnMap( Map<String,String> map ) {
		columnMap = map;
	}
	
	public ResultSet executeQuery() throws SQLException {
		rs = getStmt().executeQuery();
		
		if ( rs != null && rsColumnNames == null )
			loadColumnNamesFromRS( rs );
		
		return rs;
	}
	
	public void setColumnNames( String[] strarr ) {
		columnNames = strarr;
		numCols = strarr.length;
	}

	void setColumnNamesFromMetaData() throws SQLException {
		ResultSetMetaData meta = rs.getMetaData();
		numCols = meta.getColumnCount();
		
		columnNames = new String[numCols];
		
		for ( int j = 1; j <= numCols; ++j )
			columnNames[j-1] = meta.getColumnName( j );
		
	}
	
	public void setFilter( String filter ) {
		//TODO Implement if/when needed
	}
	
	public Map<String,String> next() {
		HashMap<String,String> map = null;
		
		try {
			if ( columnMap == null && (columnNames == null || columnNames.length == 0) ) 
				setColumnNamesFromMetaData();
			
			if ( rs.next() ) {
				map = new HashMap<String,String>();
				for ( int j = 1; j <= numCols; ++j )
					
					map.put( getColumnName( j), rs.getString( j ) );
			}
		}
		catch ( SQLException ex ) {
			logger.error ( "SQLException iterating QueryObject", ex );
			map = null;
		}
		
		return map;
		
	}
	
	String getColumnName( int colNum ) {
		
		String colName = null, rsColName = null;
		
		// First default to metadata columnName if present
		if ( rsColumnNames != null )
			rsColName = rsColumnNames.get( new Integer( colNum ) );
				
		// Use Column "map" if present
		if ( columnMap != null ) {
			// If there is a mapping for the column name use it
			if ( rsColName != null ) {
				colName = columnMap.get( rsColName );
				if ( colName == null )
					colName = rsColName;
			}
		}
		else
			if ( columnNames != null && columnNames.length >= colNum )
				colName = columnNames[ colNum - 1 ];
			else
				colName = rsColName;
		
		if ( colName == null )
			colName = "Column" + colNum;  // We should never use this but just in case of disaster
		
		return colName;	
	}
	
	void loadColumnNamesFromRS( ResultSet rs ) throws SQLException {	
		ResultSetMetaData meta = rs.getMetaData();
		
		numCols = meta.getColumnCount();
		
		rsColumnNames = new HashMap<Integer,String>();
		
		for ( int j = 1; j <= numCols; ++ j )
			rsColumnNames.put( new Integer( j ), meta.getColumnName( j ) );
	}
	
	public void close() {
		try { 
			rs.close();
		}
		catch (SQLException ex) {
			logger.error( "Error closing ResultSet", ex );
		}
	}
	
	public PreparedStatement getStmt() throws SQLException {
		if (stmt == null) 
			stmt = conn.prepareStatement( queryStr );
		
		return stmt;
	}
	
} // QueryObject
