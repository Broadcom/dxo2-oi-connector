package com.broadcom.aiops.field.oiconn;

import java.util.*;
import java.util.concurrent.*;

import org.apache.logging.log4j.core.config.Configurator;
import org.slf4j.*;

import com.fasterxml.jackson.databind.JsonNode;

import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.oiconn.config.*;
import com.broadcom.aiops.field.oiconn.connect.TASConnection;
import com.broadcom.aiops.field.oiconn.data.*;
import com.broadcom.aiops.field.oiconn.rest.*;
import com.broadcom.aiops.field.oiconn.file.*;
import com.broadcom.aiops.field.oiconn.normalize.*;

/**
 * @author Jeff Morris
 * @copyright 2025, Broadcom Inc.   All rights reserved.
 */

/*----------------------------------------------------------------------------
 * Revision History
 * 
 * 15 JUN 2025 - Rev 1.3 - Converted from OIAccelerator
 * 26 JUN 2025 - Rev 1.3.1 - Add support for log file parsing and alarm simulation
 * 08 AUG 2025 - Rev 1.3.2 - Add support for parsing F5 config files
 * 01 SEP 2025 - Rev 1.4 - Add custom AvevePIConsumer
 * 15 SEP 2025           - Add custom SpectrumConsumer to support EventModel polling
 * 20 SEP 2025           - Metric polling & merge in AriaOps
 * 19 NOV 2025 - Rev 1.4.1 - Add ValueMap support for Normalizer
 * 20 NOV 2025 - Rev 1.4.2 - Updates to ariaOps integration
 * 12 DEC 2025 - Rev 1.4.3 - Fix bug in JsonObject with getting arrays
 * 15 DEC 2025             - Address inventory posting for Aveva PI 
 * 10 JAN 2026 - Rev 1.4.4 - Fixes to AriaOps Integration
 * 14 JAN 2026 - Rev 1.5 - Add support for nested queries
 *                       - Add DataCenters & Clusters to AriaOps
 *-----------------------------------------------------------------------------
 */

public class OIIntegrator {

	private static final OIIntegrator instance = new OIIntegrator();
	private static Logger logger = LoggerFactory.getLogger( OIIntegrator.class );
	
	MasterConfig connConfig;
	
	//List<RESTConsumer> restConsumers;
	private List<Thread> consumerThreads = new ArrayList<Thread>();
	private BlockingQueue<PolledPayload> normalizeQ = new LinkedBlockingQueue<PolledPayload>(1000);
	private BlockingQueue<JsonNode> filePayloadQ = new LinkedBlockingQueue<JsonNode>(1000);
	private BlockingQueue<TASQPayload> processQ = new LinkedBlockingQueue<TASQPayload>(1000);
	private BlockingQueue<TASDocument> tasIngestQ = new LinkedBlockingQueue<TASDocument>(50);   // These are large bundles
	
	private boolean postOk;
	private TASConnection tasconn = null;
	
	private OIIntegrator() {
	}

	public boolean initialize( String[] args ) {
		boolean retval = false;
		
		String fileName = "connector-config.yml";
		if ( args.length > 0 )
			fileName = args[0];
		
		logger.info( "Initializing from " + fileName );		
		
		connConfig = new MasterConfig( fileName );
		
		try {
			connConfig.loadConfig();
			OIConfig oiConfig = connConfig.getOIConfig();
			postOk = oiConfig.isPostok();
			OIUtils.setPostOk( postOk );
			logger.info( "postok = " + postOk );
			
			retval = true;
			
			if ( postOk ) {
				logger.info( "Checking TAS connection to " + oiConfig.getTasEndpoint() );
				tasconn = new TASConnection( oiConfig.getTasEndpoint() );
				tasconn.setToken( oiConfig.getTasToken() );
				if ( !tasconn.testConnect() ) {
					logger.error( "Unable to establish connection to OI - skipping ingestion temporarily" );
					retval = false;
				}
			}
		}
		catch ( InvalidConfigurationException ex ) {
			logger.error( "Error loading/parsing config " + ex.getMessage(), ex );
		}
		
		return retval;
	}
	
