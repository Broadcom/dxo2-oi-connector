package com.ca.field.connector;

import java.security.*;
import java.text.SimpleDateFormat;
import java.util.*;

import org.apache.log4j.*;
import org.jdom2.Element;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.core.*;

import com.ca.field.connector.config.InvalidConfigurationException;;

public class ConnUtils {
	
	static Logger logger = Logger.getLogger( ConnUtils.class );
	
	static final SimpleDateFormat usmDateFmt = new SimpleDateFormat( "yyyy-MM-dd'T'HH:mm:ssZ" );
	static SimpleDateFormat utcDateFmt = new SimpleDateFormat( "yyyy-MM-dd'T'HH:mm:ssZ" );

	static {
		utcDateFmt.setTimeZone( TimeZone.getTimeZone("UTC") );
	}
	
	public static Map<String,String> loadMap( String[][] strarr ) {
		Map<String,String> map = new HashMap<String,String>();
		
		for ( int j = 0; j < strarr.length; j++ ) 
			map.put( strarr[j][0], strarr[j][1] );
			
		return map;
	}
	
	public static Map<String,String> initPropsMap( String entitytype ) {
		return initPropsMap( entitytype, null );
	}
	
	public static Map<String,String> initPropsMap( String entitytype, Map<String,String> inMap ) {
		
		Map<String,String> map = new HashMap<String,String>();
		
		map.put( "entitytype", entitytype);
		
		logger.trace( "map = " +  map );
		
		// Copy mappings from input map
		if ( inMap != null )
			map.putAll( inMap );
		
		logger.trace( "now map = " + map );
			
		//map.put( "MdrProduct", conn.getProduct());
		//map.put( "MdrProdInstance", conn.getName());
		
		return map;
	}
	
	public static String getHash( String input ) throws NoSuchAlgorithmException {
		MessageDigest md = MessageDigest.getInstance("SHA-1" );
		byte[] bytes = md.digest(input.getBytes());
        StringBuilder sb = new StringBuilder();
        for ( int i=0; i< bytes.length ;i++ )  
		    sb.append( Integer.toString((bytes[i] & 0xff) + 0x100, 16).substring(1) );
         
        return sb.toString();
	}

	public static String formatTime( Date timeStamp ) {
        StringBuilder sb = new StringBuilder(usmDateFmt.format(timeStamp));
        //sb.insert(22, ':');  // JJM - This is a strange hack to use -hh:mm instead of -hhmm for the UTC format
        					 // Not sure why it's needed, but apparently it it
        return sb.toString();
		
	}
	
	public static String formatUTCTime( Date timeStamp) {
		StringBuilder sb = new StringBuilder(utcDateFmt.format(timeStamp));
		
		return sb.toString();
	}
	
	public static String stackTraceToString( StackTraceElement[] stackTrace ) {
		StringBuffer sb = new StringBuffer();
		sb.append( "Current Stack Trace " );
		for ( StackTraceElement elem : stackTrace ) 
			sb.append ( "\n  at " + elem.toString());
		
		return sb.toString();
	}
	
    public static boolean parseBoolean( String inputVal, boolean defaultVal ) {
    	boolean retVal = defaultVal;
    	
    	if ( inputVal != null ) 
    		if ( "true".equalsIgnoreCase( inputVal ) || "yes".equalsIgnoreCase( inputVal ) || "1".equals( inputVal ) ) 
    			retVal = true;
    		else if ( "false".equalsIgnoreCase( inputVal ) || "no".equalsIgnoreCase( inputVal ) || "0".equals( inputVal ))
    			retVal = false;
    			
    	return retVal;
    }
    
    public static String getJsonString( JsonNode doc ) {
    	ObjectWriter ow = new ObjectMapper().writer().withDefaultPrettyPrinter();
    	
    	String jsonBody = "";
    	try { 
    		jsonBody = ow.writeValueAsString( doc );
    	}
    	catch ( JsonProcessingException ex ) {
    		logger.error( "Invalid Json" );
    	}
    	
    	return jsonBody;
    }
    
    public static String validateConfigAttr( Element elem, String attrName ) throws InvalidConfigurationException {
    	return validateConfigAttr( elem, attrName, null );
    }
    
    public static String validateConfigAttr( Element elem, String attrName, String defVal ) {
    	String retval;
    	
    	if ( defVal == null ) 
    		retval = elem.getAttributeValue( attrName );
    	else
    		retval = elem.getAttributeValue( attrName, defVal );
    	
    	if ( retval == null )
    		throw new InvalidConfigurationException( "Missing attribute - attrName" );
    	
    	return retval;
    }
}