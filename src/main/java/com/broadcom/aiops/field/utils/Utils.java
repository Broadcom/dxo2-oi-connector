package com.broadcom.aiops.field.utils;

import java.util.*;
import java.io.*;
import org.apache.logging.log4j.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;

public class Utils {

	static Logger logger = LogManager.getLogger( Utils.class );
	static ObjectMapper mapper = new ObjectMapper();
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	static String jsonDir = null;
	
	public static boolean parseBoolean( String value, boolean defval ) {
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

	
	public static long parseLong( String value, int defval ) {
		if ( value == null )
			return defval;
		
		long longVal;
		try {
			longVal = Long.parseLong( value );
		}
		catch ( NumberFormatException ex ) {
			logger.warn( "Error parsing '" + value + "' as long. Returning default value: " + defval );
			longVal = defval;
		}
		
		return longVal;	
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
	
	public static void exceptIfNull( JsonNode node, String[] fieldList, String objectName ) throws InvalidConfigurationException {
		List<String> invalidList = new ArrayList<String>();
		
		for ( String field : fieldList ) {
			if ( node.get( field ) == null ) 
				invalidList.add( field );
		}
		
		if ( invalidList.size() > 0 ) 
			throw new InvalidConfigurationException( "Missing required fields '" + String.join( ",", invalidList ) + 
					                       ( objectName != null ? "' in " + objectName + " object " : "'" ) ); 
		
	}
	
	public static String validateNotNull( JsonNode node, String[] fieldList ) {
		List<String> invalidList = new ArrayList<String>();
		
		for ( String field : fieldList ) {
			if ( node.get( field ) == null ) 
				invalidList.add( field );
		}
		
		return String.join( ",", invalidList );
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
	
	public static void setJsonDir( String dir ) {
		jsonDir = dir;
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
	
	public static List<String> getJsonPropertyAsList( ObjectNode jsonObj, String propName ) throws InvalidConfigurationException {
		
		List<String> retArr = new ArrayList<String>();
		
		JsonNode node = jsonObj.get( propName );
		
		if ( node != null ) {
			if ( node instanceof ArrayNode ) {
				ArrayNode arrObj = (ArrayNode) node;
				try {
					retArr = mapper.readValue( arrObj.traverse(), new TypeReference<ArrayList<String>>() {} );
				}
				catch ( Exception ex ) {
					throw new InvalidConfigurationException( "Error reading json array values", ex );
				}
			}
			else
				retArr.add( node.asText() );
		}
		else
			throw new InvalidConfigurationException( "Config property " + propName + " not found" );
		
		return retArr;
		
	}
	
	static public String writeJson( JsonNode jsonObj ) {
		return writeJson( jsonObj, null );
	}
	
	static public String writeJson( JsonNode jsonObj, String fileName ) {
		String outputDir = ( jsonDir != null ) ? jsonDir : ".";
		
		return writeJson( jsonObj, fileName, outputDir );
	}
	
	static public String getPrettyJson( JsonNode jsonObj ) {
		ObjectWriter ow = new ObjectMapper().writer().withDefaultPrettyPrinter();
		String jsonBody = "<error>";
		
		try {
			jsonBody = ow.writeValueAsString( jsonObj );
		}
		catch ( IOException ex ) {
			logger.error( "Error parsing Json: " + ex.getMessage() );
		}
		
		return jsonBody;
	}
		
	static public String writeJson( JsonNode jsonObj, String fileName, String outputDir ) {
		ObjectWriter ow = new ObjectMapper().writer().withDefaultPrettyPrinter();
		
		String jsonBody = null;
		String filePath;

		if ( fileName == null ) 
			fileName = "dump_" + System.currentTimeMillis() + ".json";

		if ( outputDir != null ) 
			filePath = outputDir + "/" + fileName;
		else
			filePath = fileName;
		
		try {
			jsonBody = ow.writeValueAsString( jsonObj );
			//System.out.println( jsonBody );
			
			writeToFile( filePath, jsonBody );
		} 
		catch ( IOException ex ) {
			logger.error( ex.getMessage(), ex );
		}
		
		return jsonBody;
	}
	
	static public void writeToFile( String filePath, String strToWrite ) throws IOException {
		logger.info( "Writing output to " + filePath );
		FileWriter fw = new FileWriter( filePath );
		fw.write( strToWrite );
		fw.close();
	}
	
	static public String getShortName( String fqdn ) {
		int pos = fqdn.indexOf( '.' );
		
		if ( pos == -1 )
			return fqdn;
		else
			return fqdn.substring(0, pos );
	}

	static public Properties getPropsFromJson( ObjectNode objNode ) {
		Properties props = new Properties();
		if ( objNode == null )
			return null;

		Iterator<String> fieldNames = objNode.fieldNames();
		while ( fieldNames.hasNext() ) {
			String attr = fieldNames.next();
			try {
				String value = objNode.get( attr ).asText();
				logger.trace( attr + " = " + value );
				props.put( attr, value );
			}
			catch ( Exception ex ) {
				logger.warn( "Error converting Json to Properties for field " + attr );
			}
		}
			
		return props;
	}
	
	
}
