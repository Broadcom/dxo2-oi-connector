package com.broadcom.aiops.field.oiconn;

import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

import org.apache.logging.log4j.ThreadContext;
import org.slf4j.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.connect.TASConnection;
import com.broadcom.aiops.field.oiconn.data.*;

public class OITASIngestor implements Runnable {
	static Logger logger = LoggerFactory.getLogger(OITASIngestor.class);

	private BlockingQueue<TASDocument> tasQ;
	double ttlDays;
	OIConfig oiConfig;
	
	TASConnection tasconn = null;
	private Logger payloadLogger;
	private boolean postOk;
	

	public OITASIngestor( BlockingQueue<TASDocument> inQ, OIConfig config, double _ttlDays) {
		tasQ = inQ;
		oiConfig = config;
		ttlDays = _ttlDays;
		postOk = oiConfig.isPostok();
	}
	
	public void run() {
		boolean isRunning = true;
		
		logger.info( "Starting TAS Ingestor" );
		
		payloadLogger = LoggerFactory.getLogger( "tasingestor" );
		payloadLogger.info( "Started TAS Ingestor logger" );
		
		int waitCnt = 0;
		while ( isRunning || !tasQ.isEmpty() ) {
			try {
				TASDocument doc = tasQ.poll( 60, TimeUnit.SECONDS );
				
				if ( doc == null ) { 
					if ( ++waitCnt == 10 ) {
						logger.info( "Waiting for data" );
						waitCnt = 0;
					}
					else
						logger.debug( "Waiting for data" );
				}
				else {
					publishBatch( doc );
					doc = null;
				}
			}
			catch ( InterruptedException ex ) {
				Thread.currentThread().interrupt();
				logger.info( "Thread interrupted - stopping" );
				isRunning = false;
			}
		} // while isRunning
		
	}
	
	private void publishBatch( TASDocument doc ) {
		doc.setTtl( ttlDays );
		
		logger.info( "Publishing batch containing " + doc.getVertexCnt() + " vertices and " + doc.getEdgeCnt() + " edges" );
		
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
	
}
 
