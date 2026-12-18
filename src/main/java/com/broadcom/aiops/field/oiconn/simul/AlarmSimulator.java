package com.broadcom.aiops.field.oiconn.simul;

import java.util.*;
import java.io.*;
import java.util.concurrent.*;

import org.apache.logging.log4j.core.config.Configurator;
import org.slf4j.*;

import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.databind.*;

import com.broadcom.aiops.field.utils.Utils;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.data.PolledPayload;
import com.broadcom.aiops.field.oiconn.file.FilePayloadConsumer;
import com.broadcom.aiops.field.oiconn.*;

public class AlarmSimulator {
	static Logger logger = LoggerFactory.getLogger(AlarmSimulator.class);

	JsonObject settings;
	BlockingQueue<JsonNode> processQ = new LinkedBlockingQueue<>( 500 );
	String caEndpoint;
	String evtSource;
	boolean postOk, prettyOut;
	String configFileName = "alarmsim.yml";
	String inputFileName, outputFileName;
	
	public AlarmSimulator( String[] args ) {
		if ( args.length > 0 )
			configFileName = args[0]; 
	}

	public void initialize() throws Exception {
		JsonNode configRoot = ConfigUtils.loadAndParseYaml( configFileName );
		settings = new JsonObject( (ObjectNode) configRoot.get( "settings" ));

		inputFileName = settings.get( "inputfile", true );
		outputFileName = settings.get( "outputfile" );
		
		caEndpoint = settings.get( "connaccel_endpoint" );
		evtSource = settings.get( "event_source" );
		postOk = Utils.parseBoolean( settings.get( "postok"), false );
		
	}
	
	public void run() {

		// Initialize ConnAccelPublisher
		ConnAccelPublisher connAccel = new ConnAccelPublisher( caEndpoint, evtSource, processQ, postOk );
		connAccel.initialize();
		
		Thread publisher = new Thread( connAccel, "ConnAccel Publisher" );
		publisher.start();
	
		// Initialize File Consumer
		try { 
			FilePayloadConsumer consumer = new FilePayloadConsumer( settings, processQ );
		
			// Run the consumer in this thread and then terminate when done
			consumer.run();

			while ( postOk && !processQ.isEmpty()) {
				logger.debug( "Waiting for publisher to empty queue" );
				Thread.sleep( 1000 );
			}
		}
		catch ( FileNotFoundException ex ) {
			logger.error( "Input file " + inputFileName + " not found" );
		}
		catch ( InterruptedException ex ) {}
		
		publisher.interrupt();
		try {
			publisher.join();
		}
		catch (InterruptedException ex ) {}
		
		logger.info( "Stopping Simulator" );
		
	}
	
	
	public static void main(String[] args) {
		AlarmSimulator sim = new AlarmSimulator( args );
		
		// Initialize log4j
		Configurator.initialize( null, "./config/als-log4j.xml" );

		// Initialize OI Connector
		logger.info( "OI Connector Alarm Simulator" );
		try {
			sim.initialize();
		}
		catch ( Exception ex ) {
			logger.error( "Error initializing simulator: " + ex.getMessage(), ex );
			System.exit(-1);
		}

		sim.run();
		
		logger.info( "Alarm Simulator shutdown" );

	}
}
 
