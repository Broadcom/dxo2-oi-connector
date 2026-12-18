package com.broadcom.aiops.field.datautils;

import java.io.*;
import java.util.*;

import org.apache.logging.log4j.*;

public class CsvWriter {

	File csvFile;
	BufferedWriter writer;
	Logger logger = LogManager.getLogger( CsvWriter.class );
	List<String> columns;
	
	public CsvWriter( String filename ) throws IOException {
		csvFile = new File ( filename );
		
		writer = new BufferedWriter( new FileWriter( csvFile ));
	}
	
	public boolean setColumns( String columnLine ) {
		try {
			writer.write( columnLine );
			writer.newLine();
		}
		catch ( IOException ex ) {
			logger.error( "Error writing to " + csvFile, ex);
			return false;
		}
		setColumns( columnLine.split( "," ));
		return true;
	}
	
	public void setColumns( String[] columnArr ) {
		columns = Arrays.asList( columnArr );
	}
	
	public void write( String lineStr ) {
		try {
			writer.write( lineStr );
			writer.newLine();
		}
		catch ( IOException ex ) {
			logger.error( "Error writing to " + csvFile, ex );
		}		
	}
	
	public void commit() {
		try {
			writer.flush();
		}
		catch (IOException ex ) {}
	}
	
	public void write( Map<String,String> map ) {
		StringBuilder sb = new StringBuilder();
		
		for ( String column : columns ) {
			if ( sb.length() > 0 )
				sb.append( ',' );
			String value = map.get( column );
			if ( value != null )
				if ( value.contains( "," ) )
					sb.append( "\"" + value + "\"" );
				else
					sb.append( value );
		}
		
		write( sb.toString() );
	}
	
	public void close() {
		if ( writer != null )
			try {
				writer.close();
			}
			catch ( IOException ex ) {
				logger.error( "Error closing " + csvFile, ex );
			}
	}
}
