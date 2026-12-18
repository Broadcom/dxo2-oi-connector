package com.broadcom.aiops.field.datautils;

import java.io.*;
import java.util.*;

import org.apache.logging.log4j.*;

import com.fasterxml.jackson.databind.node.*;

public class CsvReader implements AutoCloseable {
	BufferedReader reader;
	String[] columns;
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	static Logger logger = LogManager.getLogger( CsvReader.class );
	
	public CsvReader( BufferedReader _rdr ) throws IOException {
		reader = _rdr;
		
		init();
	}
	
	public CsvReader( String fileName ) throws IOException {
		this( new File( fileName ));
	}
		
    public CsvReader( File file ) throws IOException {		
		this ( new BufferedReader( new FileReader ( file )));
	}
	
	void init() throws IOException {
		// First line must be header line
		String columnLine = reader.readLine();
		columns = columnLine.split( "," );
		for ( int j = 0; j < columns.length; ++j )
			columns[j] = columns[j].replaceAll( "[\"]",  "" );
		
		logger.debug( "Columns = " + columnLine );
		logger.debug ( columns.length + " columns found" );
	}
	
	public ObjectNode readNextAsJson() throws IOException {
		List<String> values = readNext();
		
		if ( values == null )
			return null;
		
		ObjectNode node = nf.objectNode();
		
		for ( int j = 0; j < columns.length; ++j ) 
			if ( j < values.size() )
				node.put( columns[j], values.get( j ));

		return node;
	}
	
	public List<Map<String,String>> readAll() throws IOException {
		List<Map<String,String>> retList = new ArrayList<Map<String,String>>();
		
		Map<String,String> map;
		
		while ( ( map = readNextAsMap() ) != null )
			retList.add( map );
		
		return retList;
	}
	
	public List<ObjectNode> readAllAsJson() throws IOException {
		List<ObjectNode> retList = new ArrayList<ObjectNode>();
		
		ObjectNode node;
		
		while ( ( node = readNextAsJson() ) != null )
			retList.add( node );
		
		return retList;
	}
	
	public Map<String,String> readNextAsMap() throws IOException {
		List<String> values = readNext();
		
		if ( values == null )
			return null;
		
		Map<String,String> map = new HashMap<String,String>();
		
		for ( int j = 0; j < columns.length; ++ j )
			if ( j < values.size() )
				map.put( columns[j], values.get( j ) );
		
		return map;
	}
	
	public List<String> readNext() throws IOException {
		String line;
		while ( ( line = reader.readLine() ) != null )
			if ( !line.isEmpty() )
				break;
		
		return parseLine( line );
	}
	
	public String validateColumns( List<String> reqColumns ) {
		StringBuffer sb = new StringBuffer();
		
		List<String> colList = Arrays.asList( columns );
		for ( String col : reqColumns )
			if ( !colList.contains( col ) )
				sb.append( ( sb.length() > 0 ? "," : "" ) + col );
		
		return sb.toString();
	}
	
	List<String> parseLine( String line ) {
		if ( line == null ) 
			return null;
		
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
				
		return values;
	}
	
	public void close() throws IOException {
		if ( reader != null ) 
			reader.close();
	}

}
