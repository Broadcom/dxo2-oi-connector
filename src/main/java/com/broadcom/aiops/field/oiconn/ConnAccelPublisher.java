package com.broadcom.aiops.field.oiconn;

import java.util.*;
import java.util.concurrent.*;

import org.slf4j.*;
import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.oiconn.rest.*;

public class ConnAccelPublisher implements Runnable {
	static Logger logger = LoggerFactory.getLogger(ConnAccelPublisher.class);

	BlockingQueue<JsonNode> inQ;
	String connAccelEndpoint;
	ObjectMapper mapper = new ObjectMapper();
	String evtSource = null;
	boolean postOk;
	
	RESTConnection conn = null;
	
	public ConnAccelPublisher( String endpoint, String source, BlockingQueue<JsonNode> _inQ, boolean _postOk ) {
		connAccelEndpoint = endpoint;
		evtSource = source;
		inQ = _inQ;
		postOk = _postOk;
	}

	public boolean initialize() {
		boolean retval = false;
		
		if ( connAccelEndpoint != null && evtSource != null ) {
			try {
				if ( postOk ) {
					logger.debug( "Testing connection to connaccel at " + connAccelEndpoint );
					conn = new RESTConnection( connAccelEndpoint );
					conn.setTestUri( "/health" );
					retval = conn.testConnect();
				}
			}
			catch ( Exception ex ) {
				logger.error( "Unable to initialize ConnectorAccelerator endpoint " + ex.getMessage() );
				logger.debug( "Exception stack trace", ex );
			}
		}
		else
			logger.error( "Missing property connaccel.endpoint or connaccel.evtsource" );
		
		return retval;
	}
	
	public void run() {
		
		boolean isRunning = true;
		while ( isRunning || !inQ.isEmpty() ) {
			String inputStr = null;
			JsonNode payload = null;
			try {
				/*
				inputStr = inQ.poll( 60, TimeUnit.SECONDS );
				if ( inputStr != null )
					payload = mapper.readTree( inputStr );
				else
					logger.info( "Waiting for data" );
				*/
				payload = inQ.poll( 60, TimeUnit.SECONDS );
				if ( payload == null )
					logger.info( "Waiting for Data ");
			}
			catch ( InterruptedException ex ) {
				//Thread.currentThread().interrupt();
				isRunning = false;
				logger.debug( "Interrupt received - draining queue and terminating" );
			}
			catch ( Exception ex2 ) {
				/*
				if ( inputStr != null )
					logger.error( "Unable to parse input: " + inputStr );
				else
				*/
					logger.error( "Caught exception " + ex2.getMessage() );
			}
			
			if ( payload != null ) {
				
				if ( postOk ) {
					if ( conn == null )
						logger.debug( "conn is null" );
					
					boolean success = false;
					try {
						success = conn.callAPI( "/postAlert?evtsource=" + evtSource, payload.toString() );
						if ( success ) {
							logger.info( "Alert posted to ConnectorAccelerator" );
						}
						else {
							logger.error( "Unable to post alert to ConnectorAccelerator: " + conn.getResponse() );
						}
					}
					catch ( Exception ex ) {
						logger.error( "Error posting payload to Connector Accelerator " + ex.getMessage() );
					}
				
				}
				
				logger.debug( "Payload: " + payload.toString() );
			}
			
		}
		
	}
	
}

