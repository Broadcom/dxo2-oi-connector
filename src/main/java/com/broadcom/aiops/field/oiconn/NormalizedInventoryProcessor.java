package com.broadcom.aiops.field.oiconn;

import java.util.*;
import java.util.concurrent.*;

import org.apache.logging.log4j.ThreadContext;
import org.slf4j.*;
import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.data.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.connect.*;

public class NormalizedInventoryProcessor implements Runnable {
	public static Logger logger = LoggerFactory.getLogger(NormalizedInventoryProcessor.class);

	private BlockingQueue<TASQPayload> processQ;
	private BlockingQueue<TASDocument> tasQ;
	
	TASConnection tasconn = null;
	double ttlDays;

	public NormalizedInventoryProcessor( BlockingQueue<TASQPayload> inQ, BlockingQueue<TASDocument> outQ ) {
		processQ = inQ;
		tasQ = outQ;
	}
	
	public void run() {
		boolean isRunning = true;
		
		logger.info( "Starting NormalizedInventoryProcessor" );
		
		/*
		payloadLogger = LoggerFactory.getLogger( "payload.tasingestor" );
		ThreadContext.put( "payloadLogger", "tasingestor" );
		payloadLogger.info( "{ \"message\" : \"Started TAS Ingestor\" }" );
		*/
		
		int batchSize = 500;
		int waitCnt = 0;
		List<TASVertex> vertexBatch = new ArrayList<TASVertex>();
		while ( isRunning || !processQ.isEmpty() ) {
			try {
				TASQPayload qPayload = processQ.poll( 60, TimeUnit.SECONDS );
				
				if ( qPayload == null ) { 
					if ( ++waitCnt == 10 ) {
						logger.info( "Waiting for data" );
						waitCnt = 0;
					}
					else
						logger.debug( "Waiting for data" );
				}
				else {
					logger.trace( "Normalized payload received - size of queue = " + processQ.size() );
					TASVertex vertex = process( qPayload );
					if ( vertex == null )
						continue;
					
					while ( qPayload != null && vertexBatch.size() < batchSize ) {
						if ( vertex != null ) 
							vertexBatch.add( vertex );
						
						qPayload = processQ.poll( 2, TimeUnit.SECONDS );
						if ( qPayload != null )
							vertex = process( qPayload );
					}
					
					logger.trace( "Remaining on process queue: " + processQ.size() );
					
					isRunning = publishBatch( vertexBatch );   // Only false if interrupted
					vertexBatch = new ArrayList<TASVertex>();  // Reset batch data
				}
			}
			catch ( InterruptedException ex ) {
				Thread.currentThread().interrupt();
				logger.info( "Thread interrupted - stopping" );
				isRunning = false;
			}
		} // while isRunning
	}

	
	private TASVertex process( TASQPayload qPayload ) {
		TASVertex vertex = null;
		WritableJsonObject payload = qPayload.getPayload();
		
		try {
			// Pre-process for product in vertex
			JsonNode tasProduct = payload.getNode().get( "tasproduct" );
			boolean productInKey = true;
			if ( tasProduct != null ) {
				logger.trace( "Removing tasproduct" );
				payload.getNode().remove( "tasproduct" );
			}
			else
				productInKey = false;
			
			// Support overrridable layer, remove attr before posting
			JsonNode layerNode = payload.getNode().get( "oilayer" );
			String layer;
			if ( layerNode != null ) {
				layer = layerNode.asText();
				payload.getNode().remove( "oilayer" );
			}
			else
				layer = "CUSTOM";
			
			vertex = new TASVertex( payload, productInKey, layer );
			
			TASInvRepo tasRepo = qPayload.getTASRepo();
			tasRepo.addToRepo( vertex, qPayload.getItem() );
		}
		catch ( InvalidDataException ex ) {
			logger.warn( "Error creating TAS vertex for " + payload.get( "name" ) + ": " + ex.getMessage() );
			logger.trace( "", ex );
		}
		
		return vertex;
	}

	private boolean publishBatch( List<TASVertex> vertices ) {
		boolean retval = true;
		
		TASDocument doc = new TASDocument();
		for ( TASVertex vertex : vertices ) 
			doc.addVertex( vertex );
		
		try {
			while ( !tasQ.offer( doc, 10, TimeUnit.SECONDS ) ) {
				logger.warn( "Waiting for TAS ingestion queue" );
			}
			logger.debug( "Added batch to TAS Ingestion quue of size " + vertices.size() );
		}
		catch ( InterruptedException ex ) {
			retval = false;
		}

		return retval;
	}
	
	/*
	private void publishBatch( List<TASVertex> vertices ) {
		TASDocument doc = new TASDocument( ttlDays );
		
		logger.info( "Publishing batch of size " + vertices.size() );
		
		for ( TASVertex v : vertices )
			doc.addVertex( v );
		String tasGraph = doc.getDoc().toPrettyString();
		payloadLogger.info( tasGraph );
		
		if ( postOk && getTasConnection() != null ) {
			boolean success = tasconn.callAPI( "/tas/graph/store", tasGraph, false );
			if ( !success )
				logger.error( "TAS post failed, status = " + tasconn.getResponse() );
			else
				logger.info( "Publish to OI complete" );
		}
		else 
			logger.info( "Posting to OI not enabled" );
		
	}
	
	TASConnection getTasConnection() {
		if ( tasconn != null)
			return tasconn;
		
		logger.info( "Checking TAS connection to " + oiConfig.getTasEndpoint() );
		tasconn = new TASConnection( oiConfig.getTasEndpoint() );
		tasconn.setToken( oiConfig.getTasToken() );
		if ( !tasconn.testConnect() ) {
			logger.error( "Unable to establish connection to OI - skipping ingestion temporarily" );
		}
		
		return tasconn;
	}
	*/
}
 
