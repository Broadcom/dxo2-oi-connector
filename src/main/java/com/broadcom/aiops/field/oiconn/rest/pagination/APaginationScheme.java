package com.broadcom.aiops.field.oiconn.rest.pagination;

import java.util.*;

import org.slf4j.*;
import org.jdom2.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.broadcom.aiops.field.oiconn.rest.RESTConsumer;
import com.broadcom.aiops.field.utils.*;

public abstract class APaginationScheme {
	public static Logger logger = LoggerFactory.getLogger(APaginationScheme.class);
	
	protected Properties pgSettings;
	
	public APaginationScheme( ObjectNode settings ) throws InvalidConfigurationException {
		logger.debug( "Pagination config settings: " + settings.toString() );
		validateSettings( settings );
	}

	protected void validateSettings( ObjectNode settings ) throws InvalidConfigurationException {
		String missingFields = Utils.validateNotNull( settings, getRequiredFields() );
		
		if ( !missingFields.isEmpty() ) {
			throw new InvalidConfigurationException ( "Missing fields " + missingFields + " in pagination configuration" );
		}

		pgSettings = Utils.getPropsFromJson( settings );
	}
	
	/**
	   To support both JSON and XML we use two parameters  The default consumer leaves one null and passes data in the other
	   depending on the content type specified in the configuration
	**/ 
	public abstract JsonNode getNextPageResults( RESTConsumer consumer, String nextPgUrlStr, JsonNode prevPgResults, Element xmlResults );
	
	protected abstract String[] getRequiredFields();
}
 
