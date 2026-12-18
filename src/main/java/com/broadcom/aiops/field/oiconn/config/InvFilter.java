package com.broadcom.aiops.field.oiconn.config;

import java.util.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.node.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;

public class InvFilter {
	static Logger logger = LoggerFactory.getLogger(InvFilter.class);

	private String id, mapAttr;
	List<String> filterExprList;
	
	public InvFilter( String _id, String attr ) throws InvalidConfigurationException {
		id = _id;
		mapAttr = attr;	
	}
	
	public InvFilter( ObjectNode filterNode ) throws InvalidConfigurationException {
		Utils.exceptIfNull( filterNode, new String[] { "name", "attr", }, "filter" );
		
		id = filterNode.get( "name" ).asText();
		mapAttr = filterNode.get( "attr" ).asText();
	}
	
	
	void validate( ConsumerConfig cfg ) throws InvalidConfigurationException {
		JsonObject settings = cfg.getSettings();
		
		filterExprList = Utils.getJsonPropertyAsList(settings.getNode(), id);
		
	}
	
	public boolean checkMatch( JsonObject data ) {
		String attrVal = data.get( mapAttr );
		if ( attrVal == null ) {
			logger.debug( "Attr " + mapAttr + " not present in map" );
			return false;
		}
		
		for ( String filterExpr : filterExprList ) 
			if ( attrVal.equalsIgnoreCase( filterExpr ) )
				return true;

		// If we're here we didnt' match
		logger.debug( "Item " + attrVal + " does not match filter" );
		
		return false;
	}
	
	
	
}
 
