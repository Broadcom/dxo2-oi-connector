package com.ca.field.connector.normalize;

import java.util.*;
import java.io.*;
import java.nio.*;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.jdom2.*;
import org.apache.log4j.*;

import com.ca.field.connector.config.*;
import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;

public class TableListener implements Runnable {

	static Logger logger = LogManager.getLogger( TableListener.class );
	
	private static Map<String,TableListener> listeners = new HashMap<String,TableListener>();
	
	private Map<String,Map<String,String>> tableMap = new HashMap<String,Map<String,String>>();
	
	private String id, format, keyColumn, fileName, pollIntStr;
	private int pollIntervalMins;
	
	public TableListener( Element config ) throws InvalidConfigurationException {
		id = config.getAttributeValue( "id" );
		format = config.getAttributeValue( "format" );
		keyColumn = config.getAttributeValue( "keycol" );
		fileName = config.getAttributeValue( "filename" );
		pollIntStr = config.getAttributeValue( "pollinterval_mins" );
		
		pollIntervalMins = Utils.parseInt( pollIntStr, 60);
		
		if ( keyColumn == null || fileName == null ) {
			throw new InvalidConfigurationException( "'filename' and 'keycol' are required for TableListener" );
		}
		
		// Check for existence of CSV file
		if ( !Files.exists( Paths.get( fileName )))
			if  ( !Files.exists( Paths.get( "data/" + fileName )) )
				throw new InvalidConfigurationException( "File '" + fileName + "' cannot be found" );
			else {
				fileName = "data/" + fileName;
			}
		
	}
	
	public static TableListener create( Element config ) {
		String id = config.getAttributeValue( "id" );
		if ( id == null || get( id ) != null )
			throw new InvalidConfigurationException( "Missing or duplicate 'id' for TableListener - unable to create" );

		
		TableListener listener = new TableListener( config );
		listeners.put( id, listener );
		
		return listener;
	}
	
	public static TableListener get( String id ) {
		return listeners.get( id );
	}
	
	public static Map<String,String> getRow( String tableId, String lookupVal ) {
		TableListener listener = listeners.get( tableId );
		
		if ( listener != null ) 
			return listener.getRow( lookupVal );
		else {
			logger.debug( "Table '" + tableId + "' not found" );
			return null;
		}
	}
	
	public static Collection<TableListener> getListeners() {
		return listeners.values();
	}
	
	public String getId() {
		return id;
	}
	
	public Map<String,String> getRow( String lookupVal ) {
		return tableMap.get( lookupVal );
	}
	
	
	
	@Override
	public void run() {
		boolean isRunning = true;
		
		CsvReader reader;
		long sleepTime;
		while ( isRunning ) {
			boolean loadedOk = false;
			try {
				reader = new CsvReader( fileName );
				List<String> reqCols = Arrays.asList( new String[] { keyColumn } );
				String missingCols = reader.validateColumns( reqCols );
				
				if ( !missingCols.isEmpty() )
					throw new InvalidConfigurationException( "Table " + fileName + " is missing column " + keyColumn );
				
				List<Map<String,String>> allRows = reader.readAll();

				int rowCnt = 0;
				for ( Map<String,String> rowMap : allRows ) {
					String keyColVal = rowMap.get( keyColumn );
					tableMap.put( keyColVal, rowMap );
					logger.trace( "Adding entry " + keyColVal + ": " + rowMap.toString() );
					++rowCnt;
				}
				
				logger.info( rowCnt + " entries loaded from table " + fileName );
				sleepTime = pollIntervalMins;
			}
			catch ( Exception ex ) {
				logger.error( "Error loading " + fileName + "Will continue to try on 10 minute intervals" );
				sleepTime = 10;
			}
			
			// Wait for next poll cycle
			try {
				Thread.sleep( sleepTime * 60000 );
			}
			catch ( InterruptedException ex ) {
				isRunning = false;
			}
			
		}
	}
}
