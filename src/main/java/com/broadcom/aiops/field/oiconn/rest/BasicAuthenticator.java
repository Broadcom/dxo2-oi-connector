package com.broadcom.aiops.field.oiconn.rest;

import java.util.*;

import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.oiconn.connect.*;

public class BasicAuthenticator extends AAuthenticator {
	
	String authType;
	
	public BasicAuthenticator( Properties props ) {
		super( props );
	}
	
	@Override
	public boolean authenticate( RESTConnection conn ) {
		return true;
	}
	
}
