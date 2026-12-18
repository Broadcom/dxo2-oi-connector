package com.ca.field.connector;

import java.util.*;
import java.util.concurrent.*;

import org.apache.log4j.*;

import com.broadcom.aiops.field.utils.Utils;
import com.fasterxml.jackson.databind.*;


public class KafkaProcessor implements Runnable {

	static Logger logger = Logger.getLogger( KafkaProcessor.class );

	ObjectMapper mapper = new ObjectMapper();

	Properties props;
	BlockingQueue<String> inQ;
	ICIProcessor mdrProc;
	String evtSource;
	
	public KafkaProcessor( ICIProcessor _mdrProc, String _evtSource, Properties _props, BlockingQueue<String> _inQ ) {
		props = _props;
		inQ = _inQ;
		evtSource = _evtSource;
		mdrProc = _mdrProc;
	}
	
	@Override
	public void run() {
		
		while ( true ) {
			String inputStr = null;
			JsonNode payload = null;
			try {
				inputStr = inQ.poll( 60, TimeUnit.SECONDS );
				if ( inputStr != null )
					payload = mapper.readTree( inputStr );
				else
					logger.info( "Waiting for data" );
			}
			catch ( InterruptedException ex ) {
				Thread.currentThread().interrupt();
			}
			catch ( Exception ex2 ) {
				if ( inputStr != null )
					logger.error( "Unable to parse input: " + inputStr );
				else
					logger.error( "Caught exception " + ex2.getMessage() );
			}
			
			if ( payload != null ) {
    		   try {
	    		   logger.debug( "Json received: " + inputStr );
	    		   
	    		   Map<String,String> alertMap = Utils.convertJsonToMap( payload );
	    		   alertMap.put( "isJson", "true" );

		    	   UUID alertGuid = UUID.randomUUID();
		    	   alertMap.put( "alertGUID" , alertGuid.toString() );
		    	   
		    	   mdrProc.postAlert( alertMap, false, false, evtSource );
		    	   logger.info( "Posted alert " + alertGuid + " for Kafka source " + evtSource );
    		   }
    		   catch ( Exception ex ) {
    			   logger.error( "Error processing alert " + ex.getMessage(), ex );
    			   logger.error( "Data received: " + inputStr );
    		   }
			}
			
		}
	}

}
