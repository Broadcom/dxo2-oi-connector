package com.broadcom.aiops.field.oiconn;

import java.util.*;

import org.slf4j.*;
import org.jdom2.*;

import com.broadcom.aiops.field.datautils.JsonObject;
import com.broadcom.aiops.field.utils.*;

public class PayloadFilter {

	static Logger logger = LoggerFactory.getLogger( PayloadFilter.class );
	
	boolean isIncludeFilter = true;  // Default to include filter
	boolean doDataFilter = true;  
	RegexFilter filter;
//	JsonPath jsonPath;
	String pathExp, filterExp;
	
	
	public PayloadFilter( Element conf ) throws InvalidConfigurationException {
		if ( "exclude".equalsIgnoreCase( conf.getAttributeValue( "type" ))) 
			isIncludeFilter = false;
		pathExp = conf.getAttributeValue( "attrpath" );
		filterExp = conf.getAttributeValue( "filterexp" );

		doDataFilter = Utils.parseBoolean( conf.getAttributeValue( "dataFilter"), true );
		
		if ( pathExp == null || filterExp == null )
			throw new InvalidConfigurationException( "'attrpath' and 'filterexp' are required on filter tag" );

		filter = new RegexFilter( filterExp );
//		jsonPath = JsonPath.compile( pathExp );
		
		logger.info( "Created " + ( isIncludeFilter ? "include" : "exclude" ) + " filter on '" + pathExp + "' matching expression '" + filterExp + "'" );
	}
	
	public boolean includePayload( JsonObject jsonData, String keyVal ) {
		if ( isIncludeFilter )
			return matches( jsonData, keyVal );
		else
			return !matches( jsonData, keyVal );
	}

	boolean matches( JsonObject jsonData, String keyVal ) {
		boolean retval = false;
		
		String valueObj;
		try {
			valueObj = jsonData.get( pathExp );
			logger.trace( "Checking filter against value '" + valueObj.toString() + "'" );
			if ( valueObj == null || valueObj.isEmpty() )
				retval = false;
			else			
				retval = filter.matches( valueObj.toString() );
		}
		/*
		catch ( PathNotFoundException ex ) {
			logger.debug( "No match for path " + pathExp + " in payload (key=" + keyVal + ")"  );
		}
		*/
		catch ( ClassCastException ex2 ) {
			logger.warn( "Filter expression does not match payload ", ex2 );
			logger.debug( "jsonPath = " + pathExp + ", payload = " + jsonData.toString() );
		}
		catch ( NullPointerException ex3 ) {
			if ( jsonData == null )
				logger.error( "Null payload" );
			else if ( filter == null )
				logger.error( "Filter is null");
			else 
				logger.error( ex3.getMessage(), ex3 );
		}
		
		return retval;
	}
	
	@Override
	public String toString() {
		return ( "'" + pathExp + "' " + ( isIncludeFilter ? "IN" : "NOT IN" ) + " '" + filterExp + "'" );
	}
	
}
