package com.ca.field.connector.data;

import java.util.Map;
import java.io.*;

import javax.xml.stream.XMLStreamException;

import com.ca.field.connector.config.*;

public class FileDataSource extends AMdrDataSource {

	String ciFileName = "test-cis.xml";
	String alertFileName = "test-alerts.xml";
	File ciFile, alertFile;
	BufferedReader ciFileReader = null, alertFileReader = null; 
	StreamResultSet alertRS;
	
	public FileDataSource( ConnectorConfig _config) {
		super(_config);
	}

	@Override
	public boolean initialize() {
		boolean retval = true;
		
		// CI file / stream
		String ciFileCfg = configData.get( "cipath" );
		if ( ciFileCfg != null )
			ciFileName = ciFileCfg;
		ciFile = new File ( ciFileName );

		ciFileReader = openFile( ciFile );
		if ( ciFileReader == null )
			retval = false;
		
		String alertFileCfg = configData.get( "alertpath" );
		if ( alertFileCfg != null )
			alertFileName = alertFileCfg;
		alertFile = new File ( alertFileName );

		alertFileReader = openFile( alertFile );
		
		return retval;
	}

	@Override
	public IMdrResultSet connect() {
		// TODO Auto-generated method stub
		return null;
	}

	BufferedReader openFile( File file ) {
		BufferedReader reader = null;
		
		if ( file != null && file.exists() ) {
			try {
				reader = new BufferedReader( new FileReader( file ));
			}
			catch ( IOException ex ) {
				logger.warn( "Unable to open file " + file.getAbsolutePath() );
			}
		}
			
		return reader;
	}
	
	@Override
	public IMdrResultSet getCIs( boolean getAll ) {
		StreamResultSet rs = null;

		ciFileReader = openFile( ciFile );
		
		if ( ciFileReader != null ) {
			try {
				//ciFileReader.reset();

				FormatType format = FormatType.extractType( configData.get( "format" ));
				logger.debug( "format = " + format );

				if ( format != null ) {
					switch ( format ) {
						case XML :
							rs = new XMLResultSet( ciFileReader );
							break;
						case CSV :
							rs = new DelimitedResultSet( ciFileReader );
							break;
						default :
							logger.error( "Format " + format + " not supported " );
							rs = null;
					}
				}
				
			}
			catch ( IOException ex ) {
				logger.error( "IOException occurred trying to get CIs" );
				if ( logger.isDebugEnabled() )
					logger.debug( ex );
			}
	    	catch( XMLStreamException ex ) {
	    		logger.error( "Error initializing XML Stream " );
				if ( logger.isDebugEnabled() )
					logger.debug( ex );
	    	}
		}

    	if ( rs != null )
    		rs.setDataSource( this );
		
		return rs;
	}

	@Override
	public IMdrResultSet getAlerts() {
		StreamResultSet reader = null;
		
		alertFileReader = openFile( alertFile );
		
		if ( alertFileReader != null ) {
			try {
				//alertFileReader.reset();
				if ( reader == null ) 
					throw new IOException( "reader is null" );
				reader = new StreamResultSet( alertFileReader );
			}
			catch ( IOException ex ) {
				logger.error( "IOException occurred trying to get Alertss" );
				if ( logger.isDebugEnabled() )
					logger.debug( ex );
			}
		}
		
		alertRS = reader;
		
		return alertRS;
	}

	@Override
	public IMdrResultSet getNewAlerts() {
		return alertRS;
	}

}
