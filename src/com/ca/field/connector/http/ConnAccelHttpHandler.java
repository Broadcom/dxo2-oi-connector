package com.ca.field.connector.http;

import org.apache.log4j.*;

import java.io.*;
import java.util.*;
import java.net.*;

import com.sun.net.httpserver.*;

import org.jdom2.*;
import org.jdom2.input.*;

import com.fasterxml.jackson.databind.*;

import com.ca.field.connector.*;
import com.broadcom.aiops.field.utils.*;


public class ConnAccelHttpHandler implements HttpHandler {

	ICIProcessor processor;
	ConnectorInstance conn;
//	String action;
	
	public ConnAccelHttpHandler( ICIProcessor _proc, ConnectorInstance _conn ) {
		processor = _proc;
		conn = _conn;
	}
	
	/*
	public ConnAccelHttpHandler( IMdrProcessor _proc, String _action ) {
		processor = _proc;
		action = _action;
	}
	*/
	
	Logger logger = Logger.getLogger( getClass() );
	Logger dumplog = Logger.getLogger( "dumplog" );
	
	@Override
	public void handle(HttpExchange t) throws IOException {
		
       InputStream is = t.getRequestBody();
	   Headers h = t.getRequestHeaders();
	   String contentType = h.getFirst( "Content-Type" );
       StringBuilder resp = new StringBuilder();
       Map<String,String> queryParams = null;

       boolean shutdown = false;
       int respCode = 200;
       
       try {
           String action = t.getHttpContext().getPath().substring(1);
           String evtSource = null;
           
           logger.debug( "Processing http action: " + action );

    	   if ( logger.isTraceEnabled()) {
               logger.trace( "ContentType: " + contentType );
	           logger.trace( "Action: " + action );
	           logger.trace( "Raw QueryString: " + t.getRequestURI().getRawQuery());
	           logger.trace( "QueryString: " + t.getRequestURI().getQuery() );
           }
           
    	   queryParams = extractMapFromQuery( t.getRequestURI().getRawQuery() );

    	   if ( logger.isTraceEnabled() )
    		   logger.trace( "QueryMap: " + queryParams );
        
    	   //JJM 2026-01-25 - Modify to support southbound clear
    	   if ( "postAlert".equalsIgnoreCase( action ) || "postAlertOnly".equalsIgnoreCase( action ) || "clearAlertSB".equalsIgnoreCase( action ) ) { 
	    	   Map<String,String> alertMap = null;
	    	   boolean dopost = true;
	    	   
	    	   if ( "application/xml".equals( contentType ) ) {
	    		   try { 
	    	    	   Document doc = new SAXBuilder().build( is );
	    	    	   
	    	    	   Element root = doc.getRootElement();
	    	    	   
	    	    	   alertMap = extractMapFromXml( root );
	    	    	   logger.trace( "XML Received: " + doc.toString() );
	    		   }
	    		   catch ( JDOMException ex ) {
	    			   resp.append( "Error in XML " + ex.getMessage() );
	    		   }
	    	   }
	    	   else if ( "application/json".equals( contentType )) {
	    		   ObjectMapper mapper = new ObjectMapper();
	    		   
	    		   logger.trace( "Process JSON" );
	    		   
	    		   try {
	    			   JsonNode payload = mapper.readTree( is );
	    		   
	    			   if ( logger.isTraceEnabled())
	    				   logger.trace( "Json received: " + payload.toString() );
	    			   else {
	    				   String jsonStr = payload.toString();
	    				   logger.debug( "Json received: " + jsonStr.substring( 0, Math.min( 1000, jsonStr.length() )) );
	    			   }
		    		   
		    		   alertMap = Utils.convertJsonToMap( payload );
		    		   alertMap.put( "isJson", "true" );
		    		   
		    		   evtSource = queryParams.get( "evtsource" );
	
	    		   }
	    		   catch ( Exception ex ) {
	    			   logger.error( ex.getMessage() );
	    		   }

	    		   //dopost = false;
	    	   }
	    	   else {
	    		   alertMap = queryParams;
	    		   evtSource = queryParams.get( "evtsource" );
	    	   }
	    	   		
	    	   if ( alertMap != null ) {
	    		   // Handle southbound use case
	    		   if ( "clearAlertSB".equalsIgnoreCase( action )) {
	    			   String alertId = alertMap.get( "alarm_unique_id" );
	    			   if ( alertId == null ) {
	    				   resp.append( "Error: alarm_unique_id is required" );
	    				   respCode = 500;
	    			   }
	    			   else {
	    				   BaseMdrProcessor clearProcessor = (BaseMdrProcessor) processor;
	    				   boolean isCleared = clearProcessor.clearAlertSB( alertId );
	    				   if ( isCleared )
	    					   resp.append( "Alert '" + alertId + "' cleared from cache" );
	    				   else
	    					   resp.append( "Alert '" + alertId + "' not found in cache" );
	    			   }
	    		   }
	    		   // Normal alert posting
	    		   else {
		    		   // Check if we need to forward this alert to another ConnAccel endpoint
		    		   conn.checkForward( alertMap );
		    		   
			    	   UUID alertGuid = UUID.randomUUID();
			    	   alertMap.put( "alertGUID" , alertGuid.toString() );
		
				       try {
				    	   if ( dopost )
		//		    		   processor.postAlert( alertMap, "postCI".equalsIgnoreCase( action ) );
				    		   processor.postAlert( alertMap, false, "postAlertOnly".equalsIgnoreCase( action ), evtSource );
				    	   respCode = 200;
					       resp.append( "Alert Posted Successfully\n" );
				    	   for ( Map.Entry<String,String> entry : alertMap.entrySet() )
				    		   resp.append( "\t" + entry.getKey() + " = " + entry.getValue() + "\n" );
				    	   resp.append( "\n" );
				       }
				       catch ( Exception ex ) {
				    	   respCode = 500;
				    	   resp.append( "Error Posting Alert:\n" );
			    		   logger.error( ex.getMessage(), ex );
				    	   if ( !(ex instanceof InvalidDataException)) { 
				    		   resp.append( ex.getClass().getName() + "\n" );
				    	   }
				    	   if ( ex.getMessage() != null )
				    		   resp.append( ex.getMessage());
				       }
	    		   }
	    	   }
	    	   else
	    		   respCode = 500;
	       }
	       else if ( "postCI".equalsIgnoreCase( action ) ) {
	    	   if ( !("application/xml".equals( contentType )) ) {
	    		   resp.append( "Missing CI body.  Make sure Content-Type is set to application/xml" );
	    		   respCode = 400;
	    	   }
	    	   else
	    		   respCode = processPostCI( is, resp );
	       }
	       else if ( "delete".equals( action )) {
	    	   String id = queryParams.get( "id" );
	    	   if ( id == null ) {
	    		   respCode = 400;
	    		   resp.append( "Missing parameter 'id'" );
	    	   }
	    	   else {
	    		   Map<String,String> ciMap = new HashMap<String,String>();
	    		   ciMap.put( "MdrElementID", id );
	    		   ciMap.put( "publishAction", "DELETE" );
	
	    		   UUID ciGuid = UUID.randomUUID();
	    		   
	    		   processor.postCI( ciMap, ciGuid) ;
	    		   
	    		   resp.append( "CI GUID: " + ciGuid );
	    		   resp.append( "CI Map:\n" + ciMap.toString());
	    	   }
	       }
	       else if ( "health".equals( action )) {
	    	   resp.append( "ConnectorAccelerator is running" );
	       }
	       else if ( "dump".equals(action)) {
	    	   dumpJson( contentType, is );
	    	   resp.append( "Request received" );
	       }
	       else if ( "stoptest".equals( action ) ) {
	    	   (( BaseMdrProcessor ) processor).stopHttp();
	    	   resp.append( "Server stopped" );
	       }
		   else if ( "shutdown".equals( action )) {
			   resp.append( "Shutdown initiated" );
			   shutdown = true;
		   }
		   else if ( "encrypt".equals( action )) {
			   String pw = queryParams.get( "pw" );
			   if ( pw == null ) 
				   resp.append( "Missing parameter: " + pw );
			   else {
				   try {
					   PasswordEncryptor.init( "${PASSWORD_ENCRYPTOR_SALT}", "${PASSWORD_ENCRYPTOR_PASSPHRASE}" );
					   String encPw = PasswordEncryptor.encrypt( pw );
					   resp.append( "Password:\n\n" + encPw + "\n" );
				   }
				   catch ( Exception ex ) {
					   resp.append( ex.toString() );
				   }
			   }
		   }
		   else if ( "jeffd".equals( action )) {
			   String pw = queryParams.get( "pw" );
			   if ( pw == null ) 
				   resp.append( "Missing parameter: " + pw );
			   else {
				   try {
					   PasswordEncryptor.init( "${PASSWORD_ENCRYPTOR_SALT}", "${PASSWORD_ENCRYPTOR_PASSPHRASE}" );
					   String decPw = PasswordEncryptor.decrypt( pw );
					   resp.append( "Password:\n\n" + decPw + "\n" );
				   }
				   catch ( Exception ex ) {
					   resp.append( ex.toString() );
				   }
			   }
		   }
		   else if ( "test".equals( action )) {
			   resp.append( "Test Action\n" );
			   resp.append( "\nContext Path: " + t.getHttpContext().getPath() );
			   resp.append( "\nRequest Method: " + t.getRequestMethod());
			   resp.append( "\nRequest Headers:\n" );
			   resp.append( extractMapFromQuery( t.getRequestURI().getQuery() ));
		   }
		   else
			   resp.append( "Unknown action specified" );
       }
       catch ( UnsupportedEncodingException ex2 ) {
    	   respCode = 406;
    	   resp.append( ex2.getMessage() + "\n" );
       }
       catch ( Exception ex ) {
    	   logger.error( "Exception processing http request - " + ex.getMessage(), ex );
    	   respCode = 500;
    	   resp.append( ex.getMessage() );
       }
       finally {
	       
	       t.sendResponseHeaders(respCode, resp.length());
	       OutputStream os = t.getResponseBody();
	       os.write(resp.toString().getBytes());
	       os.close();
	
	       if ( shutdown )
	    	   ((IMdrProcessor) processor).shutdown();
       }
	}
	
