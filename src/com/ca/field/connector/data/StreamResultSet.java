package com.ca.field.connector.data;

import java.util.Map;
import java.io.*;

import org.apache.log4j.Logger;

public class StreamResultSet extends AMdrResultSet implements IMdrResultSet {
	
	Logger logger = Logger.getLogger(getClass());
	
	protected BufferedReader srcReader;

	public StreamResultSet( BufferedReader reader ) {
		srcReader = reader;
	}
	
	public StreamResultSet( String cFileName ) throws FileNotFoundException {
		this( new File ( cFileName ));
	}
	
	public StreamResultSet( File file ) throws FileNotFoundException {
		this( new BufferedReader( new FileReader( file )));	
	}
	
	public String readLine() throws IOException {
		return srcReader.readLine();
	}
	
	public void setFilter( String filter ) {
		//TODO Implement if/when needed
	}
	
	@Override
	public Map<String, String> next() {
		logger.error( "We shouldn't be here" );
		return null;
	}
	
	protected Reader getReader() {
		return srcReader;
	}
	
	public void close() {
		if ( srcReader != null )
			try {
				srcReader.close();
			}
			catch (IOException ex) {
				logger.error( "IOException attempting to close stream" );
			}
	}

}
