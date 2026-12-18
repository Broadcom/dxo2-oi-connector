package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;
import java.util.regex.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.node.*;
import com.broadcom.aiops.field.utils.*;
import com.fasterxml.jackson.databind.*;

public class ColumnMap {
	public static Logger logger = LoggerFactory.getLogger(ColumnMap.class);

	String srcAttr, destAttr, patternStr = null;
	Pattern pattern;
	
	public ColumnMap( String dest, String src ) {
		srcAttr = src;
		destAttr = dest;
		logger.trace( "Added mapping rule from " + src + " to " + dest );
	}
	
	public ColumnMap( String dest, ObjectNode node ) throws InvalidConfigurationException {
		JsonNode srcObj = node.get( "srcattr" );
		JsonNode patternObj = node.get( "pattern" );
		
		if ( srcObj == null ) 
			throw new InvalidConfigurationException( "'srcattr' is required" );
		
		srcAttr = srcObj.asText();
		destAttr = dest;
		
		if ( patternObj != null ) {
			patternStr = patternObj.asText();
			pattern = Pattern.compile( patternStr );
		}
	}

	public String applyPattern( String sourceStr ) {
		Matcher m = pattern.matcher( sourceStr );
		
		if ( m.matches() )
			return m.group(1);
		else
			return null;
	}
}
 
