package com.broadcom.aiops.field.utils;

import java.util.*;
import org.apache.log4j.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

public class Utils {

	static Logger logger = LogManager.getLogger( Utils.class );
	static ObjectMapper mapper = new ObjectMapper();
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	public static boolean parseBoolean( String value, Boolean defval ) {
		if ( value == null )
			return defval;
		
		return ( value.equalsIgnoreCase( "true" ) || value.equalsIgnoreCase( "yes" ) || value.equalsIgnoreCase( "1" ) );
	}
	
	public static int parseInt( String value, int defval ) {
		if ( value == null )
			return defval;
		
		int intVal;
		try {
			intVal = Integer.parseInt( value );
		}
		catch ( NumberFormatException ex ) {
			logger.warn( "Error parsing '" + value + "' as integer. Returning default value: " + defval );
			intVal = defval;
		}
		
		return intVal;
	}
	
	public static float parseFloat( String value, float defval ) {
		if ( value == null )
			return defval;
		
		float floatVal;
		try {
			floatVal = Float.parseFloat( value );
		}
		catch ( NumberFormatException ex ) {
			logger.warn( "Error parsing '" + value + "' as float. Returning default value: " + defval );
			floatVal = defval;
		}
		
		return floatVal;
	}
	
	public static String parseString( String value, String defval ) {
		if ( value == null )
			return defval;
		else
			return value;
	}
	
	public static double getDuration( long startTime, long endTime ) {
		return ( endTime - startTime ) / 1000.0;
	}
	
	public static String checkReqAttrs( Map<String,?> map, String[] attrs ) {
		String missing = "";
		
		for ( String attr : attrs ) {
			if ( map.get( attr ) == null )
				missing += ( missing.length() > 0 ? "," : "" ) + attr;
		}
		
		return missing;
	}
	
	public static String getJsonProperty( JsonNode node, String propName ) {
		return getJsonProperty( node, propName, "" );
	}
	
	public static ArrayNode getJsonArray( String str ) {
		ArrayNode retArr = nf.arrayNode();
		retArr.add( str );
		
		return retArr;
	}
	
	public static String getJsonProperty( JsonNode objNode, String propName, String defaultVal ) {
		String retval = defaultVal;
		
		JsonNode node = objNode.get( propName );
		if ( node == null && propName.length() > 0 ) {
			boolean tryAgain = true;
			char firstChar = propName.charAt(0);
			if ( Character.isLowerCase( firstChar ) )
				firstChar = Character.toUpperCase( firstChar );
			else if ( Character.isUpperCase( firstChar )) 
				firstChar = Character.toLowerCase( firstChar );
			else
				tryAgain = false;
			
			if ( tryAgain ) {
				String newName = Character.toString( firstChar );
				if ( propName.length() > 1 )
					newName = newName + propName.substring( 1 );
				node = objNode.get( newName );
			}
		}
		
		if ( node != null )
			retval = node.asText();
		
		return retval;
	}

	public static Map<String,String> convertJsonToMap( JsonNode payload ) {
		Map<String,String> map = new HashMap<String,String>();
		
		
		if ( payload.isObject() )
			addJsonObjectToMap( map, (ObjectNode) payload, "" );
		else if ( payload.isArray() ) 
			addJsonArrayToMap( map, (ArrayNode) payload, "" );
		else 
			logger.warn( "Base Json payload must be object or array" );
	
		return map;
	}
	
	public static void addJsonObjectToMap( Map<String,String> map, ObjectNode objNode, String prefix ) {
		
		Iterator<String> iter = objNode.fieldNames();
		while ( iter.hasNext() ) {
			String item = iter.next();
			JsonNode node = objNode.get( item );
			
			if ( node.isObject() ) 
				addJsonObjectToMap( map, (ObjectNode) node, prefix + item + "." );
			else if ( node.isArray() )
				addJsonArrayToMap( map, (ArrayNode) node, prefix + item );
			else 
				map.put( prefix + item, node.asText() );
		}
		
	}
		
		
	public static void addJsonArrayToMap( Map<String,String> map, ArrayNode arrNode, String nodeName ) {
		
		Iterator<JsonNode> iter = arrNode.elements();
		
		List<String> valueList = new ArrayList<String>();
		
		while ( iter.hasNext() ) {
			JsonNode node = iter.next();
			if ( node.isArray() )
				logger.warn( "Nested arrays not supported" );
			else if ( node.isObject() ) {
				addJsonObjectToMap( map, (ObjectNode) node, nodeName + "." );
				break;  // Only add 1st entry in the arrwhiY
			}
			else
				valueList.add( node.asText() );
		}
		
		map.put( nodeName, String.join( ",", valueList ) );
	}
	
	/*
	public static List<String> getJsonPropertyAsList( JsonNode jsonObj, String propName ) throws InvalidConfigurationException {
		
		List<String> retArr = new ArrayList<String>();
		
		ArrayNode arrObj = (ArrayNode) jsonObj.get( propName );
		if ( arrObj != null )
			try {
				retArr = mapper.readValue( arrObj.traverse(), new TypeReference<ArrayList<String>>() {} );
			}
			catch ( Exception ex ) {
				throw new InvalidConfigurationException( "Error reading metric names", ex );
			}
		else
			throw new InvalidConfigurationException( "Config property " + propName + " not found" );
		
		return retArr;
		
	}
	*/
	

}
