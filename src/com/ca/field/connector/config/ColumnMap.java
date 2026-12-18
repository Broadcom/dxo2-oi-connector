package com.ca.field.connector.config;

import java.util.*;
import java.util.regex.*;

import org.apache.log4j.*;
import org.jdom2.*;


public class ColumnMap {

	static final Logger logger = Logger.getLogger( ColumnMap.class );
	
	String fromCol, toCol, patternStr, formatStr, arrayDelim = null;
	Pattern pattern;
	boolean isArray = false;
	
	public ColumnMap( Element elem ) throws InvalidConfigurationException {

		fromCol = elem.getAttributeValue( "from" );
		toCol = elem.getAttributeValue( "to" );
		
		if ( fromCol == null || toCol == null )
			throw new InvalidConfigurationException( "'from' and 'to' are required for ColumnMap" );
		
		patternStr = elem.getAttributeValue( "pattern" );
		if ( patternStr != null )
			pattern = Pattern.compile( patternStr );
		formatStr = elem.getAttributeValue( "format" );
		/*
	    String delimStr = elem.getAttributeValue( "arrdelim" );
		if ( delimStr != null )
		*/
	}
	
	public void applyColumnMap( Map<String,String> inMap, Set<String> mappedAttrs ) {
		String inVal = inMap.get( fromCol );
		logger.trace( "inMap = " + inMap.toString() );
		logger.trace( "Attempting to map " + fromCol + " to " + toCol + ", input value = " + inVal );
		if ( inVal != null ) {
			String outVal = applyPattern( inVal );
			inMap.put( toCol, outVal );
			mappedAttrs.add( toCol );
			logger.trace( "Added translation: '" + toCol + "=" + outVal + "'" );
		}
			
	}
	
	public boolean applyColumnMap( Map<String,String> inMap, Map<String,String> outMap ) {
		String inVal = inMap.get( fromCol );
		
		boolean appliedMap = false;
		if ( inVal == null )
			logger.debug( "'" + fromCol + "' not found in input map" );
		else {
			logger.trace( "Raw value = " + inVal );
			String outVal = applyPattern( inVal );
			//2025-06-12 - Don't put empty value into map
			if ( !outVal.isEmpty()) {
				logger.trace( "Setting " + toCol + " to " + outVal );
				outMap.put( toCol, outVal );
				appliedMap = true;
			}
		}
		
		return appliedMap;
		
	}
	
	String applyPattern( String inVal ) {
		String retval = null;
		
		if ( pattern == null )
			if ( formatStr == null )
				return inVal;
			else {
				retval = formatStr.replace( "$1", inVal );
				logger.trace( "'" + inVal + "' translated to '" + retval );
				return retval;
			}
						
		Matcher m = pattern.matcher( inVal );
		
		if ( m.matches() )
			if ( formatStr == null ) {
				retval = m.group( 1 );
				logger.trace( "Pattern matched - retval = " + retval );
			}
			else
				retval = m.replaceFirst( formatStr );
		
		if ( retval == null ) {
			//2025-06-12 - Return blank value - possibly add a setting to control this behavior
			logger.debug( "No pattern match for pattern " + pattern.toString() );
			return "";
		}
		else {
			logger.trace( "'" + inVal + "' translated to '" + retval + "'" );
			return retval;
		}
	}
	
	boolean isArrayMap() {
		return isArray;
	}
	
	String getArrayDelim() {
		return arrayDelim;
	}
	
	public String getToCol() {
		return toCol;
	}
}
