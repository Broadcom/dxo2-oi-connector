package com.broadcom.aiops.field.oiconn.rest.pagination;

import java.util.*;

import org.slf4j.*;
import org.jdom2.*;

import com.broadcom.aiops.field.utils.InvalidConfigurationException;
import com.broadcom.aiops.field.utils.Utils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.rest.RESTConsumer;

public class FollowLinkPagination extends APaginationScheme {
	static Logger logger = LoggerFactory.getLogger(FollowLinkPagination.class);

	private static String[] requiredFields = new String[] { "linkpath", "linkattr" };

	private String linkPath, linkAttr;
	
	public FollowLinkPagination(ObjectNode settings) throws InvalidConfigurationException {
		super(settings);
		
		linkPath = pgSettings.getProperty( "linkattr" );
		linkAttr = pgSettings.getProperty( "linkattr" );
	}

	@Override
	public JsonNode getNextPageResults(RESTConsumer consumer, String nextPgUrlStr, JsonNode prevPgResults, Element xmlResults ) {
		JsonNode results = null;
		
		String urlStr = null;
		try {
			String[] xmlTags = linkPath.split( "." );
			Element node = xmlResults;
			for ( String tag : xmlTags ) 
				node = node.getChild( tag );

			urlStr = node.getAttributeValue( linkAttr );
		}
		catch ( Exception ex ) {
			logger.error( "Error getting next page results " + ex.getMessage(), ex );
			return null;
		}
		
		
		return results;
	}

	@Override
	protected String[] getRequiredFields() {
		return requiredFields;
	}
	
	
}
 