	public void run() {
		logger.info( "Initializing processor threads" );
		
		// Normalizer
		OINormalizer normalizer = new OINormalizer( normalizeQ, processQ ); 
		Thread normThread = new Thread( normalizer, "OINormalizer" );
		normThread.start();
		
		// Inventory Processor
		NormalizedInventoryProcessor invProcessor = new NormalizedInventoryProcessor( processQ, tasIngestQ );
		Thread invProcThread = new Thread( invProcessor, "NormalizedInventoryProcessor" );
		invProcThread.start();
		
		// TAS Ingest Queue
		OITASIngestor ingestor = new OITASIngestor( tasIngestQ, connConfig.getOIConfig(), connConfig.getTasTtlDays() );
		Thread ingestThread = new Thread( ingestor, "TAS Ingestor" );
		ingestThread.start();
		
		
		logger.info( "Initializing Consumers" );
		
		for ( ConsumerConfig cfg : connConfig.getActiveConsumers() ) {
			AConsumer consumer = null;
			if ( cfg.getType().equalsIgnoreCase( "rest" )) {
				logger.info( "Creating consumer " + cfg.getId() );
				String customPoller = cfg.getSetting( "custompoll" );
				if ( "aveva".equals( customPoller ))
				    consumer = new AvevaPIConsumer( cfg, normalizeQ );
				else if ( "Spectrum".equalsIgnoreCase( customPoller ))
					consumer = new SpectrumConsumer( cfg, normalizeQ );
				else if ( "ariaops".equalsIgnoreCase( customPoller ))
					consumer = new AriaOpsConsumer( cfg, normalizeQ );
				else
					consumer = new RESTConsumer( cfg, normalizeQ );
			}
			else if ( cfg.getType().equalsIgnoreCase( "file" )) {
				logger.info( "Creating file consumer " + cfg.getId() );
				String inputFormat = cfg.getSetting( "informat" );
				if ( inputFormat != null && "f5config".equals( inputFormat ))
					consumer = new F5ConfigFileConsumer( cfg, normalizeQ );
				else if ( inputFormat != null && "csv".equals( inputFormat ))
					consumer = new CSVFileConsumer( cfg, normalizeQ );
				else
					consumer = new FilePayloadConsumer( cfg, filePayloadQ );
			}
			
			if ( consumer != null ) {
				Thread t = new Thread( consumer, "Consumer " + cfg.getId() );
				consumer.setThread( t );
				consumerThreads.add( t );
			}
		}
		
		// Start all Consumer threads
		for ( Thread t : consumerThreads ) {
			logger.info( "Starting thread " + t.getName() );
			t.start();
		}
		
		
		// Now wait for all threads to complete
        for (Thread t : consumerThreads) {
            try {
                t.join(); 
                logger.info( "Thread " + t.getName() + " completed" );
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt(); // Restore interrupted status
            }
        }
        
        // Testing - give a little time to finish
        try {
        	Thread.sleep( 10000 );
        }
        catch ( InterruptedException ex ) {}
        
        normThread.interrupt();
        ingestThread.interrupt();

        logger.info( "Consumer threads completed - wait for normalizer and ingestor to complete processing" );
    	while ( !normalizeQ.isEmpty() || !tasIngestQ.isEmpty() ) {
    		try { 
        		Thread.sleep( 2000 );
    		}
    		catch ( InterruptedException ex ) {}
    	}
        logger.info( "Normalizer and Ingestor queues empty" );
        
        try {
        	Thread.sleep( 5000 );  // Wait to finish cleanup
        	normThread.join();
        	ingestThread.join();
        }
        catch (InterruptedException ex ) {}
        
        logger.info( "All threads completed - Shuttong down" );
	}
	
	public static OIIntegrator getInstance() {
		return instance;
	}

	public MasterConfig getConfig() {
		return connConfig;
	}

	public TASConnection getTASConn() {
		return tasconn;
	}
	
	public BlockingQueue<TASDocument> getTASIngestQ() {
		return tasIngestQ;
	}

	/**
	 * Returns the build version taken from the jar manifest's
	 * Implementation-Version (stamped by maven-jar-plugin), so it cannot drift
	 * from the POM the way a hardcoded literal did.  Returns "dev" when running
	 * from loose classes (an IDE or an exploded classpath), where no manifest
	 * is present.
	 */
	public static String getVersion() {
		String version = OIIntegrator.class.getPackage().getImplementationVersion();
		return ( version != null ) ? version : "dev";
	}

	public static void main(String[] args) {
		OIIntegrator oiInteg = OIIntegrator.getInstance();

		// Initialize log4j
		Configurator.initialize( null, "./config/log4j2.xml" );

		// Initialize OI Connector
		logger.info( "Starting OI Integrator Version " + getVersion() );
		if ( !oiInteg.initialize( args )) {
			logger.error( "Error initializing connector" );
			System.exit(-1);
		}

		oiInteg.run();
		
		logger.info( "OI Connector shutdown" );
	}

}
