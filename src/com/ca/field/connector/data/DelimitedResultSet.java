package com.ca.field.connector.data;

import java.util.*;
import java.io.*;

public class DelimitedResultSet extends StreamResultSet {
	
	String delimiter;
	String[] columns;
	int rowMax = -1;
	int curRowPos = 0;
	
	public DelimitedResultSet( String cFileName ) throws FileNotFoundException {
		this( cFileName, "," );
	}

	public DelimitedResultSet( String cFileName, String _delimiter ) throws FileNotFoundException {
		super( cFileName );
		
		if ( getReader() == null )
			logger.error( "Reader is null" );

		delimiter = _delimiter;
		
		setColumns();
	}
	
	public DelimitedResultSet( BufferedReader reader ) throws IOException {
		super( reader );
		
		delimiter = ",";
		
		setColumns();
	}
	
	/**
	 * Sets max number of rows to return before returning null from next() and simulating
	 * the end of the result set
	 * @param max
	 */
	public void setMax( int max ) {
		rowMax = max;
	}
	
	/**
	 * Position the RS to get the next <n> rows
	 */
	public DelimitedResultSet getNext( int size ) {
		rowMax = size;
		curRowPos = 0;
		
		return this;
	}
	
	@Override
	public Map<String, String> next() throws MdrResultSetException {
		Map<String,String> map = null;
		
		// Stop and simulate end of cursor if we've reached the rowMax;
		if ( rowMax != -1 && curRowPos >= rowMax )
			return null;
		
		try {
			String line = readLine();
			
			if ( line != null ) {
				++curRowPos;
				map = new HashMap<String,String>();
				ArrayList<String> values = new ArrayList<String>();
				
				int strPos = 0;
				int tokPos = 0;
				int endPos = -1;
				boolean inQuotedString = false;
				char ch;

				// Need to use a more complicate loop to deal with use case where a value a 
				// quoted string contains a comma
				while ( strPos < line.length() ) {
					ch = line.charAt( strPos++ );
					
					switch (ch) {
						case ',' :
							if ( !inQuotedString ) {
								if ( endPos == -1 )
									endPos = strPos - 1;
								values.add( line.substring( tokPos, endPos ).trim() );
								while ( strPos < line.length() && line.charAt( strPos ) == ' ' )
									++strPos;
								tokPos = strPos;
								endPos = -1;
							}
							break;
						case '"' :
							if ( inQuotedString ) {
								endPos = strPos - 1;
								inQuotedString = false;
							}
							else {
								inQuotedString = true;
								tokPos = strPos;
							}			
							break;
					}
				}
				
				// Capture the last string
				if ( endPos == -1)
					values.add( line.substring( tokPos ));
				else
					values.add( line.substring( tokPos, endPos ));
				
					
				for ( int j = 0 ; j < values.size(); ++ j ) {
					if ( j >= columns.length )
						map.put( "Column" + (j-1), values.get(j) );
					else
						map.put( columns[j], values.get(j));
				}
			}
		}
		catch (IOException ex) {
			throw new MdrResultSetException( ex );
		}
		
		return translate( map );
	}
	
	void setColumns() {
		
		try { 
			String line = readLine();
			
			logger.debug( "Column line = " + line );
			
			line = line.replaceAll( "\"", "" );
			columns = line.split( delimiter );
			logger.debug( "Columns = " + Arrays.asList( columns ));
		} 
		catch ( IOException ex ) {
			// Initialize columns to empty array and use default column names
			columns = new String[] {};
		}
	}

}
