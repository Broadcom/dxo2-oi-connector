package com.broadcom.aiops.field.oiconn.normalize;

import java.util.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.utils.*;

public class RuleMatchCriteria {
	static Logger logger = LoggerFactory.getLogger(RuleMatchCriteria.class);

	static final String[] fieldList = new String[] { "attr", "oper", "value" };
	
	static ObjectMapper mapper = new ObjectMapper();
	
	private ObjectNode settings;
	
	private String matchAttr;
	private MatchOperator oper;
	private String valueStr = null;
	private List<String> valueList;
	
	public RuleMatchCriteria( ObjectNode node ) throws InvalidConfigurationException {
		settings = node;
		validate();
	}
	
	private void validate() throws InvalidConfigurationException {
		String missingFields = Utils.validateNotNull( settings, fieldList );
		
		if ( !missingFields.isEmpty() )
			throw new InvalidConfigurationException( "Missing '" + missingFields + "' in match criteria" );
		
		try {
			matchAttr = settings.get( "attr" ).asText();
			oper = MatchOperator.valueOf( settings.get("oper").asText().toUpperCase() );
			JsonNode valueNode = settings.get( "value" );
			if ( valueNode instanceof ArrayNode ) 
				valueList = mapper.convertValue( valueNode, List.class);
			else {
				valueStr = valueNode.asText();
				valueList = Arrays.asList( valueStr.split( "," ));
			}
				
		}
		catch ( IllegalArgumentException ex ) {
			throw new InvalidConfigurationException( "oper value '" + settings.get( "oper" ).asText() + "' is not supported" );
		}
		catch ( Exception ex ) {
			throw new InvalidConfigurationException( "Error parsing match criteria for " + matchAttr );
		}
		
		if ( oper == MatchOperator.EQUALS && valueStr == null )
			throw new InvalidConfigurationException( "equals operator does not support an array argument" );
		
	}
	
	public String getMatchAttr() {
		return matchAttr;
	}
	
	boolean checkMatch( String attrVal ) {
		
		boolean retval;
		
		switch (oper) {
			case EQUALS:
				retval = attrVal.equalsIgnoreCase( valueStr );
				break;
			case INLIST:
				retval = valueList.contains( attrVal );
				break;
			default:
				retval = false;
				
		}

		return retval;
	}
	
	
}
 
