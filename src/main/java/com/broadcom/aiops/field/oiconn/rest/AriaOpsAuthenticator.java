package com.broadcom.aiops.field.oiconn.rest;

import java.io.StringReader;
import java.util.*;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.input.SAXBuilder;
import org.slf4j.*;

import com.broadcom.aiops.field.utils.InvalidConfigurationException;
import com.broadcom.aiops.field.utils.Utils;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public class AriaOpsAuthenticator extends BasicTokenAuthenticator {
	static Logger logger = LoggerFactory.getLogger(AriaOpsAuthenticator.class);
	
	String authSource;

	public AriaOpsAuthenticator(Properties loginProps) throws InvalidConfigurationException {
		super(loginProps);
		// TODO Auto-generated constructor stub
	}
	
	@Override
	public boolean authenticate( RESTConnection conn ) {
		boolean retval = false;

		ObjectNode reqNode = nf.objectNode();
		reqNode.put( "username", userName );
		reqNode.put( "password", pw );
		reqNode.put( "authSource", authSource );
		
		try {
			retval = conn.callAPI( loginUri, mapper.writeValueAsString( reqNode ) );
		}
		catch ( Exception ex ) {
			logger.error( "Error authenticating to Aria Ops", ex );
		}
		
		if ( retval ) {
			String response = conn.getResponse();
			
			retval = false;
			SAXBuilder builder = new SAXBuilder();
			
			try {
				Document doc = builder.build( new StringReader(response) );
				Element elem = doc.getRootElement();
				Namespace ops = Namespace.getNamespace( "http://webservice.vmware.com/vRealizeOpsMgr/1.0/" );
				
				//authToken = elem.getAttributeValue( "token", ops );
				authToken = elem.getChildText( "token", ops );
				logger.debug( "Auth token: " + authToken );
				conn.setHeader( "Authorization", "OpsToken " + authToken );
				conn.setHeader( "Accept", "application/json" );
				
				logger.debug( "Authentication successful - token retrieved and headers set" );
				
				retval = true;
			}
			catch ( Exception ex ) {
				logger.error( "Error parsing auth response", ex );
			}
		}
		
		return retval;
	}
	
	@Override
	protected void validate() throws InvalidConfigurationException {
		authSource = loginProps.getProperty( "authsource" );
		
		if ( authSource == null ) 
			throw new InvalidConfigurationException( "'authsource' is required in the login properties section" );
	}
}
 
