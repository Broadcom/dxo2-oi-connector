package com.ca.field.connector;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.*;
import java.util.*;
import java.util.regex.*;
import java.util.concurrent.*;
import java.io.*;
import javax.net.ssl.*;

import commonj.sdo.*;
import org.apache.log4j.*;
import org.jdom2.Element;

import com.broadcom.aiops.dxoi.connect.*;
import com.broadcom.aiops.field.kafkaconsumer.*;
import com.ca.field.connector.*;
import com.ca.field.connector.command.*;
import com.ca.field.connector.config.*;
import com.ca.field.connector.data.*;
import com.ca.field.connector.http.*;
import com.ca.field.connector.normalize.Normalizer;
import com.ca.field.connector.snmp.*;
import com.ca.field.connector.smtp.*;
import com.ca.integration.eif.*;
import com.broadcom.aiops.field.utils.BooleanRef;

import com.ca.usm.ucf.utils.*;
import com.ca.ucf.api.*;
import com.sun.net.httpserver.*;


public class BaseMdrProcessor extends Thread implements IMdrProcessor, ICIProcessor {

	protected ConnectorInstance conn;
	protected IMdrDataSource dataSource;
	
	protected boolean isInitialized = false;
	protected boolean listenOnly = false;
	private boolean shutdown = false;
	private HttpServer httpServer;
	private RESTConnection localHttpClient = null;
	private EIFListener eifListener = null;
	private SNMPListener snmpListener = null;
	private SMTPListener smtpListener = null;
	private boolean useSSL = false, keypwEncrypt = false;
	private String keystore = null, keypw = null;
	private int httpPort = -1;
	
	protected Logger logger = Logger.getLogger(getClass());
		
	protected Map<String,Map<String,String>> ciCache = new HashMap<String,Map<String,String>>();
	protected Map<String,Map<String,String>> alertCache = new HashMap<String,Map<String,String>>();
	protected Map<String,Map<String,String>> updatedCIs = new HashMap<String,Map<String,String>>();
	//JJM 2026-01-25 - Add map from alarm_unique_id to alert cache key to be used for southbound clear
	protected Map<String,String> alertIdCacheMap = new HashMap<String,String>();
	protected List<String> ciChgList = new ArrayList<String>();
	protected List<Thread> kafkaConsumers = new ArrayList<Thread>();
	protected List<Thread> kafkaProcessors = new ArrayList<Thread>();
	protected Object alertCacheLock, ciCacheLock;
	protected boolean gotAlerts = false;	// This is set to true upon the first call to getAllAlerts();
	protected boolean connUseAlertKey = false;

	protected final String[] alarmAttrs = { "ca_hostname", "alarm_unique_id", "alarmType", "alarmURL", "alertGUID", "alertKey", "alertName", "ci_unique_id", "external_ids",
			                          "host", "hostname", "message", "messageDetails", "product", "name", "product", "severity", "startTime", "status", "summary", 
			                          "timestamp", "custom_1", "custom_2", "custom_3", "custom_4", "custom_5", "custom_6",
			                          "custom_7", "custom_8", "custom_9", "custom_10", "NumOccur" }; 
	protected final String[] alarmOnlyAttrs = { "ca_hostname", "alarm_unique_id", "alarmType", "alarmURL", "alertGUID", "alertKey", "alertname", "message", "messageDetails", "severity", "startTime", "status", 
			                              "summary", "timestamp", "custom_1", "custom_2", "custom_3", "custom_4", "custom_5", "custom_6", "custom_7",
			                              "custom_8", "custom_9", "custom_10", "NumOccur" };
	protected final String[] baseCIAttrs = { "name", "ci_unique_id", "type", "host", "hostname", "configuration_item_type", "product", "display_name", "ca_hostname" };
	
	long nextCICheck = -1, nextAlertCheck = -1;
	
	public BaseMdrProcessor( ConnectorInstance _conn ) {
		conn = _conn;
		alertCacheLock = new Object();
		ciCacheLock = new Object();
		
		if ( conn.getConfig().get( "usealertkey" ) != null )
			connUseAlertKey = ConnUtils.parseBoolean( conn.getConfig().get( "usealertkey" ), false );
		
		logger.debug( "Use alert key = " + connUseAlertKey );
	}
	
	public boolean initialize() {
		logger.info( "Initializing " + getClass().getName() + " for " + conn.getName());
		
		if ( conn.getType() == ConnectorType.BASE ) {
			listenOnly = true;
			isInitialized = true;
		}
		else
			try { 
				dataSource = initDataSource( conn.getConfig() );
				if ( dataSource != null ) {
					isInitialized = true;
					logger.info( "...Initialized" );
				}
				else
					logger.error( "DataSource not Initialized" );
			}
			catch ( InvalidConfigurationException ex ) {
				logger.error( ex.getMessage() );
			}

		if ( isInitialized )
			isInitialized = initListeners();
		
		return isInitialized;
	}

	public boolean isInitialized() {
		return isInitialized;
	}
	
	boolean initListeners() {
		boolean retval = true;  // Start true in case no listeners
		logger.info( "Initializing listeners" );
		
		for ( Element elem : conn.getListenerCfg() ) {
			retval = false;  // Assume false and set to true if init succeeds
		
			String type = elem.getAttributeValue( "type" );
			logger.debug( "Type = " + type );
			if ( type == null ) 
				logger.error( "Config error - Missing attribute 'type' for Listener" );
			else if ( "smtp".equalsIgnoreCase( type ))
				retval = initSmtp( elem );
			//JJM 2025-04-15 - Add Kafka support
			else if ( "kafka".equalsIgnoreCase( type ) )
				retval = initKafka( elem );
			else {
				int port;
				try {
					port = Integer.parseInt( elem.getAttributeValue( "port", "8888") );
					if ( "http".equalsIgnoreCase( type )) {
						httpPort = port;
						retval = initHttp( port );
					}
					else if ( "https".equalsIgnoreCase( type )) {
						useSSL = true;
						httpPort = port;
						keystore = elem.getAttributeValue( "keystore" );
						keypw = elem.getAttributeValue( "pw" );
						keypwEncrypt = ConnUtils.parseBoolean( elem.getAttributeValue( "encrypt" ) ,  false );
						retval = initHttps( port, keystore, keypw, keypwEncrypt );
					}
					else if ( "eif".equalsIgnoreCase( type ))
						retval = initEIF( port );
					else if ( "snmp".equalsIgnoreCase( type ))
						retval = initSnmp( port );
				}
				catch ( NumberFormatException ex ) {
					logger.error( "Config error - Listener port not a valid integer" );
				}
			}
		}
		
		return retval;
	}
	
	public void stopHttp() {
		if ( httpServer!= null ) {
			httpServer.stop( 2 );
		}
	}
	
	boolean restartHttp() {
		boolean retval = false;
		
		logger.info( "Retarting http server" );
		
		// Stop http server and release object
		if ( httpServer != null ) {
			httpServer.stop( 2 );
			httpServer = null;
		}

		// Recreate httpserver
		if ( useSSL ) 
			retval = initHttps( httpPort, keystore, keypw, keypwEncrypt );
		else
			retval = initHttp( httpPort );
			
		logger.info( "http server restart " + ( retval ? "" : "un" ) + "successful" );
		
		return retval;
	}
	
	void stopListeners() {
		if ( httpServer != null ) { 
			logger.info( "Stopping web server" );
			httpServer.stop( 20 );
		}
		if ( eifListener != null ) {
			logger.info( "Stopping EIF Listener" );
			eifListener.shutdown();
		}
		if ( snmpListener != null ) {
			logger.info( "Stopping SNMP Listener " );
			snmpListener.shutdown();
		}
	}
	
