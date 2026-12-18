package com.ca.field.connector.data;

import java.util.*;

import org.apache.log4j.Logger;
import org.jdom2.*;
import com.ca.field.connector.config.*;

public abstract class AMdrDataSource implements IMdrDataSource {

	protected IMdrResultSet reader;
	protected ConnectorConfig configData;
	protected Logger logger = Logger.getLogger(this.getClass());
	
	public AMdrDataSource( ConnectorConfig _config ) {
		configData = _config;
	}
	
	public abstract boolean initialize();
	
	public abstract IMdrResultSet connect();

	public abstract IMdrResultSet getCIs( boolean getAll );
	
	public abstract IMdrResultSet getAlerts();
	
	public abstract IMdrResultSet getNewAlerts();
	
	public String getKeyVal( Map<String,String> map ) {
		
		String retval = null;
		
		String keyColName = configData.get( "keyColName" );
		
		if ( keyColName != null ) 
			retval = map.get( keyColName );
		
		return retval;
	}
	
	protected Map<String,String> translate( Map<String,String> inMap ) {
		Map<String,String> outMap = null;
		
		/*
		String oldKey, newKey, value;
		List<String> remKeys = new ArrayList<String>();
		*/
		
		logger.debug( "Translating map " + inMap );
		
		//JJM 2023-12-04 Modify to ONLY copy columns specified in defaults or column map to outMap
		if ( inMap != null ) {
			outMap = configData.translateMap( inMap );
			/*
			outMap.putAll( configData.getDefaults() );
			
			for ( Map.Entry<String,String> entry : inMap.entrySet() ) { 
				oldKey = entry.getKey();
				newKey = configData.translateColumn( oldKey );
				if ( !oldKey.equals( newKey ) ) 
					outMap.put( newKey, entry.getValue());
			}
			*/
		}
		
		logger.debug( "outMap = " + outMap );
		
		return outMap;
	}

}
	
	
