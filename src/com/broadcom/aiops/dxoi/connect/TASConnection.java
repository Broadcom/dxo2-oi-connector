package com.broadcom.aiops.dxoi.connect;

import java.io.IOException;

import org.apache.log4j.*;
import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.dxoi.data.*;

public class TASConnection extends RESTConnection {
		
	String connToken, tasAuthId;
	
	public TASConnection( String _baseURI ) {
		super( _baseURI );
	}

	public TASConnection( String _baseURI, String _tenantID ) {
		super( _baseURI, _tenantID );
	}
	
	void setTestURI() {
		testURI = null;
		//testURI = "/tas/graph/currenttime";
	}
	
	public void setAuthId( String authId ) {
		tasAuthId = authId;
	}
	
	public void setToken( String _token ) {
		connToken = _token;
	}
	
	@Override
	void addHeaders() {
		addHeader( "Authorization", "Bearer " + connToken );
		if ( tasAuthId != null )
			addHeader( "Auth-Impersonate", tasAuthId );
		logger.debug( "Headers added" );
	}
	
	public JsonNode executeQuery( TASQuery query ) {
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
