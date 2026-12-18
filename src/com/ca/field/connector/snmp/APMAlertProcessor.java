package com.ca.field.connector.snmp;

import java.io.UnsupportedEncodingException;
import java.util.*;
import java.security.*;

import org.apache.log4j.*;

import com.ca.field.connector.ConnUtils;

public class APMAlertProcessor {

	static Logger logger = Logger.getLogger( APMAlertProcessor.class ); 

	// Severities
	private final static String[] apmseverity = new String[] {
			"Unknown", "Normal", "Major", "Critical" 
	};
    private static final String rawByteStreamPattern = "^([0-9a-fA-F]{2})(:[0-9a-fA-F]{2})+$";
	
	public APMAlertProcessor() {
		// TODO Auto-generated constructor stub
	}

    public static boolean translateAPMAlert( Map<String,String> alertMap ) {
    	logger.debug( "Processing CAAPM Alert" );
    	logger.debug( "Raw alert map: " + alertMap.toString() );
    	
    	if ( "true".equals(alertMap.get( "isTest" )) ) {
    		logger.info( "Test trap received - not processing" );
    		return false;
    	}
    	
    	int status = Integer.parseInt( alertMap.get( "alertStatus" ));
    	if ( status < 0 || status > apmseverity.length ) {
    		logger.warn( "CAAPM trap - invalid status passed: " + status + " - ignoring alert" );
    		return false;
    	}
    	
    	if ( !validAlert( alertMap ))
    		return false;
    	
    	boolean isSummaryAlert = isSummaryAlert( alertMap );
    	logger.debug( "Summary Alert = " + isSummaryAlert );
    	
    	alertMap.put( "Severity", apmseverity[status] );
    	
    	String host = alertMap.get( "host" );
    	String process = alertMap.get( "process" );
    	String agent = alertMap.get( "agent" );
    	String metric = alertMap.get( "metric" );
    	String dashboardURL = alertMap.get( "dashboardURL" );
    	String alertMessage = alertMap.get( "alertmessage" );
    	String alertName = alertMap.get( "alertName" );
    	alertName = ( alertName != null ) ? alertName : metric ;
    	
    	// Parse alertName out of message
    	String tempMessage;
    	logger.debug( "Original alertName = " + alertName );
		if ( alertMessage.matches( rawByteStreamPattern ) ) {
			alertMessage = alertMessage.replace( ":", "" );
			alertMessage = alertMessage.replace( "0x", "" );
			alertMessage = decodeByteStreamAsUTF( alertMessage );
			logger.debug( "Converted alertMessage: " + alertMessage );
		}
		int firstQuote = alertMessage.indexOf( "\"" );
		int secondQuote = -1;
		if ( firstQuote != -1 )
			secondQuote = alertMessage.indexOf( "\"", firstQuote+1 );
    	if ( firstQuote != -1 && secondQuote != -1 ) {
    		alertName = alertMessage.substring( firstQuote+1, secondQuote );
    		logger.debug( "Parsed alertName from message as " + alertName );
    	}
    	
    	String alertKey, summary, type, name;
    	if ( !isSummaryAlert ) {
    		name = host + "_" + process + "_" + agent;
    		alertKey = name + "_" + metric;
    		summary = metric + " violated threshold";
    		type = "AGENT";
    	}
    	else {
    		name = alertMap.get( "mgmtModule" );
    		summary = alertMap.get( "alertName" );
    		alertKey = "MM_" + name;
    		type = "APPLICATION";
    	}
    	
    	// Compose message
    	String metricDetails = "";
    	if ( !isSummaryAlert ) 
    		metricDetails = "Metric Value = " + alertMap.get( "value" ) + ", Threshold = " + alertMap.get( "threshold" );
    	
    	String message = summary + metricDetails; 
    	
    	String alert_unique_id;
    	try {
    		alert_unique_id = ConnUtils.getHash( alertKey + alertName );
    	}
    	catch ( NoSuchAlgorithmException ex ) {
    		logger.error( "Error in hash algorithm - ignoring alert" );
    		return false;
    	}
    	String ci_unique_id;
    	if ( isSummaryAlert ) 
    		ci_unique_id = "MM:" + name;
    	else
    		ci_unique_id = "MAC:" + name;
    	
    	alertMap.put( "name", name );
    	alertMap.put( "host", host );
    	alertMap.put( "alertKey", alert_unique_id );
    	alertMap.put( "ci_unique_id", ci_unique_id );
    	alertMap.put( "type", type );
    	alertMap.put( "ClassName", type );
    	alertMap.put( "Message",  message );
    	alertMap.put( "alertName", alertName );
    	alertMap.put( "Summary",  summary );
    	alertMap.put( "source", "CAAPM" );
    	
    	return true;
    }
    
    static boolean validAlert( Map<String,String> map ) {
    	if ( map.get( "alertedComponent" ) != null )
    		return true;
    	
    	if ( isSummaryAlert( map ) )
    		return true;
    	
    	if ( map.get( "agent" ) == null || map.get( "process" ) == null || map.get( "host" ) == null ) {
    		logger.debug( "invalid APM alert: host=" + map.get( "host" ) + " process=" + map.get( "process" ) + 
    				" agent= " + map.get( "agent" )); 
    		return false;
    	}
    	else
    		return true;
    }
    
    static String decodeByteStreamAsUTF(String rawByteStream) 
    {   	
    	String retval = rawByteStream;
    	String charEncoding = "UTF-8";
    	
    	logger.debug("Char Encoding :::" +charEncoding);
    	
    	try {
    		byte[] bytes = org.apache.commons.codec.binary.Hex.decodeHex(rawByteStream.toCharArray());
    		retval = new String(bytes, charEncoding);
    	}
    	catch ( UnsupportedEncodingException ex ) {
    		logger.warn( "Problem with decoding message - returning original" );
    	}
    	catch ( org.apache.commons.codec.DecoderException ex ) {
    		logger.warn( "Problem with decoding message - returning original" );
    	}
    	
    	return retval;
    }
    
    static boolean parseBoolean( String inputVal, boolean defaultVal ) {
    	boolean retVal = defaultVal;
    	
    	if ( inputVal != null ) 
    		if ( "true".equalsIgnoreCase( inputVal ) || "yes".equalsIgnoreCase( inputVal ) || "1".equals( inputVal ) ) 
    			retVal = true;
    		else if ( "false".equalsIgnoreCase( inputVal ) || "no".equalsIgnoreCase( inputVal ) || "0".equals( inputVal ))
    			retVal = false;
    			
    	return retVal;
    }    
    	
    static boolean isSummaryAlert( Map<String,String> map ) {
    	String msg = map.get( "message" );
    	
    	return ( msg != null && msg.contains( "The Summary Alert" ));
    }
}
