package com.ca.field.connector.command;

import org.apache.log4j.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.net.*;

import com.sun.net.httpserver.*;

import org.jdom2.*;
import org.jdom2.input.*;

import com.fasterxml.jackson.databind.*;

import com.ca.field.connector.*;
import com.broadcom.aiops.field.utils.*;

public class CommandHttpHandler implements HttpHandler {

	ICIProcessor processor;
	ConnectorInstance conn;
	PayloadProcessor payloadProc = new PayloadProcessor();
	ScriptRunner scriptRunner = new ScriptRunner( 10 );
	
	public CommandHttpHandler( ICIProcessor _proc, ConnectorInstance _conn ) {
		processor = _proc;
		conn = _conn;
		
		new Thread( payloadProc, "CommandPayloadProcessor" ).start();
		new Thread( scriptRunner, "ScriptRunner" ).start();
	}
	
	/*
	public ConnAccelHttpHandler( IMdrProcessor _proc, String _action ) {
		processor = _proc;
		action = _action;
	}
	*/
	
	Logger logger = Logger.getLogger( getClass() );
	
	@Override
	public void handle(HttpExchange t) throws IOException {
       InputStream is = t.getRequestBody();
	   Headers h = t.getRequestHeaders();
	   String contentType = h.getFirst( "Content-Type" );
       StringBuilder resp = new StringBuilder();

       int respCode = 200;
       
       String action = t.getHttpContext().getPath().substring(1);
       
       logger.debug( "Processing http action: " + action );
       
       logger.trace( "ContentType: " + contentType );
       logger.trace( "Action: " + action );

	   Map<String,String> payloadMap = null;
       
       if ( contentType == null || !contentType.startsWith( "application/json" )) {
    	   respCode = 400;
    	   resp.append( "Only JSON payloads are supported" );
       }
       else {
   		   ObjectMapper mapper = new ObjectMapper();
		   
		   logger.trace( "Process JSON" );
		   
		   JsonNode payload = null;
		   
		   try {
			   payload = mapper.readTree( is );
		   
    		   logger.trace( "Json received: " + payload.toString() );

    		   //payloadMap = Utils.convertJsonToMap( payload );

    		   respCode = processRequest( payload, resp );
		   }
		   catch ( Exception ex ) {
			   respCode = 400;
			   logger.error( ex.getMessage() );
			   resp.append( ex.getMessage() );
		   }
		      
       }
       
       t.sendResponseHeaders(respCode, resp.length());
       OutputStream os = t.getResponseBody();
       os.write(resp.toString().getBytes());
       os.close();

	}

	int processRequest( JsonNode payload, StringBuilder resp ) {
		int respCode = 200;
		
		//TODO Add basic validation - for now simply submit to the queue
		respCode = scriptRunner.submit( payload, resp );
		if ( respCode == 200 ) {
			logger.debug( "Script Request submitted" + payload.toString() );
			resp.append( "Script Request submitted" );
		}
		else {
			logger.warn( "Unable to process request: " + resp.toString() );
		}
			
		return respCode;
	}
	
	class PayloadProcessor implements Runnable {
		
		BlockingQueue<JsonNode> payloads = new LinkedBlockingQueue<JsonNode>(100);

		public void run() {
			while (true) {
				try {
					logger.trace( "Checking for requests, size of queue = " + queueSize() );
					JsonNode node = payloads.take();
					logger.trace( "Processing request from queue" );
					process( node );
				}
				catch (InterruptedException ex ) {
					logger.warn( "Thread interrupted");
					Thread.currentThread().interrupt();
				}
			}
		}
		
		public boolean addToQueue( JsonNode payload ) {
			return payloads.offer( payload );
		}
		
		int queueSize() {
			return payloads.size();
		}
		
		private void process( JsonNode payload ) {
			
			
		}
		
	}
	
}