	int processPostCI( InputStream is, StringBuilder resp ) throws IOException, InvalidDataException {
		
		int respCode = 200;   // Assume all will be OK
		
		Collection<Map<String,String>> ciBatch = new ArrayList<Map<String,String>>();
		Map<String,String> ciMap = null;
		int ciCnt = 0;

		try { 
			Document doc = new SAXBuilder().build( is );
	    	Element root = doc.getRootElement();
	    	
	    	if ( !("ConnectorData".equals( root.getName() )) )
	    		throw new InvalidDataException( "XML missing root tag <ConnectorData>" );
	    	
	    	for ( Element tag : root.getChildren() ) {
	    		ciMap = extractMapFromXml( tag );
	    		ciMap.put( "entitytype", "Item" );
	    		String tagName = tag.getName();
	    		
				UUID alertGuid = UUID.randomUUID();
				ciMap.put( "ciGUID" , UUID.randomUUID().toString() );
				
				if ( ciMap.get( "casource" ) == null )
					ciMap.put( "casource", "postCI" );
				
				preProcessCI( tagName, ciMap );
				
				++ciCnt;
				processor.enhanceCI( ciMap );
				
				if ( logger.isTraceEnabled() )
					logger.trace( "Map to publish: " + ciMap );
				else if ( logger.isDebugEnabled() )
					logger.debug( "Publishing CI " + ciMap.get( "MdrElementID " ));
					
				// Validate that MdrElementID is present
				//TODO make a toggle for this with a query param
				if ( ciMap.get( "MdrElementID" ) == null )
					throw new InvalidDataException( "Missing MdrElementID on CI " + ciCnt );
				
				ciBatch.add( ciMap );
	    	}
	    	
	    	processor.postCIBatch( ciBatch );
	    	resp.append( "Published " + ciCnt + " CIs" );
	    	
		}
		catch ( JDOMException ex ) {
			respCode = 400;
			resp.append( "Error in XML " + ex.getMessage() );
		}
		catch ( InvalidDataException ex ) {
			respCode = 400;
			logger.error( "InvalidDataException", ex );
			resp.append( ex.getMessage() );
		}

		if ( respCode != 200 )
			logger.error( "postCI: " + resp.toString() );
		
		return respCode;
	}
	