	public IMdrDataSource initDataSource( ConnectorConfig cfgData ) {
		
		ConnectorType connType = conn.getType();
		IMdrDataSource ds = null;
		
		switch ( connType ) {
			case BASE:
				break;
			case FILE:
				ds = new FileDataSource( cfgData );
				break;
			case CMD:
				ds = new CommandDataSource( cfgData );
				break;
			case DB:
				ds = new JdbcDataSource( cfgData );
				break;
		}

		if ( ds != null ) {
			logger.info( "Initializing " + conn.getType() + " datasource for " + conn.getName());
			if ( !ds.initialize() ) {
				logger.error( "Error initializing dataSource" );
				ds = null;
			}
		}
			
		return ds;
	}
	
	boolean initHttps( int port, String keystore, String keypw, boolean encrypt ) {
		// Decrypt password
		if ( encrypt ) {
			try { 
				PasswordEncryptor.init( "${PASSWORD_ENCRYPTOR_SALT}",  "${PASSWORD_ENCRYPTOR_PASSPHRASE}" );
				keypw = PasswordEncryptor.decrypt( keypw );
				logger.debug( "Decrypted pw = " + keypw );
			}
			catch ( Exception ex ) {
				logger.error( "Encryption Error", ex );
				return false;
			}
		}
		
		return initHttp( port, true, keystore, keypw );
	}
	
	boolean initHttp( int port ) {
		return initHttp( port, false, null, null );
	}
	
	boolean initHttp( int port, boolean useSSL, String keystore, String keypw ) {
		boolean retval = false;
		
		// Create HttpServer
		String protocol = useSSL? "HTTPS" : "HTTP";
		try {
        	logger.info( "Initializing " + protocol + " Server on port " + port );
        	if ( useSSL )
        		httpServer = createHttpsServer( port, keystore, keypw );
        	else
        		httpServer = HttpServer.create( new InetSocketAddress( port ), 0);

        	ConnAccelHttpHandler handler = new ConnAccelHttpHandler( this, conn );

        	/*
    		httpServer.createContext("/postAlert", new ConnAccelHttpHandler( this, "postAlert" ));
    		httpServer.createContext("/shutdown", new ConnAccelHttpHandler( this, "shutdown" ));
    		httpServer.createContext("/test", new ConnAccelHttpHandler( this, "test" ));
    		*/
        	
        	httpServer.createContext("/postCI", handler);
    		httpServer.createContext("/postAlert", handler);
    		httpServer.createContext("/postAlertOnly", handler);
    		//2026-01-27 - Add to support direct southbound clear from DXO2
    		httpServer.createContext("/clearAlertSB", handler);
    		httpServer.createContext("/shutdown", handler);
    		httpServer.createContext("/test", handler);
    		httpServer.createContext("/delete", handler);
    		httpServer.createContext("/encrypt", handler );
    		httpServer.createContext("/jeffd", handler );
    		httpServer.createContext("/dump", handler );
    		httpServer.createContext("/health", handler );
    		httpServer.createContext("/stoptest", handler );

    		//JJM 2025-01-10 - Add to handle Script execution
        	CommandHttpHandler commHandler = new CommandHttpHandler( this, conn );
        	httpServer.createContext( "/runscript", commHandler );
    		
    		httpServer.setExecutor(null); // creates a default executor
    		httpServer.start();
    		logger.info( protocol + "Server Started" );
    		retval = true;
        }
    	catch ( Exception ex ) {
    		logger.error( "Unable to initialize " + protocol + " Server", ex );
    	}

    	return retval;
	}
	
	HttpServer createHttpsServer( int port, String keystore, String keypw ) throws Exception {
		HttpServer server = null;
		
		if ( keystore == null ) 
			keystore = "ssa.jks";
		if ( keypw == null )
			keypw = "${HTTPS_KEYSTORE_PASSWORD}";
		logger.debug( "Using keystore: " + keystore );
		
	    // initialise the HTTPS server
	    HttpsServer httpsServer = HttpsServer.create( new InetSocketAddress( port ), 0 );
	    SSLContext sslContext = SSLContext.getInstance ( "TLS" );

	    // initialise the keystore
	    char[] password = keypw.toCharArray();
	    KeyStore ks = KeyStore.getInstance ( "JKS" );
	    FileInputStream fis = new FileInputStream ( keystore );
	    ks.load ( fis, password );

	    // setup the key manager factory
	    KeyManagerFactory kmf = KeyManagerFactory.getInstance ( "SunX509" );
	    kmf.init ( ks, password );

	    // setup the trust manager factory
	    TrustManagerFactory tmf = TrustManagerFactory.getInstance ( "SunX509" );
	    tmf.init ( ks );

	    // setup the HTTPS context and parameters
	    sslContext.init ( kmf.getKeyManagers (), tmf.getTrustManagers (), null );
	    httpsServer.setHttpsConfigurator ( new HttpsConfigurator( sslContext ) {
	        public void configure ( HttpsParameters params ) { 
                // initialize the SSL context
                SSLContext c = this.getSSLContext();
                SSLEngine engine = c.createSSLEngine ();
                params.setNeedClientAuth ( false );
                params.setCipherSuites ( engine.getEnabledCipherSuites () );
                params.setProtocols ( engine.getEnabledProtocols () );
	        } 
	    } );             

		return httpsServer;
	}
	
	boolean initSnmp( int port ) {
		boolean retval = false;
		
		if ( snmpListener == null ) {
			SNMPConfig snmpConfig = conn.getSnmpConfig();
			if ( snmpConfig == null )
				logger.error( "Missing <SNMPConfig> - unable to initialize SNMP Listener" );
			else {
				snmpListener = new SNMPListener();
				
				retval = snmpListener.initialize( this, snmpConfig, "0.0.0.0", port );
				if ( retval ) {
					logger.info( "SNMP Listener listening on port " + port );
					snmpListener.start();
				}
				else
					logger.error( "Unable to initialize SNMP Listener" );
			}
		}
		else
			logger.warn( "Only one SNMP Listener can be configured" );
		
		return retval;
	}
	
	boolean initKafka( Element cfgData ) {
		boolean retval = false;
		
		Properties props = new Properties();
		KafkaPayloadConsumer kafkaConsumer;
		List<String> topics;
		
		// Validate config
		while (true) {
			String propsFileName = cfgData.getAttributeValue( "propsfile" );
			String topicsStr = cfgData.getAttributeValue( "topics" );
			String evtSource = cfgData.getAttributeValue( "evtsource" );
			
			if ( propsFileName == null || topicsStr == null ) {
				logger.error( "Properties 'propsfile', 'evtsource' and 'topics' are required" );
				break;
			}
			topics = Arrays.asList( topicsStr.split( "," )); 
			
	        try {
	        	//props.load( new FileReader( propsFileName ));
	        	InputStream input = this.getClass().getClassLoader().getResourceAsStream( propsFileName );
        	    if (input == null) {
        	        throw new IOException("File not found");
        	    }
        	    props.load(input);
	        }
	        catch ( IOException ex ) {
	        	logger.error( "Unable to load config file " + propsFileName );
	        	logger.debug( ex.getMessage(), ex );
	        	break;
	        }
	        
	        String groupId = props.getProperty( "group.id" );
	        if ( groupId == null ) {
	        	props.setProperty( "group.id", "ConnAccel" );
	        	logger.warn( "'group.id' not found in " + propsFileName + " - setting to 'ConnAccel'");
	        }
		
	        try {
	        	logger.info( "Initializing Kafka consumer at " + props.getProperty( "bootstrap.servers" ));
	        	kafkaConsumer = new KafkaPayloadConsumer( props, topics , null );
	        	
	        	logger.info( "Starting Kafka Consumer thread for " + evtSource );
	        	Thread consumer = new Thread( kafkaConsumer, "Kafka " + evtSource + " Consumer" );
	        	consumer.start();
	        	
	        	kafkaConsumers.add( consumer );

	        }
	        catch ( Exception ex ) {
	        	logger.error( "Unable to create Kafka consumer " + ex.getMessage(), ex );
	        	break;
	        }

	        try { 
	        	KafkaProcessor proc = new KafkaProcessor( this, evtSource, props, kafkaConsumer.getQ() );
	        	
	        	logger.info( "Starting Kafka processor thread for event source " + evtSource );
	        	Thread t = new Thread( proc, "Kafka " + evtSource + " Processor " );
	        	t.start();
	        	
	        	kafkaProcessors.add( t );
	        }
	        catch ( Exception ex ) {
	        	logger.error( "Unable to create Kafka processor " + ex.getMessage(), ex );
	        	break;
	        }

	        retval = true;
	        break;
		}
		
		return retval;
	}
	
