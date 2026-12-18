package com.ca.field.connector.data;

import java.io.*;
import java.util.*;

import javax.xml.stream.*;

import com.ca.field.connector.config.*;

public class CommandDataSource extends AMdrDataSource {

	Map<String,String> scriptNames; 

	public CommandDataSource( ConnectorConfig _config) {
		super(_config);
	}
	
	BufferedReader strmReader;
	IMdrResultSet rs;

	@Override
	public boolean initialize() {
		
		boolean retval = true;		

    	if ( retval )
    		logger.info( "Datasource initialized" );

		return retval;
	}

	@Override
	public IMdrResultSet connect() {
		// TODO Auto-generated method stub
		return null;
	}

	boolean launchScript( QueryType scriptType ) {
		boolean retval = false;
		
		String cmdString = configData.getScriptCmd( scriptType );
		if ( cmdString == null ) {
			rs = null;
			return false;
		}
		
		logger.debug( "Executing " + scriptType + " command - '" + cmdString + "'" );
    	Runtime rt = Runtime.getRuntime();
    	
    	try {
			Process process = rt.exec( cmdString );
			logger.debug( "Command executing" );
			try {
				process.waitFor();
			}
			catch ( InterruptedException ex ) {}
			
			logger.debug( "...completed. ExitCode = " + process.exitValue() );
			
			strmReader =  new BufferedReader(new InputStreamReader(process.getInputStream()));

			FormatType format = FormatType.extractType( configData.get( "format" ));
			logger.debug( "format = " + format );

			if ( format != null ) {
				retval = true;
				switch ( format ) {
					case XML :
						rs = new XMLResultSet( strmReader );
						break;
					case CSV :
						rs = new DelimitedResultSet( strmReader );
						break;
					default :
						logger.error( "Format " + format + " not supported " );
						retval = false;
				}
			}
		}
    	catch ( IOException ex ) {
    		logger.error( "Error initializing script '" + cmdString + "'", ex );
    	}
    	catch( XMLStreamException ex ) {
    		logger.error( "Error initializing XML Stream ", ex );
    	}
    	
    	if ( rs != null )
    		rs.setDataSource( this );
    	
    	if ( retval )
    		logger.debug( "Script launched successfully" );
    	
    	return retval;
	}
    	
	@Override
	public IMdrResultSet getCIs(boolean getAll) {
		if ( getAll )
			launchScript( QueryType.CI_INITIAL );
		else
			launchScript( QueryType.CI_UPDATE );
		
		if ( rs != null )
			rs.setFilter( "CI" );
		
		return rs;
	}

	@Override
	public IMdrResultSet getAlerts() {
		launchScript( QueryType.ALERT_INITIAL );
	
		if ( rs != null )
			rs.setFilter( "Alert" );
		
		return rs;
	}

	@Override
	public IMdrResultSet getNewAlerts() {
		launchScript( QueryType.ALERT_UPDATE );
		
		if ( rs != null )
			rs.setFilter( "Alert" );
		
		return rs;
	}

}
