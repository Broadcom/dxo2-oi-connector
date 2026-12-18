package com.ca.field.connector.normalize;

import java.util.*;

import org.jdom2.*;
import org.apache.log4j.*;

public class Transformer {
	
	Logger logger = Logger.getLogger( getClass() );
	
	String sourceAttr, targetAttr;
	boolean copyDefault;
	List<TransPattern> transPatterns = new ArrayList<TransPattern>();

	public Transformer( Element rule ) {
		sourceAttr = rule.getAttributeValue( "sourceattr" );
		targetAttr = rule.getAttributeValue( "targetattr" );
		
		String copyStr = rule.getAttributeValue( "copydefault" );
		
		copyDefault = copyStr != null && copyStr.equalsIgnoreCase( "true" );

		List<Element> patterns = rule.getChildren( "Pattern" );
		
		for ( Element elem : patterns )
			transPatterns.add( new TransPattern( elem ));
	}
	
	public Map<String,String> transform( Map<String,String> inMap ) {
		
		String sourceVal = inMap.get( sourceAttr );
		String targetVal = null;
		
		for ( TransPattern trans : transPatterns ) {
			targetVal = trans.checkMatch( sourceVal );
			if ( targetVal != null )   // Stop when first match found
				break;
		}
		
		if ( targetVal == null && copyDefault )
			targetVal = sourceVal;
		
		if ( targetVal != null ) {
			logger.debug( "Repalacing " + targetAttr + " with '" + targetVal + "' from " + sourceAttr + " based on pattern match" );
			inMap.put( targetAttr, targetVal );
		}
			
		return inMap;
	}	
}

