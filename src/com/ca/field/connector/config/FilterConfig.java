package com.ca.field.connector.config;

import java.util.regex.*;
import java.util.*;

import org.jdom2.*;
import org.apache.log4j.*;

import com.ca.field.connector.ConnUtils;

public class FilterConfig {

	String attr, oper, type, matchText;
	Pattern pattern;
	Logger logger = Logger.getLogger( getClass() );
	
	//2025-08-14 - Add support for "product" and "evesource" tags
	//TODO - Should refactor this to support FilterConfig at evtsource level
	
	String product = null, evtsource = null;
	
	public FilterConfig( Element elem ) throws InvalidConfigurationException {
		
		try {
			type = ConnUtils.validateConfigAttr( elem, "type", "exclude" );
			attr = ConnUtils.validateConfigAttr( elem, "attr" );
			oper = ConnUtils.validateConfigAttr( elem, "oper" );
			
			// Product & evtsource are optional attributes
			product = elem.getAttributeValue( "product" );
			evtsource = elem.getAttributeValue( "evtsource" );
			matchText = ConnUtils.validateConfigAttr( elem, "value" );
	
			if ( oper.equalsIgnoreCase( "regex" )) 
				pattern = Pattern.compile( matchText );
		}
		catch (InvalidConfigurationException ex) {
			throw new InvalidConfigurationException( "Filter Config " + ex.getMessage() );
		}
	}
	
	public boolean isExcluded( Map<String,String> map ) {
		String attrValue = map.get( attr );
		
		if ( product != null ) {
			String productValue = map.get( "product" );
			if ( productValue == null )
				return false;
			else
				if ( !product.equalsIgnoreCase( productValue )) 
					return false;
		}
			
		if ( evtsource != null ) {
			String evtSrcValue = map.get( "eventsource" );
			if ( evtSrcValue == null )
				return false;
			else
				if ( !evtsource.equalsIgnoreCase( evtSrcValue ))
					return false;
			
		}
		
		logger.trace( "Checking '" + attrValue + "' for " + oper + " match against '" + matchText + "'"  );
		
		if ( attrValue == null ) 
			return false;
		else
			return matches( attrValue );
	}

	boolean matches( String text ) {
		if ( oper.equals( "equals" ))
			return matchText.equalsIgnoreCase( text );
		else if ( oper.equals( "regex" )) {
			Matcher m = pattern.matcher( text );
			return m.matches();
		}
		else if ( oper.equalsIgnoreCase( "startswith" )) {
			return text.startsWith( matchText );
		}
		else
			return false;
	}
}