	boolean initSmtp( Element cfgData ) {
		boolean retval = false;
		Integer port = null, pollInterval = null;
		
		String server = cfgData.getAttributeValue( "server" );
		String protocol = cfgData.getAttributeValue( "protocol", "imaps" );
		String user = cfgData.getAttributeValue( "user" );
		String pw = cfgData.getAttributeValue( "pw" );
		String pollStr = cfgData.getAttributeValue( "pollInterval" );
		String portStr = cfgData.getAttributeValue( "port" );
		
		if ( server == null || user == null || pw == null ) {
			logger.error( "Unable to start SMTP listener - server, user, and pw are required attributes" );
			return false;
		}
		
		if ( pollStr != null ) {
			try { 
				pollInterval = Integer.parseInt( pollStr );
			}
			catch ( NumberFormatException ex ) {
				logger.warn( "Invalid poll interval supplied - " + pollStr + ". Using default" );
			}
		}
		if ( portStr != null ) {
			try {
				port = Integer.parseInt( portStr );
			}
			catch ( NumberFormatException ex ) {
				logger.warn( "Invaid port supplied - " + portStr + ". Using protocol default" );
			}
		}
		
		smtpListener = new SMTPListener( this );
		retval = smtpListener.initialize( server, protocol, user, pw, pollInterval, port);
		if ( retval ) {
			logger.info( "SMTP Listener Initialized" );
			smtpListener.start();
		}
		else
			logger.error( "Unable to initialize SMTP Listener" );
		
		return retval;
	}

	boolean initEIF( int port ) {
		boolean retval = false;
		
		if ( eifListener == null ) {
			eifListener = new EIFListener();
		
			retval = eifListener.initialize( this, port );
			if ( retval ) {
				logger.info( "EIF Listener listening for Tivoli events on port " + port );
				eifListener.start();
			}
			else
				logger.error( "Unable to initialize EIF Listener" );
		}
		else
			logger.warn( "Only one EIF Listener can be configured" );
		
		return retval;
	}
	
	protected boolean checkForNewAlerts() {
		Map<String,String> rsMap;
		int ciCnt = 0;

		IMdrResultSet rs;
		
		if ( firstTimeAlerts() && alertCache.size() == 0 )
			rs = dataSource.getAlerts();
		else
			rs = dataSource.getNewAlerts();
		
		String key;
		
		if ( rs != null ) {
			while ( ( rsMap = rs.next()) != null ) {	
				logger.trace( "rsMap = " + rsMap.toString());

				key = rsMap.get( "MdrElementID" );
				if ( key != null ) {
					rsMap.put( "entitytype", "Alert" );
					rsMap.put( "ClassName", "Alert" );
					++ciCnt;
					alertCache.put( key, rsMap );
				}
				else
					logger.warn( "MdrElementID missing - CI not published. map = " + rsMap.toString());
						
			} // while
			rs.close();
			logger.info( "Total New Alert cnt = " + ciCnt );
		}
		else
			logger.warn( "No result set returned from getNewAlerts" );
		
		return true;
	}
	
