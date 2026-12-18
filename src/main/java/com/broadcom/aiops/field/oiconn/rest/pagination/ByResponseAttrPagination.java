package com.broadcom.aiops.field.oiconn.rest.pagination;

import java.util.*;

import org.slf4j.*;
import org.jdom2.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.rest.*;

public class ByResponseAttrPagination extends APaginationScheme {
	public static Logger logger = LoggerFactory.getLogger(ByResponseAttrPagination.class);
	
	private static final String nextPgCfgAttr = "nextPageResultAttr";
	private static String[] requiredFields = new String[] { nextPgCfgAttr };

	private static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	private String nextPgAttrName;
		
	public ByResponseAttrPagination(ObjectNode settings) {
		super(settings);
		
		nextPgAttrName = pgSettings.getProperty( nextPgCfgAttr );
	}

	@Override
	public String[] getRequiredFields() {
		return requiredFields;
	}
	
	
	/**
	 * This class currently only supports JSON
	 */
	
	@Override
	public JsonNode getNextPageResults(RESTConsumer consumer, String urlTempl, JsonNode prevPgResults, Element xmlResults) {
		JsonNode results = null;
		JsonNode nextPageKeyNode = prevPgResults.get( nextPgAttrName );
		
		if ( nextPageKeyNode != null ) {
			WritableJsonObject pgProps = new WritableJsonObject();
			try {
				pgProps.addAttr( "nextPageKeyVal", nextPageKeyNode.asText() );
				String urlStr = consumer.expandUrl( urlTempl, pgProps, null );
				if ( urlStr != null ) {
					logger.debug( "Calling Url " + urlStr );
					results = consumer.getConnection().executeGetJson(urlStr, null );
				}
			}
			catch ( Exception ex ) {
				logger.error( "Exception processing next page: " + ex.getMessage(), ex );
			}
		}
		else
			logger.trace( "results." + nextPgAttrName + " not found" );
		
		return results;
	}
}
 
