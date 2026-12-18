package com.broadcom.aiops.field.oiconn.connect;

import java.io.IOException;

import org.apache.logging.log4j.*;

import com.broadcom.aiops.field.oiconn.rest.RESTConnection;
import com.fasterxml.jackson.databind.*;

public class TASConnection extends RESTConnection {

	static final Logger logger = LogManager.getLogger( TASConnection.class );
			
	String connToken, tasAuthId;
	
	public TASConnection( String _baseURI ) {
		super( _baseURI );
	}

	public TASConnection( String _baseURI, String _tenantID ) {
		super( _baseURI, _tenantID );
	}
	
	protected void setTestURI() {
		testURI = "/tas/graph/currenttime";
	}
	
	public void setAuthId( String authId ) {
		tasAuthId = authId;
	}
	
	public void setToken( String _token ) {
		connToken = _token;
	}
	
	@Override
	protected void addHeaders() {
		addHeader( "Authorization", "Bearer " + connToken );
		if ( tasAuthId != null )
			addHeader( "Auth-Impersonate", tasAuthId );
		logger.debug( "Headers added" );
	}
	
	JsonNode executeQuery( TASQuery query ) {
		JsonNode retval = null;
		boolean success = false;
		
		try { 
			String queryBody = query.getQueryBody();
			
			success = callAPI( "/tas/graph/query", queryBody, false );
			if ( success ) 
				retval = getResponseAsJson();
			else
				logger.error( "TAS Query failed, status = " + getRespStatus() );
		}
		catch ( IOException ex ) {
			logger.error( ex );
		}

		return retval;
	}
}