	public void run() {
		int alertPollInterval = conn.getAlertPollInterval();
		
		String className = getClass().getName();
		className = className.substring( className.lastIndexOf('.') + 1 );
		this.setName( className + " - " + conn.getName());
		logger.info( "Connector " + className + " - " + conn.getName() + " - processor starting" );
		
		if (!isInitialized) {
			if (!initialize() ) {
				logger.error( "Unable to initialize connector" + conn.getName());
				return;
			}				
		}
		
		long stime, etime;
		int cnt = 0;
		
		if ( !listenOnly ) 
			synchronized (ciCacheLock) {
				updateCache( retrieveCIsFromMDR( true ), false );
			}
		
		// We've already done one check for CIs
		nextCICheck = ( System.currentTimeMillis() + conn.getCIPollInterval() * 60000 );
		logger.debug( "nextCI Check in " + conn.getCIPollInterval() + " seconds at " + new Date( nextCICheck ));
		nextAlertCheck = System.currentTimeMillis();
		
		while (!shutdown) {
			++cnt;
			stime = System.currentTimeMillis();
			
			if ( cnt % 10 == 0 )
				logger.info( getClass().getName() + ": Heartbeat" );
			else {
				logger.trace( getClass().getName() + ": Heartbeat" );
				if ( !listenOnly && alertPollInterval != -1 )
					if ( logger.isTraceEnabled() )
						logger.trace( getClass().getName() + "alertCache size = " + alertCache.size() + ", ciCache size = " + ciCache.size() +
								", updatedCIs.size = " + updatedCIs.size() );
			}
			
			//JJM 2025-03-10 - Add httpHealthCheck
			if ( httpPort != -1 ) {
				boolean httpOk = httpHealthCheck();
				if ( !httpOk ) { // Retart httpServer
					logger.warn( "Http server not responding - restarting" );
				    restartHttp();
				}
				else
					logger.trace( "Http server available on port " + httpPort );
			}
			
			if ( !listenOnly ) {
				// Check for new Alerts
				if ( alertPollInterval != -1 && stime >= nextAlertCheck ) {
					logger.info( "Checking for new Alerts" );
					synchronized( alertCacheLock ) {
						if ( checkForNewAlerts() ) {
							// Now publish changes and alerts
							if ( alertCache.size() != 0 && gotAlerts ) {
								logger.info( "Publishing " + alertCache.size() + " Alerts" );
								conn.publishChanges( alertCache.values() );
								alertCache = null;
								alertCache = new HashMap<String,Map<String,String>>();
							}
							nextAlertCheck = System.currentTimeMillis() + conn.getAlertPollInterval() * 60000;
							logger.debug( "Next Alert Check : " + new Date( nextAlertCheck ));
							alertCacheLock.notifyAll();
						}
					}
				}
				
				// Check for new CIs
				if ( stime >= nextCICheck ) {
					logger.info( "Checking for new/updated CIs" );
					synchronized( ciCacheLock ) {
						updateCache( retrieveCIsFromMDR( false ), true );
					}
					nextCICheck = ( System.currentTimeMillis() + conn.getCIPollInterval() * 60000 );
					logger.debug( "Next CI Check : " + new Date( nextCICheck ));
				}
				
				// CI Updates can come from CIs or alerts
				synchronized( ciCacheLock ) {
					if ( updatedCIs.size() > 0 ) {
						logger.info( "Publishing " + updatedCIs.size() + " CI changes ");
						if ( conn.isDXOI() )
							conn.publishCIsToDXOI( updatedCIs.values() );
						else
							conn.publishChanges( updatedCIs.values() );
						updatedCIs = null;
						updatedCIs = new HashMap<String,Map<String,String>>();
					}
				}
			} // if (!listenOnly)
			
			try {
				sleep( 30000 );
			}
			catch (InterruptedException ex ) {}
		}
		
		if ( shutdown )
			logger.info( "Connector " + conn.getName() + " received shutdown signal - shutting down" );
		else
			logger.error( "Connector " + conn.getName() + " abnormally terminating" );
		
		stopListeners();
			
	} // run
	
	
	boolean httpGetHealth() {
		boolean retval = false;

		if ( httpPort != -1 && httpServer != null ) {
			if ( localHttpClient == null ) {
				localHttpClient = new RESTConnection( "http://localhost:" + httpPort );
			}
			
			retval = localHttpClient.executeGet( "/health", null );
		}
		
		return retval;
	}
	
	
	boolean httpHealthCheck() {
		boolean retval = true;
		
		  // Create a single-threaded executor
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            // Submit the task
        	logger.debug( "Submitting task to check http server endpoint");
            Future<Boolean> future = executor.submit(() -> httpGetHealth());
            
            // Wait for result with a 2-second timeout
            try {
                return future.get(5, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                // Cancel the task (interrupt it)
                future.cancel(true);
                retval = false; // Rethrow TimeoutException
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                //throw new RuntimeException("Interrupted", e);
            } catch (ExecutionException e) {
                logger.error("Health Check Failed", e.getCause());
                retval = false;
            }
        } finally {
            // Shut down the executor to clean up
            executor.shutdownNow(); // Interrupt and terminate
            try {
                // Wait briefly for termination to ensure cleanup
                if (!executor.awaitTermination(100, TimeUnit.MILLISECONDS)) {
                    // Log if cleanup takes too long (optional)
                    logger.error("Executor did not terminate immediately");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }		
		
		return retval;
	}
	
	boolean initHttpListener( Element elem, String type ) {
		boolean retval = false;
		int port;
		try {
			port = Integer.parseInt( elem.getAttributeValue( "port", "8888") );
			if ( "http".equalsIgnoreCase( type )) 
				retval = initHttp( port );
			else if ( "https".equalsIgnoreCase( type )) {
				String keystore = elem.getAttributeValue( "keystore" );
				String keypw = elem.getAttributeValue( "pw" );
				boolean isEncrypted = ConnUtils.parseBoolean( elem.getAttributeValue( "encrypt" ) ,  false );
				retval = initHttps( port, keystore, keypw, isEncrypted );
			}
			else if ( "eif".equalsIgnoreCase( type ))
				retval = initEIF( port );
			else if ( "snmp".equalsIgnoreCase( type ))
				retval = initSnmp( port );
		}
		catch ( NumberFormatException ex ) {
			logger.error( "Config error - Listener port not a valid integer" );
		}
		
		return retval;
	}

	void updateCache( Map<String,Map<String,String>> newData, boolean updatesOnly) {
		
		int cnt = 0;
		for ( String key : newData.keySet() ) {
			if ( !updatesOnly || ciCache.get( key) == null ) {
				++cnt;
				ciCache.put( key, newData.get( key ));
			}
			if ( updatedCIs.get( key ) == null || !updatesOnly )
				updatedCIs.put( key, newData.get( key) );
		}
		logger.info( cnt + " cache updates processed " );
	}
	
	public Collection<DataObject> getAllCIs() {
		Collection<DataObject> retList;
	
		synchronized (ciCacheLock) {
			if ( ciCacheIsEmpty() ) {
				logger.info( "getAllCIs: Retrieving CIs from MDR" );
				updateCache( retrieveCIsFromMDR( true ), false );
			}
			ciChgList = null;
			ciChgList = new ArrayList<String>();
			updatedCIs = null;
			updatedCIs = new HashMap<String,Map<String,String>>();
			
			retList = extractValues( ciCache.values() );
			if ( logger.isDebugEnabled() )
				for ( Map<String,String> map : ciCache.values() )
					logger.debug( "CI Map: " + map );
		}
		logger.info( "getAllCIs: Cache size: " + ciCache.size() );
		
		return retList;
	}
	
	public Collection<DataObject> getAllAlerts() {
		Collection<DataObject> retList;
		
		/*
		if ( logger.isTraceEnabled() ) {
			StringBuffer sb = new StringBuffer();
			Map<Thread,StackTraceElement[]> traces = Thread.getAllStackTraces();
			for ( Thread t : traces.keySet() )
				if ( !t.getName().contains( "ActiveMQ" ) && !t.getName().contains( "eventplus" ) ) {
					sb.append( "\n\"" + t.getName() + "\" : " + t.getState().toString() );
					for ( StackTraceElement elem : traces.get( t ) ) 
						sb.append ( "\n  at " + elem.toString());
				}
			logger.trace( sb );
		}
		*/
		
		synchronized (alertCacheLock) {
			if ( alertCache.size() == 0 )
				try {
					logger.info( "Waiting for Alert cache to populate" );
					gotAlerts = false;
					alertCacheLock.wait();
				}
				catch ( InterruptedException ex ) {
					logger.trace( "Notify received" );
				}
			
			logger.debug( "alertCache: size = " + alertCache.size());
			retList = extractValues( alertCache.values() );
			gotAlerts = true;
			alertCache = new HashMap<String,Map<String,String>>();
		}
		logger.info( "getAllAlerts: returning " + retList.size() + " alerts" );
		
		return retList;		
	}
	
	protected boolean firstTimeAlerts() {
		return ( gotAlerts == false );
	}
	
	Collection<DataObject> extractValues( Collection<Map<String,String>> cis ) {
		List<DataObject> retList = new ArrayList<DataObject>();
		
		for ( Map<String,String> map : cis ) 
			try {
				retList.add( USMSiloDataObjectType.extractFromMap( map ));
			}
			catch ( com.ca.ucf.api.InvalidParameterException ex ) {
				logger.warn( "CI rejected due to InvalidParameter Exception, Map data = " + map.toString() );
			}
			
		return retList;
	}
	
	
	boolean ciCacheIsEmpty() {
		return ( ciCache.size() == 0 );
	}
	
	public void postCIBatch( Collection<Map<String,String>> ciBatch ) {
		conn.publishChanges( ciBatch );
	}
	
	public void postCI( Map<String,String> map, UUID ciGuid ) throws InvalidDataException {
		List<Map<String,String>> updates = new ArrayList<Map<String,String>>();

		map.put( "entitytype", "Item" );
		map.put( "ciGUID" , ciGuid.toString() );

		// Set casource if not present
		if ( map.get( "casource" ) == null ) 
			map.put( "casource", "postCI" );

		updates.add( map );
		
		conn.publishChanges( updates );
	}	
		
	/*
	 * Add custom mappings, etc. to incoming map - generate MdrElementID if not present
	 */
	public void enhanceCI( Map<String,String> ciMap ) {
		processColumnMap( ciMap );
		
		if ( ciMap.get( "MdrElementID" ) == null )
			ciMap.put( "MdrElementID", calcUniqueID( ciMap ));
	}
	
	public void postAlert( Element root, UUID alertGuid ) throws InvalidDataException {
		
		Map<String,String> map = ConnUtils.initPropsMap( "Item" );
		
		for ( Element elem : root.getChildren( "property" ))
			map.put( elem.getAttributeValue( "tag" ), elem.getAttributeValue( "value" ));

		map.put( "alertGUID" , alertGuid.toString() );
		
		postAlert( map, false );
	}
	
	public void postAlert( Map<String,String> map, boolean ciOnly ) throws InvalidDataException {
		postAlert( map, ciOnly, false, null );
	}
		
	public void postAlert( Map<String,String> map, boolean ciOnly, boolean alertOnly, String evtSource ) throws InvalidDataException {
		List<Map<String,String>> updates = new ArrayList<Map<String,String>>();
		Set<String> mappedAttrs = new HashSet<String>();
		
		ConnectorConfig connCfg = conn.getConfig();
		
		//JJM 2025-10-10 - Add hostname to payload
		map.put( "ca_hostname", conn.getHostName() );
		
		//TODO Refactor
		/*
		if ( conn.isDXOI() ) {
			postAlertDXOI( map, ciOnly, alertOnly );
			return;
		}
		*/

		logger.debug( "Raw map " + map.toString() );
		
		if ( conn.isDXOI() ) {
			mapRename( map, "Summary", "summary" );
			mapRename( map, "Message", "message" );
			mapRename( map, "Severity", "severity" );
			if ( map.get( "summary" ) != null ) {
				mapRename( map, "message", "messageDetails" );
				mapRename( map, "summary", "message" );
			}
		}
		else {
			map.put( "entitytype", "Item" );
	
			// Set casource if not present
			if ( map.get( "casource" ) == null ) 
				map.put( "casource", "postAlert" );
			logger.debug( "postAlert - source = " + map.get( "casource" ));
		}
		
		logger.trace( "Map after default transformations: " + map.toString() );
		
		// Perform basic transformations specified in the connaccel-config ColumnMap tag
		processColumnMap( connCfg, map, mappedAttrs );
		
		// Add defaults for values not supplied
		processDefaults( connCfg, map, mappedAttrs );
		
		// Process Value Maps
		processValueMaps( connCfg, map, mappedAttrs );

		logger.trace( "Map after global mappings applied: " + map.toString());
		
		// Perform source-specific normalization
		BooleanRef useAlertKeyRef = new BooleanRef( connUseAlertKey );
		if ( evtSource != null ) {
			if ( map.get( "eventsource" ) == null )
				map.put( "eventsource", evtSource );
			
			connCfg.normalize( evtSource, map, mappedAttrs, useAlertKeyRef );
			Boolean doPostInv = connCfg.doPostInv( evtSource );
			if ( doPostInv != null )
				alertOnly = !doPostInv;
				
		}
		else
			logger.debug( "No event source specified" );
		
		boolean useAlertKey = useAlertKeyRef.value;
			
		logger.trace( "Use Alert Key = " + useAlertKey );
		logger.debug( "Map after normalize: " + map.toString() );
		
		if ( !ciOnly ) {
			// Move legacy cust_severity to user_severity
			if ( map.get( "cust_severity" )!= null ) {
				map.put( "user_severity", map.get( "cust_severity" ) );
				map.remove( "cust_severity" );
			}
		}

		// Check for filter
		if ( connCfg.excludeByFilter( map ) ) {
			if ( logger.isTraceEnabled() )
				logger.trace( "Excluding by filter " + map.toString() );
			else 
				logger.debug( "Excluding by filter" );
			return;
		}
		
		boolean reqHostName = false;
		String ciUniqueID;
		if ( !conn.isDXOI() ) {
			// Set the CI classname if set in either 'class' or 'user_class'
			String className = map.get( "user_class" );
			if ( className == null ) 
				className = map.get( "class" );
			
			if ( className != null ) {
				map.put( "ClassName", className );
				
				// Class Specific Processing
				if ( className.equals( "ComputerSystem" ))
					map.put( "ComputerName", map.get( "hostname" ));
			}
			
			
			// Get or Derive the Unique ID (MdrElementID)
			ciUniqueID = calcUniqueID( map );
			logger.debug( "Unique key derived as '" + ciUniqueID + "' - Storing to MdrElementID" );
			map.put( "MdrElementID", ciUniqueID );
					
			// Make sure we have required data - if not InvalidDataExecption is thrown
			// "hostname" only required for certain scenario
			if ( !ciOnly &&  "ComputerSystem".equals( map.get( "ClassName" )) 
					&& map.get( "PrimaryDnsName" ) == null && map.get( "PrimarySysName" ) == null )
				reqHostName = true;
			validateMap( map, reqHostName );
		
			updates.add( map );
		}
		else {   // DX OI
			
			ciUniqueID = calcUniqueIdDXOI( map );
			logger.debug( "Unique key derived as '" + ciUniqueID );
			
			// Remove extraneous attributes
			Set<String> keyList = new HashSet<String>();
			for ( String key : map.keySet() ) {
				if ( key.startsWith( "varbind" )) 
					keyList.add( key );
			}
			for ( String key : keyList )
				map.remove( key );
			map.remove( "snmp_errorStatus" );
			
			//JJM 2024-06-17 - Do the "name/host" derivation regardless - only make it required if alertOnly = false
			//                 
			if ( map.get( "name" ) == null ) {
				if ( map.get( "ciname" ) != null )
					map.put( "name", map.get( "ciname" ) );
				else if ( map.get( "host" ) != null )
					map.put( "name", map.get( "host" ) );
				else if ( map.get( "hostname" ) != null )
					map.put( "name", map.get( "hostname" ));
				else if ( map.get( "cikey" ) != null )
					map.put( "name", map.get( "cikey" ) );
				else if ( !alertOnly ) {
					throw new InvalidDataException( "'ciname' or 'name' must be provided for CI" );
				}		
			}
			
		}
		
		Map<String,String> alertMap = new HashMap<String,String>();
		if ( !ciOnly )  {  // Alert-only processing
			// Now also publish the Alert like the SNMP conn.
			alertMap.putAll( map );

			//JJM 2024-02-15 - Remove legacy SOI logic and move to OI logic
			/*
			alertMap.put( "entitytype", "Alert" );  // Change orig Item to Alert
	
			// Set Summary if not present
			if ( alertMap.get( "Message" ) != null && alertMap.get( "Summary" ) == null )
				alertMap.put( "Summary", alertMap.get( "Message" ));
			
			// Set Message if not present
			if ( alertMap.get( "message" ) == null && alertMap.get( "Message" ) == null )
				alertMap.put( "Message", map.get( "Summary" ));
	
			if ( alertMap.get( "Category" ) == null )
				alertMap.put( "Category", "Risk" );
			
			// Make sure we have required data - if not InvalidDataExecption is thrown
			validateMap( alertMap, reqHostName );
			 */

			// Normalize Summary
			alertMap.put( "message", conn.normalizeSummary( alertMap.get( "message" )));

			//JJM 2025-10-10 - If alertKey is in payload, use it for alarm_unique_id
			// Set the unique alert ID
			String alertKey = alertMap.get( "alertKey" );
			String cacheKey;
			if ( alertKey != null )
				cacheKey = alertKey;
			else 
				try { 
					cacheKey = ConnUtils.getHash( ciUniqueID + alertMap.get( "message" ) );
				}
				catch ( NoSuchAlgorithmException ex ) {
					logger.error( ex );
					throw new InvalidDataException( "NoSuchAlgorithException getting hash for Alert" );
				}

			//JJM 2020-08-06 - Use alertGUID as unique key
			//alertMap.put( "MdrElementID", ciUniqueID + "-" + alertKey );
			if ( alertKey != null && useAlertKey ) 
				alertMap.put( "MdrElementID", alertKey );
			else
				alertMap.put( "MdrElementID", alertMap.get( "alertGUID" ));
			
			//JJM 2025-10-10 - Add 'cacc' + product to front of key to ensure uniqueness
			alertMap.put( "MdrElementID", "cacc_" + ( alertMap.get( "product" ) != null ? alertMap.get( "product" ) + "_" : "" ) + alertMap.get( "MdrElementID" ) );
			
			// Use the key from the CI as the AlertedMdrElementID
			alertMap.put( "AlertedMdrElementID", ciUniqueID );
			
			// Check if new or update and update alert cache
			checkUpdate( cacheKey, alertMap );
			
			//JJM 2026-07-18 - Special case - NOW map NumOccur if requested
			ColumnMap numOccurMap = connCfg.findColumnMap( "NumOccur" );
			if ( numOccurMap != null )
				numOccurMap.applyColumnMap( alertMap, mappedAttrs );
					
			// Add to set for updates to connector		
			updates.add( alertMap );
			logger.info( "Publishing Alert " + cacheKey );
		}
		else
			logger.info( "Publishing CI " + map.get( "MdrElementID" ) );
		
		if ( logger.isTraceEnabled() )
			for ( Map<String,String> updMap : updates ) 
				logger.trace( "Map to publish: " + updMap );
		
		if ( conn.isDXOI() ) {
			try {
				translateAlertToDXOI( alertMap );
				translateCIToDXOI( map );
				alertMap = trimAlertMap( alertMap, mappedAttrs );
				Map<String,String> ciMap = trimCIMap( map, mappedAttrs );
				if ( alertOnly )
					conn.publishToDXOI( alertMap, null);
				else
					conn.publishToDXOI( alertMap, ciMap );
			}
			catch ( Exception ex ) {
				logger.error( "Error parsing alert payload", ex );
			}
		}
		else
			conn.publishChanges( updates );
		
		//JJM 2024-02-15 - Remove non alert attributes from core map to be passed back to http caller
		final Map<String,String> alertMap2 = alertMap;
		map.entrySet().removeIf( entry -> alertMap2.get( entry.getKey() ) == null );
		//JJM 2025-10-10 - Make sure alarm_unique_id is in the return payload and remove messageDetails if present
		map.put( "alarm_unique_id", alertMap.get( "alarm_unique_id" ));
		map.remove( "messageDetails" );
	}
	
	void postAlertDXOI( Map<String,String> map, boolean ciOnly, boolean alertOnly ) throws InvalidDataException {
		
	}
	
	Map<String,String> trimAlertMap( Map<String,String> oldMap, Set<String> mappedAttrs ) {
		Map<String,String> newMap = new HashMap<String,String>();
		
		for ( String key : oldMap.keySet() )
			if ( ( Arrays.asList( alarmAttrs ).contains( key ) || mappedAttrs.contains( key )) && oldMap.get( key ) != null )
				newMap.put( key, oldMap.get( key ));
		
		logger.trace( "Trimmed Alert Map: " + newMap.toString() );
		
		return newMap;
	}
	
	Map<String,String> trimCIMap( Map<String,String> oldMap, Set<String> mappedAttrs ) {
		Map<String,String> newMap = new HashMap<String,String>();
		
		for ( String key : oldMap.keySet() ) {
			if ( Arrays.asList( baseCIAttrs ).contains( key ) )
				newMap.put( key, oldMap.get( key ));
			else if ( !Arrays.asList( alarmOnlyAttrs ).contains( key ) && mappedAttrs.contains( key ) )
				newMap.put( key, oldMap.get( key ));
		}
		
		return newMap;
	}
	
	void translateAlertToDXOI( Map<String,String> map ) {
		
		logger.info( "Translating alert for DX OI" );
		logger.debug( "Alert before translation: " + map );

		// Make sure we try to get something into host
		if ( map.get( "host") == null && map.get( "hostname" ) != null )
			map.put( "host",  map.get( "hostname" ) );		
		if ( map.get( "host" ) == null )
			map.put( "host",  map.get( "name" ));
		if ( map.get( "host" ) == null )
			map.put( "host", map.get( "ci_unique_id" ));

		// Translate from SOI-focused map to OI
		mapRename( map, "Summary", "summary" );
		mapRename( map, "Severity", "severity" );
		mapRename( map, "MdrElementID", "alarm_unique_id" );
		mapRename( map, "AlertedMdrElementID", "ci_unique_id" );
		mapRename( map, "ReportTimestamp", "timestamp" );
		mapRename( map, "Message", "message" );
		
		if ( map.get( "product" ) == null )
			map.put( "product", "ConnAccel" );
		
		//JJM 2022-10-09 - Add logic to generate external_id
		String ciUniqueId = map.get( "ci_unique_id" );
		String layer = map.get( "layer" );
		if ( layer == null )
			layer = "CUSTOM";
		
		String externalId = map.get( "external_ids" );
		if ( externalId == null ) {
			if ( conn.getConfig().prodInId() )
				externalId = layer + ":" + map.get( "product" ) + ":" + ciUniqueId;
			else
				externalId = layer + ":" + ciUniqueId;
			
			map.put( "external_ids", externalId);
		}
		
		// Custom message processing
		if ( map.get( "product" ).equalsIgnoreCase( "AAI" ) ) {
			String newmsg = "Jobstream status is " + map.get( "alertType" ) + ". Root cause = " + map.get( "rootCause" ) + " (AutoSys instance = " +
		                    map.get( "asInstanceName" ) + ", scheduler = " + map.get( "schedulerName" ) + ")" ;
			map.put( "message", newmsg);
		}
	
		// New Or Updated?
		String publishAction = map.get( "publishAction" );
		if ( map.get( "status" ) == null )
			if ( publishAction != null ) {
				if ( publishAction.equalsIgnoreCase( "UPDATE" ) )
					map.put( "status", "UPDATED" );
				else
					map.put( "status", "NEW" );
				map.remove( "publishAction" );
			}
			else
				map.put( "status",  "NEW" );
		
		if ( map.get( "status" ).equals( "NEW" ) && map.get( "startTime" ) == null )
			map.put( "startTime", map.get( "timestamp" ));
					
		if ( map.get( "alarmType" ) == null )
			map.put( "alarmType", "Alarm" );
		
		if ( "normal".equalsIgnoreCase( map.get( "severity" )) )
			map.put( "status", "CLOSED" );
		
		map.remove( "entitytype" );
		map.remove( "Category" );
	
		logger.debug( "Alert after translation: " + map );
	}
	
	void translateCIToDXOI( Map<String,String> map ) {
		
		logger.debug( "CI Before translation: " + map );

		// Remove alarm specific attributes
		map.remove( "Summary" );
		map.remove( "Severity" );
		map.remove( "Message" );
		
		// Basic translation / mapping
		if ( map.get( "host" ) == null )
			map.put( "host", map.get( "hostname" ));
		
		if ( map.get( "host" ) == null )
			map.put( "host", map.get( "name" ) );
		
		if ( map.get( "display_name" ) == null )
			map.put( "display_name", map.get( "name" ));
		
		if ( map.get( "product" ) == null )
			map.put( "product", "ConnAccel" );
		
		if ( map.get( "ci_unique_id" ) == null )
			mapRename( map, "MdrElementID", "ci_unique_id" );
		
		map.put( "timestamp", ConnUtils.formatUTCTime( new Date() ));
		
		logger.debug( "CI After translation" + map );
	}
	
	void mapRename( Map<String,String> map, String source, String dest ) {
		if ( map.get( source ) != null ) {
			map.put( dest, map.get( source ));
			map.remove( source );
		}
	}	
	
	String customEMCSeverity( String emc_severity ) {
		String severity = "Normal";
		
		try {
			Integer sevInt = Integer.parseInt( emc_severity );
			
			switch ( sevInt ) {
			case 1:
				severity = "Normal";
				break;
			case 2: 
				severity = "Information";
				break;
			case 3:
			case 4:
				severity = "Minor";
				break;
			case 5:
				severity = "Major";
				break;
			case 6:
				severity = "Critical";
				break;
			}
		}
		catch (NumberFormatException ex) {
			logger.warn( "Invalid severity passed " + emc_severity + " - setting to Normal" );
		}
		
		return severity;
	}

	String calcUniqueIdDXOI( Map<String,String> map ) throws InvalidDataException {
		String ciUniqueID = map.get( "ci_unique_id" );
		if ( ciUniqueID == null ) {
			String type = map.get( "type" );
			if ( ( type == null || type.equalsIgnoreCase( "HOST") ) && ( map.get( "hostname" ) != null || map.get( "host" ) != null ) ) {
				String host = map.get( "hostname" );
				if ( host == null )
					host = map.get( "host" );
				ciUniqueID = "HOST:" + host;
				map.put( "name", host );
			}
			else {
				if ( type == null ) 
					throw new InvalidDataException( "type or hostname are required" );
				
				if ( map.get( "cikey" ) != null )
					ciUniqueID = type + ":" + map.get( "cikey" );
			}
			
		}
		
		if ( ciUniqueID == null )
			throw new InvalidDataException( "ci_unique_id is missing and unable to derive from provided data" );
		else
			map.put( "ci_unique_id", ciUniqueID);
		
		return ciUniqueID;
	}
	
	String calcUniqueID( Map<String,String> map ) {

		// If user supplies MdrElementID or ci_unique_id use this;
		String ciUniqueID = map.get( "MdrElementID" );
		if ( ciUniqueID == null )
			ciUniqueID = map.get( "ci_unique_id" );

		// If not, we derive based upon the CI class and the key mappings
		String className;
		if ( ciUniqueID == null ) {
			if ( ( className = map.get( "ClassName" )) == null )
				// If no class name, assume ComputerSystem and use hostname
				if ( conn.isDXOI() ) {
					String typePrefix = map.get( "type" );
					if ( typePrefix == null )
						typePrefix = "HOST";
					ciUniqueID = typePrefix + ":" + map.get( "hostname" );
				}
				else
					ciUniqueID = map.get( "hostname" );
			else {
				List<String> keyProps;

				// First check the user properties for the class
				keyProps = conn.getUserClassKeys( className );
				if ( keyProps != null ) {
					logger.debug( "Using user mappings for class Application" );
					ciUniqueID = deriveKey( map, keyProps );
				}
					
				if ( ciUniqueID == null ) {
					// Try the default settings
					logger.debug( "User mappings failed or not present - trying default mappings" );
					keyProps = conn.getDefaultClassKeys( className );
					if ( keyProps == null ) {
						logger.debug( "Default mappings also null, throwing exception " );
						throw new InvalidDataException( "No key mapping found for class " + className );
					}
					
					logger.debug( "Attempting to derive with default mappings" );
					ciUniqueID = deriveKey( map, keyProps );
					if ( ciUniqueID == null ) {
						logger.debug( "Missing data from default mappings" );
						throw new InvalidDataException( "Missing one of the following required propreties for class " +
								className + ": " + keyProps.toString() );
					}
				}
				
				// Special processing for BinaryRel
				if ( className.equalsIgnoreCase( "BinaryRelationship" )) {
					String service = map.get( "ScopeMdrElementID" );
					if ( service != null )
						ciUniqueID.concat( ":" + service );
				}
			}
		}
		
		return ciUniqueID;
	}
	
	String deriveKey( Map<String,String> map, List<String> props ) {
		
		String propValue;
		boolean valid = true;
		StringBuffer sb = new StringBuffer();
		
		// Iterate through the list of properties and try to extract values from the input
		// map and concatenate separated by ":" (should make this configurable)
		// If any property is not found, return null to indicate failure
		int j = 0;
		while ( j < props.size() ) {
			propValue = map.get( props.get( j ));
			if ( propValue == null ) {
				valid = false;
				break;
			}
			sb.append( propValue );
			if ( j < props.size() - 1 )
				sb.append( ":" );
			++j;
		}
		
		if ( valid )
			return sb.toString();
		else
			return null;
	}
	
	public void processColumnMap( Map<String,String> inMap ) {
		Set<String> mappedAttrs = new HashSet<String>();
		processColumnMap( conn.getConfig(), inMap, mappedAttrs );
	}
	
	public void processColumnMap( ConnectorConfig cfg, Map<String,String> inMap, Set<String> mappedAttrs ) {
		//Map<String,String> columnMap = conn.getConfig().getColumnMap();
		List<ColumnMap> columnMaps = cfg.getColumnMaps();

		// Iterate through the specified column map and search the input map for the key
		// If found, create a duplicate entry with the mapped key in the input map
		String mapValue;
		
		for ( ColumnMap colMap : columnMaps )
			colMap.applyColumnMap( inMap, mappedAttrs );
		
		/*
		for ( String key : columnMap.keySet() ) {
			mapValue = inMap.get( key );
			logger.trace( "ColumnMap: key = " + key + ", value = " + mapValue );
			if ( mapValue != null ) 
				inMap.put( columnMap.get( key ), mapValue );
		}
		*/	
		
		// Custom hack for EMC Smarts
		if ( inMap.get( "emc_severity" ) != null )
			inMap.put( "severity", customEMCSeverity( inMap.get( "emc_severity" ) ));
		
		// Special processing for epochtime_secs
		String epochTimeSecsStr = inMap.get( "epochtime_secs" );
		if ( epochTimeSecsStr != null ) {
			try {
				long epochTimeSecs = Long.parseLong( epochTimeSecsStr );
				String startTime = ConnUtils.formatUTCTime( new Date( epochTimeSecs * 1000 ));
				inMap.put( "startTime", startTime );
			}
			catch ( NumberFormatException ex ) {
				logger.warn( "Invalid epoch time found - not parsed : " + epochTimeSecsStr );
			}
		}
	}
	
	void processDefaults( ConnectorConfig cfg, Map<String,String> inMap, Set<String> mappedAttrs ) {
		Map<String,String> defMap = cfg.getDefaults();
		for ( String key : defMap.keySet() ) 
			if ( inMap.get( key ) == null ) {
				inMap.put( key,  defMap.get( key ));
				mappedAttrs.add( key );
			}
	}
	
	void processValueMaps( ConnectorConfig cfg, Map<String,String> inMap, Set<String> mappedAttrs ) {
		List<ValueMap> vmaps = cfg.getValueMaps();
		
		String colAdded;
		for ( ValueMap vmap : vmaps ) {
			colAdded = vmap.applyMap( inMap );
			if ( colAdded != null )
				mappedAttrs.add( colAdded );
		}
	}

	void normalizeSummary( Map<String,String> alertMap ) {
		//TODO Remove dynamic data from summary based upon regex 
	}
	
	void checkUpdate( String alertKey, Map<String,String> alertMap ) {
		//JJM 2020-08-05 - Modify to store alertGuid as cached alertKey
		
		// Check if alert already exists in cache
		// If so, update occurrences and use original time stamp for ReportTimestamp
		// Otherwise set timestamps to now
		
		//String alertID = alertMap.get( "alertGuid" );
		logger.debug( "Checking for alert " + alertKey );
		Map<String,String> oldMap = alertCache.get( alertKey );
		
		if ( oldMap != null ) {   // Update existing alert
			logger.debug( "Alert " + alertKey + " found in cache. Updating" );
			
			if ( logger.isTraceEnabled() )
				logger.trace( "Old Map: " + oldMap.toString() );

			// Keep old alertGUID as MdrElementID
			
			if ( conn.isDXOI() ) {
				logger.debug( "Using prior key " + oldMap.get( "alarm_unique_id" ) );
				alertMap.put( "MdrElementID",  oldMap.get( "alarm_unique_id" ));
				alertMap.put( "startTime", oldMap.get( "startTime" ));
				alertMap.put( "timestamp", ConnUtils.formatUTCTime( new Date() ) );
			}
			else {
				alertMap.put( "MdrElementID", oldMap.get( "MdrElementID" ));
				alertMap.put( "ReportTimestamp", oldMap.get( "ReportTimestamp" ));
			}
			
			alertMap.put( "NumOccur", String.valueOf( Integer.valueOf( oldMap.get( "NumOccur" )) + 1 ) );
			alertMap.put( "publishAction", "UPDATE" );
			
			// Update Alert Cache
			String severity = getSeverity( alertMap );
			if ( "normal".equalsIgnoreCase( severity ) || "clear".equalsIgnoreCase( severity ) || "CLOSED".equalsIgnoreCase( alertMap.get( "status" )) ) {
				logger.debug( "Removing " + alertKey + " from cache" );
				removeAlertByCacheKey( alertKey, alertMap );
				alertCache.remove( alertKey );
			}
			else {
				logger.debug( "Updating cache entry for " + alertKey );
				addToAlertCache( alertKey, alertMap );
				alertCache.put( alertKey, alertMap );
			}
		}
		else {
			alertMap.put( "ReportTimestamp", ConnUtils.formatUTCTime( new Date() ) );
			alertMap.put( "NumOccur", "1" );
			alertMap.put( "publishAction", "ADD" );

			// Update alert cache - If this is not a close
			String severity = getSeverity( alertMap );
			if ( !("normal".equalsIgnoreCase( severity ) || "clear".equalsIgnoreCase( severity ) || "CLOSED".equalsIgnoreCase( alertMap.get( "status" )) ) ) { 
				logger.debug( "Alert " + alertKey + " NOT found in cache. Creating new" );
				addToAlertCache( alertKey, alertMap );
				alertCache.put( alertKey, alertMap );
			}
		}

	}
	
	void removeAlertByCacheKey( String cacheKey, Map<String,String> alertMap ) {
		String alertId = alertMap.get( "MdrElementID" );
		if ( alertId == null )
			alertId = alertMap.get( "alarm_unique_id" ); 
		
		if ( alertId != null )
			alertIdCacheMap.remove( alertId );
		else
			logger.debug( "Alert '" + alertId + " not found in alert cache map" );
		
		alertCache.remove( cacheKey );
	}
	
	void addToAlertCache( String cacheKey, Map<String,String> alertMap ) {
		String alertId = alertMap.get( "MdrElementID" );
		if ( alertId == null )
			alertId = alertMap.get( "alarm_unique_id" );
		
		if ( alertId != null )
			alertIdCacheMap.put( alertId, cacheKey );
		else
			logger.warn( "alert map missing unique alarm ID. Unable to add to alert cache map" );
		
		alertCache.put( cacheKey, alertMap);
	}
	
	String getSeverity( Map<String,String> alertMap ) {
		String severity = alertMap.get( "Severity" );
		if ( severity == null )
			severity = alertMap.get( "user_severity" );
		if ( severity == null )
			severity = alertMap.get( "severity" );
		if ( severity == null )
			severity = alertMap.get( "cust_severity" );  // Keep for backwards compatibility

		return severity;
	}
	
	void validateMap( Map<String,String> map, boolean reqHostName ) throws InvalidDataException {
		
		StringBuilder message = new StringBuilder();
		boolean isAlert;
		List<String> missing = new ArrayList<String>();
		final String[] allReqProps = { "entitytype" };
		final String[] alertReqProps = { "Summary" };
		final String[] itemReqProps = {};

		for ( int j = 0; j < allReqProps.length; ++ j ) 
			if ( map.get( allReqProps[j] ) == null )
				missing.add( allReqProps[j] );
		
		// Special processing for hostname
		if ( reqHostName && map.get( "hostname" ) == null )
			missing.add( "hostname" );
		
		if ( map.get( "entitytype" ) != null ) {
			isAlert = map.get( "entitytype" ).equalsIgnoreCase( "alert" );
		
			if ( isAlert ) {
				for ( int j = 0; j < alertReqProps.length; ++ j ) 
					if ( map.get( alertReqProps[j] ) == null )
						missing.add( alertReqProps[j] );
			
				// Special processing for Severity
				if ( map.get( "user_severity" ) == null && map.get( "severity" ) == null && map.get( "Severity" ) == null && map.get( "cust_severity" ) == null )
					missing.add( "user_severity or severity or Severity" );
				
			}
			else
				for ( int j = 0; j < itemReqProps.length; ++ j ) 
					if ( map.get( itemReqProps[j] ) == null )
						missing.add( itemReqProps[j] );

		}
		
		if ( missing.size() > 0 ) {
			message.append( "The following required properties are missing: " );
			message.append( missing.get( 0 ));
			
			for ( int j = 1; j < missing.size(); ++ j ) 
				message.append( "," + missing.get( j) );
			
			throw new InvalidDataException( message.toString() );
		}
		
	}
	
	protected Map<String,Map<String,String>> retrieveCIsFromMDR( boolean getAll ) {
		
		Map<String,Map<String,String>> allCIs = new HashMap<String,Map<String,String>>();
		
		Map<String,String> rsMap;
		int ciCnt = 0;

		IMdrResultSet rs = dataSource.getCIs( getAll );
		String key;
		
		if ( rs != null ) {
			while ( ( rsMap = rs.next()) != null ) {	
				logger.trace( "rsMap = " + rsMap.toString());

				if ( conn.isDXOI() ) {
					key = rsMap.get( "ci_unique_id" );
				}
				else {
					// Add configured ID to map for use in policy if desired
					rsMap.put( "caccid", conn.getName() );
					
					key = rsMap.get( "MdrElementID" );
				}
					
				// If no MdrElementID is explictly present, attempt to call ds.getKeyVal() on the map
				if ( key == null ) {
					key = dataSource.getKeyVal( rsMap );
					if ( key != null )
						rsMap.put( (conn.isDXOI() ? "ci_unique_id" : "MdrElementID" ), key );
				}						
					
				if ( key != null ) {
					++ciCnt;
					if ( !conn.isDXOI() )
						rsMap.put( "entitytype", "Item" );
					allCIs.put( key, rsMap );
				}
				else
					logger.warn( "key value is missing - CI not published. map = " + rsMap.toString());
						
			} // while
			rs.close();
			logger.info( "Total CI cnt = " + ciCnt );
		}
		else
			logger.warn( "No result set returned from getCIs" );
		
		return allCIs;
	}
	
	/**
	 * Check if an alert exists in the processor's Alert Cache
	 * 
	 * @param alertID - The alert key (MdrElementID) of the alert
	 * @return boolean - True if the alert exists, else false
	 */
	public boolean hasAlert( String alertID ) {
		String cacheKey = alertIdCacheMap.get( alertID );
		return ( cacheKey != null && alertCache.get( cacheKey ) != null );
	}
	
	/**
	 * "Clear" an alert by removing it from the alert cache
	 * This method is meant to be invoked by a soouthbound (inbound) 
	 * call from DXO2 indicating that the alert was cleared externally
	 * 
	 * @param alertID - The alert key (MdrElementID) of the alert
	 * @return boolean - True if the alert was found and cleared, else false
	 */
	public boolean clearAlertSB( String alertID ) {
		boolean retval = false;
		
		logger.info( "Received SB notification to clear alert '" + alertID + "'" );
		
		String cacheKey = alertIdCacheMap.get( alertID );
		if ( cacheKey != null ) {
			Map<String,String> alertMap = alertCache.get( cacheKey );
			
			if ( alertMap != null ) {
				alertCache.remove( cacheKey );
				alertIdCacheMap.remove( alertID );
				retval = true;
				logger.info( "Alert '" + alertID + "' and cache key '" + cacheKey + "' cleared from cache via remote webhook action" );
			}
			else
				logger.debug( "Key '" + cacheKey + "' not found in alert cache. Removing alarm Id '" + alertID + "' from cache map" );
		}
			
		if ( !retval )
			logger.info( "Alert '" + alertID + "' not found in alert cache" );
		
		return retval;
	}
	
	public String getConnName() {
		return conn.getName();
	}
	
	public void shutdown() {
		shutdown = true;
		if ( logger.isTraceEnabled() )
			logger.info( ConnUtils.stackTraceToString( Thread.currentThread().getStackTrace() ));
		interrupt();
	}
}