	void preProcessCI( String tagName, Map<String,String> ciMap ) {
		
		// Map className to ClassName if ClassName not pr
		String className = ciMap.get( "ClassName" );
		if ( className == null ) {
			className = ciMap.get( "className" );
			if ( className != null ) 
				ciMap.put( "ClassName", className );
		}
		
		// Deal with UC "Event" types
		if ( tagName != null ) {
			if ( tagName.equalsIgnoreCase( "Event" ) ) {
				String eventType = ciMap.get( "eventType" );
				if ( eventType == null ) {
					logger.warn( "eventType missing for <Event> - processing as <CI>" );
					tagName = "CI";
				}
				else if ( eventType.equalsIgnoreCase( "addRelationship" )) { 
						// Only valid className for this type
						ciMap.put( "ClassName", "BinaryRelationship" );
				}
			}
			else if ( tagName.equalsIgnoreCase( "Relationship" )) {
				ciMap.put( "ClassName", "BinaryRelationship" );
				ciMap.put( "className", "BinaryRelationship" );
			}
			else if ( tagName.equalsIgnoreCase( "Service" )) {
				ciMap.put( "ClassName", "Service" );
				ciMap.put( "className", "Service" );
			}
		}
		
	}
	
	void dumpJson( String contentType, InputStream is ) {
		String payloadBody = null;
		
		try {
			if ( "application/xml".equals( contentType ) ) {
				Document doc = new SAXBuilder().build( is );
			    payloadBody = doc.toString();
			}
			else if ( "application/json".equals( contentType )) {
				ObjectMapper mapper = new ObjectMapper();
				ObjectWriter ow = mapper.writer().withDefaultPrettyPrinter();
				JsonNode payload = mapper.readTree( is );
				payloadBody = ow.writeValueAsString( payload );
			}
			else {
			   logger.warn( "/dump called with no payload body" );
			   return;
			}
			
			dumplog.info( contentType + " received: " + payloadBody );
		}
		catch ( Exception ex ) {
			logger.error( "Error processing dump " + ex.getMessage());
			if ( payloadBody != null )
				logger.error( "Payload: " + payloadBody );
		}
	}
	
	void checkForward( Map<String,String> alertMap ) {
	
		
	}
	
	Map<String,String> extractMapFromQuery( String query ) throws UnsupportedEncodingException {
		Map<String,String> result = new HashMap<String,String>();
		
		try {
			if ( query != null ) {
				int eqPos;
				String name, value, param;
				for ( String encparam : query.split("&") ) {
					param = URLDecoder.decode( encparam, "UTF-8" );
					eqPos = param.indexOf( "=" );
					// 2025-02-03 - Fix bad parameter or encoding problem
					if ( eqPos == -1 )
						throw new MalformedURLException( "URL - bad parameter - " + param );
					
					if ( eqPos != 0) {
						name = param.substring( 0, eqPos );
						value = param.substring( eqPos + 1 );
						result.put( name, value );
					}
					else
						result.put( param, "" );
				}
			}
		}
		catch ( Exception ex ) {
			logger.error( "Error parsing Query String", ex);
		}
		
		return result;
	}
	
	Map<String,String> extractMapFromXml( Element root ) {
		Map<String,String> map = new HashMap<String,String>();
		
		for ( Element elem : root.getChildren( "property" ))
			map.put( elem.getAttributeValue( "tag" ), elem.getAttributeValue( "value" ));

		return map;
	}
}
