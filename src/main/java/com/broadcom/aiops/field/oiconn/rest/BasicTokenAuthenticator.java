package com.broadcom.aiops.field.oiconn.rest;

import java.util.*;

import com.fasterxml.jackson.databind.JsonNode;

import com.broadcom.aiops.field.utils.*;

public class BasicTokenAuthenticator extends AAuthenticator implements ITokenAuth {

	String authToken;
	
	public BasicTokenAuthenticator( Properties loginProps ) throws InvalidConfigurationException {
		super( loginProps );
		validate();
	}
	
	@Override
	public boolean authenticate( RESTConnection conn ) {
		String authPrefix = loginProps.getProperty( "authprefix" );
		if ( authPrefix == null )
			authPrefix = "Bearer";
		authToken = loginProps.getProperty( "token" );

		conn.setHeader( "Authorization", authPrefix + " " + authToken );
		
		//String loginUri = loginProps.getProperty( "uri" );
		
		if ( loginUri == null )
			return true;
		else {
			conn.executeGetJson( loginUri, null);
			return ( conn.getRespStatus() == 200 );
		}
	}
	
	@Override
	public boolean isTokenAuth() {
		return true;
	}
	
	public boolean isTokenExpired() {
		return false;
	}
	
	public boolean refreshToken( RESTConnection conn ) {
		return true;
	}

	protected void validate() throws InvalidConfigurationException {
		authToken = loginProps.getProperty( "token" );
		if ( authToken == null )
			throw new InvalidConfigurationException( "'token' is a required attribute in the login section for this consumer" );
	}
}
