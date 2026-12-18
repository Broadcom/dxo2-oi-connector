package com.broadcom.aiops.field.oiconn.rest;

import java.util.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import com.broadcom.aiops.field.utils.*;

public abstract class AAuthenticator implements IAuthenticate {
	protected Properties loginProps;

	protected JsonNodeFactory nf = JsonNodeFactory.instance;
	protected ObjectMapper mapper = new ObjectMapper();
	
	protected String loginUri, userName, pw;
	
	public AAuthenticator( Properties props ) {
		loginProps = props;
		
		userName = loginProps.getProperty( "user" );
		pw = loginProps.getProperty( "pw" );
		loginUri = loginProps.getProperty( "uri" );
	}
	
	public static IAuthenticate getAuthenticator( Properties loginProps ) throws InvalidConfigurationException {
		String token = loginProps.getProperty( "token" );
		String authType = loginProps.getProperty( "authtype" );
		
		if ( "ariaops".equalsIgnoreCase( authType ))
			return new AriaOpsAuthenticator( loginProps );
		else if ( token == null )
			return new BasicAuthenticator( loginProps );
		else
			return new BasicTokenAuthenticator( loginProps);
	}
	
	public abstract boolean authenticate(RESTConnection conn);

	@Override
	public boolean isTokenAuth() {
		return false;
	}

}
