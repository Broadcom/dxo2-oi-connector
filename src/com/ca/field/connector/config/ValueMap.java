package com.ca.field.connector.config;

import java.util.*;

import org.jdom2.*;
import org.apache.log4j.*;

public class ValueMap {
	
	static Logger logger = Logger.getLogger( ValueMap.class );

	String inCol, outCol;
	List<ValueMapEntry> mapRules = new ArrayList<ValueMapEntry>();
	
	public ValueMap( String _inCol, String _outCol, List<Element> mapEntryData ) throws InvalidConfigurationException {
		inCol = _inCol;
		outCol = _outCol;
		
		for ( Element elem : mapEntryData ) {
			String inMatch = elem.getAttributeValue( "inmatch" );
			String outval = elem.getAttributeValue( "outval" );
			
			if ( inMatch == null || outval == null )
				throw new InvalidConfigurationException( "ValueMap for " + inCol + ": mapentry invalid" );
			
			mapRules.add( new ValueMapEntry( inMatch, outval ));
		}
	}
	
	public String applyMap( Map<String,String> inMap, Map<String,String> outMap ) {
		String newVal = getMappedValue( inMap );
		
		if ( newVal != null ) {
			outMap.put( outCol, newVal );
			return outCol;
		}
		else
			return null;
	}
	
	public String applyMap( Map<String,String> inputMap ) {
		String newVal = getMappedValue( inputMap );
		
		if ( newVal != null ) { 
			inputMap.put( outCol, newVal );
			return outCol;
		}
		else
			return null;
	}
	
	public String getMappedValue( Map<String,String> inputMap ) {
		String inVal = inputMap.get( inCol );
		
		String newVal = null;
		if ( inVal != null ) {
			for ( ValueMapEntry rule : mapRules ) {
				if ( rule.matches( inVal ) ) {
					newVal = rule.getValue();
					break;
				}
			}
		}

		if ( newVal != null )
			logger.debug( inCol + " valueMap replacing " + inVal + " with " + newVal + " into " + outCol );
		
		return newVal;
	}

}
