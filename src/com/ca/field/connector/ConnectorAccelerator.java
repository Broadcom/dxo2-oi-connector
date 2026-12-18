package com.ca.field.connector;

import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.net.*;

import org.apache.log4j.*;
import org.apache.log4j.xml.DOMConfigurator;

import commonj.sdo.*;

import org.jdom2.*;
import org.jdom2.input.*;

import com.ca.usm.ucf.utils.*;
import com.ca.connector.runtime.*;
import com.ca.ucf.api.*;
import com.ca.field.connector.config.*;
import com.ca.field.connector.snmp.*;
import com.ca.field.connector.normalize.*;


/**
 * @author Jeff Morris
 * @copyright 2014-2019 CA, Inc.   All rights reserved.
 * @copyright 2019-2025 Broadcom, Inc.  All rights reserved.
 */

/*----------------------------------------------------------------------------
 * Revision History
 * 
 * 20 JUN 2014 - Rev 1.0 - Initial published version
 * 22 NOV 2014 - Rev 1.1 - Add alert GUID, SNMP listener, direct REST API support
 * 						   Delete CI Support, enhance alertkey support
 * 04 FEB 2015 - Rev 1.1.1 - Fix missing ComputerSystem with default key mappings
 * 16 FEB 2015 - Rev 1.1.2 - Support reading class key mappings from config file 
 * 						 - Fix problem re-reading CSV files
 * 						 - Fix parsing issue with '=' inside postAlert parameters
 * 13 JUL 2015 - Rev 1.1.3 - Fix issue with '&' characters appearing in URL
 * 20 APR 2016 - Rev 1.2 - Add SNMP Listener
 * 03 MAR 2017 - Rev 1.3 - Add E-mail Listener 
 * 15 MAY 2017			 - Add SSL Support
 * 04 OCT 2017 - Rev 1.3.1 - Fix to support legacy UC Syntax (i.e. <Event>)
 * 03 MAR 2019 - Rev 1.3.2 - Add support for encryption of keystore password in config file with SSL
 * 01 JUN 2020 - Rev 2.0 - Add support for OI connectivity
 * 						 - Upgrade SNMP Listener
 * 						 - Add Normalizaiton
 * 25 AUG 2020 - Rev 2.1 - Add support to forward to legacy ConnAccel		
 * 15 OCT 2021 - Rev 2.2 - Add support for legacy APM trap alerts	
 * 09 OCT 2022 - Rev 2.3 - Add external_id to alarm payload based on ci_unique_id to avoid auto-generation		
 * 15 FEB 2023 - Rev 2.3.1 - Fix CI creation to match external_id of alarm (ie. remove cohort ID and $$)	
 * 30 NOV 2023 - Rev 2.4 - Update CSV support for DX OI
 * 12 FEB 2024 - Rev 2.5 - Enhance to fully support DX OI - Initial refactor of postAlert 
 * 15 APR 2024 - Rev 2.5.1 - Add support to not include product in externalID (param = "productInId")
 * 02 MAY 2024 - Rev 2.5.2 - Fix bug processing \n and \r with Formatter
 * 07 MAY 2024 - Rev 2.5.3 - fIX bug with ColumnMap not seeing format string
 * 10 MAY 2024 - Rev 2.5.4 - Add support for postinv at the event source level 
 * 17 JUN 2024 - Rev 2.5.5 - Fix problem not setting name & host on alerts (regression from 2.5.4)
 * 10 SEP 2024 - Rev 2.5.6 - Set "evtsource" from SNMPListener for use in normalization processing
 * 15 JAN 2024 - Rev 2.6 - Add support for /runscript to execute scripts (only PowerShell for now)
 * 03 FEB 2025 - Rev 2.6.1 - Clean up ConnAccelHttpHandler to make sure to trap all exceptions
 * 06 MAR 2025 - Rev 2.6.2 - Fix ScriptRunner to support multi-word parameters (use array) 
 * 06 MAR 2025 - Rev 2.7 - Add http health check and add dump endpoint for payload testing
 * 10 APR 2025 - Rev 2.7.1 - Use Executor to add a timeout to the health check
 * 16 APR 2025 - Rev 2.8 - Add suppot for Kafka consumers
 * 12 JUN 2025 - Rev 2.8.1 - Minor mods to support PG&E Integration projects +cleanup verbose logging 
 *                         - Fix ColumnMap & Normalizer to resolve to blanks on failed pattern matches
 * 13 JUN 2025 - Rev 2.9 - Add support for TableListener base enrichment
 * 						 - Add EnrichRule support at evtsource level in Normalizer
 * 					     - Fix parsing and logging bugs with normalizer
 * 14 AUG 2025 - Rev 2.9.1 - Add support for "product" and "evtsource" tags to FilterConfig
 * 07 OCT 2025 - Rev 2.9.2 - Fix NPE mapping EnrichRule when row not found in table
 * 10 OCT 2025 - Rev 2.10 - If alertKey is passed pass it to alarm_unique_id by default (overridable)
 *                          Return alarm_unique_id in payload to client
 *                          Add ConnAccel host to alarm payload
 *                          Make ConnectorConfig dynamic using AtomicReference
 * 17 DEC 2025 - Rev 2.10.1 - Make sure NumOccur remains in the payload if present
 * 28 JAN 2026 - Rev 2.10.2 - Change useAlertKey default to false
 * 							- Add southbound sync support to http handler (clearAlertSB) 
*/

public class ConnectorAccelerator extends USMBaseConnector {

	private org.apache.log4j.Logger logger = Logger.getLogger( ConnectorAccelerator.class );
	
	// Main vars
	//List<BaseMdrProcessor> allConnectors = new ArrayList<BaseMdrProcessor>();
	List<ConnectorInstance> allConnectors = new ArrayList<ConnectorInstance>();
	List<Element> listenerCfg = new ArrayList<Element>();
	List<SummaryTransformObject> summaryTransforms = new ArrayList<SummaryTransformObject>();
	List<Transformer> attrTransformers = new ArrayList<Transformer>();
	Map<String,List<String>> userClassKeyMappings = new HashMap<String,List<String>>();
	Map<String,List<String>> defaultClassKeyMappings = new HashMap<String,List<String>>();
	SNMPConfig snmpConfig = null;
	String caHostName = "unknown";
	
	// Event Notification
	private boolean simulateIncomingEvents;
	//private Map<String,IncomingEventListener> subscriptions = null;

    private ConnectorEventSubscriptionManager connectorEvtMgr =
            new ConnectorEventSubscriptionManager();
	
	private EntityChangeSubscriptionManager changeEvtMgr = new EntityChangeSubscriptionManager();

	private boolean systemState = false;
	boolean isMockMode = false;
	boolean hasSummaryTransforms = false;
	boolean hasNormalization = false;
	
	// Config XML
	Element configRoot;

	static ConnectorAccelerator instance;
	static final int defCIPollInterval = 60, defAlertPollInterval = 3;
	
	// Logger init
	static {
		initLogger();
	}
	
	public ConnectorAccelerator() {
        logger = Logger.getLogger(getClass());
		logger.info( "Connector Accelerator Version 2.10.2" );
		instance = this;
	}
	
	static public ConnectorAccelerator getInstance() {
		return instance;
	}
		
    /**
     * Initializes a connector, based on a configuration.
     *
     * @param uuid       uniquely identifies this instance of the connector.
     * @param config     is initially created from an instance of the ConnectorConfigDesc associated
     *                   with the connector.  The config object is edited by installers, Admin UIs,
     *                   and other means.
     * @param properties are provided to the instance and are typically used by proxy client
     *                   implementations to 'connect' to the 'real' implementation (i.e., the
     *                   implementation that directly communicates with the target system.
     */
	public void initialize(UUID uuid, DataObject config, Properties properties)	throws UCFException 
	{	
		super.initialize(uuid, config, properties);
		
		logger.info("Initializing..." );
		//logger.setLevel( Level.DEBUG );

		Thread.setDefaultUncaughtExceptionHandler( new Log4jBackstop() );
		
		System.out.println( logger.getName());
		if ( properties != null )
			System.out.println( "Properties = " + properties.toString());
		
		Enumeration e = logger.getAllAppenders();
		
		while ( e.hasMoreElements()) {
			System.out.println( e.nextElement().toString());
		}

        boolean tempState = true;
        
        //JJM 2025-10-10 - Attempt to read host name 
        try {
            InetAddress localHost = InetAddress.getLocalHost();
            caHostName = localHost.getHostName();
            logger.info("Running on host: " + caHostName );
        } catch (UnknownHostException ex) {
            logger.warn("Unable to determine hostname: " + ex.getMessage());
        }
        
        // Get configuration parameters
        Map<String, String> cfgElems = KwdValuePairType.convertToMap(config);
        
        String configFileName = cfgElems.get( "configFileName" );
        if ( configFileName == null ) {
        	// Default
        	logger.info( "Connector configuration file not specified using default" );
        	configFileName = "connaccel-config.xml";
        }
        
        logger.info( "Loading config from " + configFileName );
        
        // Set default ci/alert poll intervals
        String cfgstr;
        int intval = -1;
        cfgstr = cfgElems.get( "ciPollInterval" );
        if ( cfgstr != null ) 
        	try {
        		intval = Integer.parseInt( cfgstr );
        	}
        	catch ( NumberFormatException ex ) {}
        
        if ( intval != -1 ) 
        	logger.info( "Global CI Poll Interval set to " + intval + " minutes" );
        else {
        	logger.warn( "ciPollInterval missing or invalid - using default of " + defCIPollInterval + " minutes " );
    		intval = defCIPollInterval;
        }
    	ConnectorConfig.setCIPollInterval( intval );
    	intval = -1;
        
        cfgstr = cfgElems.get( "alertPollInterval" );
        if ( cfgstr != null ) 
        	try {
        		intval = Integer.parseInt( cfgstr );
        	}
        	catch ( NumberFormatException ex ) {}
        
        if ( intval != -1 ) 
        	logger.info( "Global Alert Poll Interval set to " + intval + " minutes" );
        else {
        	logger.warn( "alertPollInterval missing or invalid - using default of " + defAlertPollInterval + " minutes " );
        	intval = defAlertPollInterval;
        }
        ConnectorConfig.setAlertPollInterval( intval );
        
        
        // Load and parse connector config
        logger.info( "Loading config from " + configFileName );
        if ( (configRoot = loadConfig( configFileName, true ) ) == null )
        	throw new UCFException( "Bad or missing config file - '" + configFileName + "': Connector Accelerator not Initialized" );
        
        /*
        // Initialize Listeners
        try {
        	tempState = initListeners();
        	logger.info( "Listeners initialized" );
        }
        catch ( InvalidConfigurationException ex ) {
        	logger.error( ex.getMessage() );
        }
        if( !tempState )
        	return;
        */
        	
        //2025-06-13 - Add Table Listener support
        // Initialize table listeners
        for ( TableListener listener : TableListener.getListeners() ) {
        	Thread t = new Thread( listener, "TableLis " + listener.getId() );
        	logger.info( "Starting thread for table listener " + listener.getId() );
        	t.start();
        }
        
        
        // Initialize all Connectors
        for ( ConnectorInstance conn : allConnectors )
        	try {
        		logger.info( "Initializing Connector " + conn.getName());
        		if ( conn.getProcessor().initialize() ) {
        			logger.info( conn.getName() + " initialized. Starting" );
        			conn.getProcessor().start();
        		}
        		else
        			tempState = false;
        		if ( !conn.getProcessor().isInitialized() )
        			logger.error( "Unable to Initialize Connector " + conn.getName() );
        	}
        	catch( NullPointerException ex ) {
        		logger.error( "Processor not found for connector" + conn.getName());
        		tempState = false;
        	}
        
        //JJM 2025-10-20 - Add config file watcher
        ConfigWatcher watcher = new ConfigWatcher( "./resources", configFileName );
        tempState = watcher.initialize();
			
        systemState = tempState;
        if ( systemState ) {
        	Thread t = new Thread( watcher, "ConfigWatcher" );
        	t.start();
        	
        	logger.info( "ConnectorAccelerator initialized" );
        }
        else
        	logger.error( "Unable to initialize - connector is not online" );

        logger.debug( "Uncaught exception handler = " + Thread.getDefaultUncaughtExceptionHandler().toString() );
        
	}
	
    public Collection<DataObject> get(DataObject selector) throws UCFException
    {
    	
		ArrayList<DataObject> retList = new ArrayList<DataObject>();
		
		Map<String,String> selectorMap = USMSiloDataFilterObjectType.convertToMap(selector);
		
		logger.debug( "get() input parms from IFW: " + selectorMap.toString());
		
		String entityType = selectorMap.get( "entitytype" );
		logger.debug( "entitytype = " + entityType );
		
		// For now we only implement entitytypes null, "Item", and "Alert".  
		// Other selector types are not implemented unless the need arises
		int size;
		for ( ConnectorInstance connector : allConnectors ) {
			if ( !connector.isInitialized() )
				logger.warn( "Connector " + connector.getName() +": Unable to process " + selectorMap.toString() + " - Connector not initialized" );
			else
				if ( connector.getType() != ConnectorType.BASE ) {
					logger.info( "Retreiving CIs from connector '" + connector.getName() + "' with entitytype = " + entityType );
					if ( entityType == null || "Alert".equals( entityType )) {
						logger.info( "Getting Alerts from " + connector.getName());
						size = retList.size();
						retList.addAll( connector.getProcessor().getAllAlerts() );
						logger.info( retList.size() - size + " Alerts returned" );
					}
					if ( entityType == null || "Item".equals( entityType )) {
						logger.info( "Getting CIs from " + connector.getName() );
						size = retList.size();
						retList.addAll( connector.getProcessor().getAllCIs() );
						logger.info( retList.size() - size + " CIs returned" );
					}
				}
				
		}

		return retList;
    }
    
    Element loadConfig( String configFileName, boolean firstTime ) {
    	Element docRoot = null;
    	Document doc = null;
    	Element retval = null;
    	
    	File configFile = new File( configFileName );
    	
    	if ( !configFile.exists() ) {
    		// Try searching the IFW resource directory
    		String resourcePath = System.getProperty( "IFW_RESOURCES" );
    		if ( resourcePath != null ) 
    			configFile = new File( resourcePath + "/resources/" + configFileName );
    	}
    	
		try {
			doc = new SAXBuilder().build( configFile );
			docRoot = doc.getRootElement();
		}
		catch (JDOMException ex) {
			logger.error( configFile + " is not well-formed XML" );
			logger.error( ex.getMessage() );
		}
		catch (IOException ex) {
			logger.error( "Unable to load config file " + ex.getMessage() );
		}
		catch (NullPointerException ex) {
			logger.error( "Root element not found in config" );
		}
		
		if ( docRoot != null ) 
			try {
				// Get listeners
				//2025-10-21 This appears to be dead code
				/*
				for ( Element elem : docRoot.getChildren( "Listener" )) 
					listenerCfg.add( elem );
				*/
				
				// Get main connectors
				//JJM 2025-10-20 - Update to support dynamic config files - different logic for initialization vs. update
				for ( Element elem : docRoot.getChildren( "Connector" )) {
					AtomicReference<ConnectorConfig> connRef = ConnectorConfig.addConnector( elem, !firstTime );
					if ( firstTime ) // Only needed when creating connector first time
					allConnectors.add( new ConnectorInstance( connRef, this ) );
				}
					
				// Initialize connector processors here as well
				if ( firstTime ) 
					for ( ConnectorInstance conn : allConnectors )
						conn.initProcessor();
				
				// Load Summary Transform Rules
				hasSummaryTransforms = loadTransformRules( docRoot.getChild( "AlertSummary" ) );
			
				// Load Normalization Rules
				hasNormalization = loadNormalizationRules( docRoot.getChild( "Normalize" ) );
				
				//2025-06-13 - Load TableListeners
				for ( Element elem : docRoot.getChildren( "TableListener" ))
					TableListener.create( elem );
				
				// Initialize default class key mappings (make this configurable eventually)
				// If no default specified simply use "hostname"
				if ( firstTime ) {
					defaultClassKeyMappings.put( "ComputerSystem", Arrays.asList( new String[]{ "hostname" } ));
					defaultClassKeyMappings.put( "Application", Arrays.asList( new String[]{ "hostname", "ProcessDistinguishingID" } ));
					defaultClassKeyMappings.put( "ApplicationSystem", Arrays.asList( new String[]{ "hostname", "ProcessDistinguishingID" } ));
					defaultClassKeyMappings.put( "Database" , Arrays.asList( new String[]{ "hostname", "DBInstanceName", "DatabaseName" } ));
					defaultClassKeyMappings.put( "DatabaseInstance", Arrays.asList( new String[]{ "hostname", "DBInstanceName" } ));
					defaultClassKeyMappings.put( "BinaryRelationship", 
					Arrays.asList( new String[]{ "SourceMdrElementID", "TargetMdrElementID" } ));
				}	
				
				// Initialize class-specific key mappings
				//userClassKeyMappings.put( "Application", Arrays.asList( new String[]{ "hostname", "appname" } ));
				Element userMapElem = docRoot.getChild( "ClassKeyMap" );
				if ( userMapElem != null )
					loadUserClassKeyMap( userMapElem );
				else
					logger.info( "No <ClassKeyMap> tag found - using default class/key mappings" );
				
				// Load SNMP Config if present
				Element snmpElem = docRoot.getChild( "SNMPConfig" );
				if ( snmpElem != null )
					snmpConfig = new SNMPConfig( snmpElem );
				
			}
			catch ( InvalidConfigurationException ex ) {
				logger.error( ex.getMessage() );
				docRoot = null;
			}
			catch ( ProcessorInitException ex ) {
				logger.error( ex.getMessage() );
				docRoot = null;;
			}
    	
		return docRoot;
    }
    
    
    boolean loadTransformRules( Element root ) throws InvalidConfigurationException {
    	if ( root == null )
    		return false;
    	
    	List<Element> rules = root.getChildren();
    	
    	//2025-10-20 - Support config reaload and avoid concurrency issues
    	List<SummaryTransformObject> newTransforms = new ArrayList<>();
    	
    	if ( rules == null || rules.size() == 0 ) 
    		return false;
    	
    	for ( Element rule : rules )
    		newTransforms.add( new SummaryTransformObject( rule ));
    	
    	summaryTransforms = newTransforms;
    	
    	return true;
    }
    
    boolean loadNormalizationRules( Element root ) throws InvalidConfigurationException {
    	if ( root == null )
    		return false;
    	
    	List<Element> rules = root.getChildren( "Transform" );
    	
    	if ( rules == null || rules.size() == 0 )
    		return false;
    	
    	List<Transformer> newTransformers = new ArrayList<>();
    	
    	for ( Element transform : rules ) 
    		newTransformers.add( new Transformer( transform ));
    		
    	attrTransformers = newTransformers;
    	
    	return true;	
    }

    void loadUserClassKeyMap( Element root ) {
    	List<Element> mappings = root.getChildren( "ClassKey" );
    	
    	String keyStr, className;
    	for ( Element keyMap : mappings ) {
    		
    		className = keyMap.getAttributeValue( "class" );
    		keyStr = keyMap.getAttributeValue( "keys" );
    		
    		if ( keyStr == null )
    			logger.error( "'keys' attribute missing for ClassKey" );
    		else if ( className == null )
    			logger.error( "'class' attribute missing for ClassKey" );
    		else {
    			List<String> keyList = Arrays.asList( keyStr.split( "," ));
    			userClassKeyMappings.put( className, keyList );
    		}
    	}
    	
    }
    
    public String normalizeSummary( String summaryTxt ) {
    	String newSummary = null;
    	SummaryTransformObject trans;
    	
    	Iterator<SummaryTransformObject> iter = summaryTransforms.iterator();
    	
    	logger.debug( "Normalizing Summary Text '" + summaryTxt + "'" );
    	
    	while ( newSummary == null && iter.hasNext() ) {
    		trans = iter.next();
    		newSummary = trans.transform( summaryTxt );
    	}
    	
    	// If newSummary is null (meaning no matches) return original text
    	if ( newSummary == null ) {
    		logger.debug( "No matching transform rules found " );
    		return summaryTxt;
    	}
    	else
    	{
    		logger.debug( "Normalized as '" + newSummary + "'" );
    		return newSummary;
    	}
    }
    
    public void normalize( Map<String,String> map ) {
    	if ( hasNormalization ) {
    		logger.debug( "Attempting normalization" );
    		for ( Transformer trans : attrTransformers )
    			trans.transform( map );
    	}
    }
    
	public List<String> getUserClassKeys( String className ) {
		return userClassKeyMappings.get( className ) ;
	}
	
	public List<String> getDefaultClassKeys( String className ) {
		return defaultClassKeyMappings.get( className );
	}
	
	public SNMPConfig getSnmpConfig() {
		return snmpConfig;
	}

	public String getHostName() {
		return caHostName;
	}
    
	Collection<DataObject> extractValues( Collection<HashMap<String,String>> cis ) {
		List<DataObject> retList = new ArrayList<DataObject>();
		
		for ( HashMap<String,String> map : cis ) 
			try {
				retList.add( USMSiloDataObjectType.extractFromMap( map ));
			}
			catch ( InvalidParameterException ex ) {
				logger.warn( "CI rejected due to InvalidParameter Exception, Map data = " + map.toString() );
			}
			
		return retList;
	}
	
	public synchronized void publishToDXOI( Map<String,String> alertMap, Map<String,String> ciMap ) {
		// Updates to publish to DXOI - Translation from SOI USM format to DX OI format is also performed
		
	}
	
	
	public synchronized void publishChanges( Collection<Map<String,String>> updates ) {
		
		//EntityChangeSubscriptionManager changeEvtMgr = conn.getChgEvtMgr();
		
		String publishAction;
		int goodCnt = 0, errCnt = 0;
		
		for ( Map<String,String> map : updates ) {
			publishAction = map.get( "publishAction" );
			if ( publishAction == null )
				publishAction = "ADD";
		
			logger.debug( "Publishing " + publishAction + " for " + map.get( "MdrElementID" ));
			logger.trace( "Map : " + map );
			
			try {
				if(publishAction.equals("ADD")) {
					logger.trace( "Action = ADD" );
					DataObject dob = USMSiloDataObjectType.extractFromMap( map );					
					changeEvtMgr.entityCreated(dob);
				}
				else if(publishAction.equals("DELETE")) {
					logger.trace( "Action = DELETE" );
					DataObject dob = USMSiloDataObjectType.extractFromMap( map );
					changeEvtMgr.entityDeleted(dob);
				}
				else if(publishAction.equals("UPDATE")) {
					logger.trace( "Action = UPDATE" );
					DataObject dob = USMSiloDataObjectType.extractFromMap( map );					
					changeEvtMgr.entityUpdated(dob, null);
				}
				++goodCnt;
			} 
			catch (InvalidParameterException e) {
				++errCnt;
				logger.warn( "Alert rejected due to InvalidParameter Exception, Map data = " + map.toString() );
			}
		}
		
		logger.info( "publishChanges: " + goodCnt + " updates, " + errCnt + " errors" );
	
	} // publishChanges

	//JJM - Legacy SOI code - comment out for now - remove eventually
	/*
	public DataObject update(DataObject newValue) throws UCFException {
		Map<String,String> objMap = USMSiloDataObjectType.convertToMap( newValue );
		
		logger.info( "Update received from SOI - map: " + objMap.toString());
		
		if ( "true".equalsIgnoreCase( objMap.get( "IsCleared" ))) {
			// Get MdrElementID of alert
			String alertID = objMap.get( "alarmID" );
			if ( alertID != null ) {
				// Clear alert from processor's alert cache
				IMdrProcessor proc;
				boolean found = false;
				for ( ConnectorInstance conn : allConnectors ) {
					proc = conn.getProcessor();
					if ( proc != null && proc.hasAlert( alertID )) {
						found = true;
						if ( !proc.clearAlertSB( alertID ) ) 
							logger.error( "Error attempting to clear alert " + alertID );
					}	
				}
				if ( !found )
					logger.warn( "Alert " + alertID + " not found in cache" );
			}
			else
				logger.error( "AlertID missing from map:" + objMap.toString() );
		}
		
		return newValue;
	}

	public void delete(DataObject newValue) throws UCFException {
		Map<String,String> objMap = USMSiloDataObjectType.convertToMap( newValue );
		
		logger.info( "Delete received from SOI - map: " + objMap.toString());
		
	}
	*/
	
    public Enumeration<DataObject> enumerate(DataObject selector, UUID enumID) throws UCFException
    {
        // if possible, this should be implemented todo paged fetches from the
        // actual
        // silo (instead of fetching everything then looping)

    	// JJM - copied from other connector - no idea how this method ever gets called or what it's purpose is
        Vector<DataObject> results = new Vector<DataObject>();
        results.addAll(get(selector));
        return results.elements();
    }

	@Override
	public void discover(DataObject arg0) throws UCFException {
		// TODO Auto-generated method stub
	}

	 /*
     * As enumeration returns the whole result set currently, this does nothing
     * 
     * @see com.ca.connector.runtime.EntityManager#closeEnumeration(java.util.UUID)
     */
    public void closeEnumeration(UUID enumID) throws UCFException
    {
    }

	public boolean isSystemUp() throws UCFException 
	{
		return systemState;
	}
	
	public boolean hasTransforms() {
		return hasSummaryTransforms;
	}
	
	public boolean hasNormalization() {
		return hasNormalization;
	}
	
	public void restart() throws UCFException 
	{
	}
	
	public void shutdown() 
	{
		logger.info( "Shutdown signal received" );

		if ( allConnectors != null )
	        for ( ConnectorInstance conn : allConnectors )
        		if ( conn.getProcessor() != null && conn.getProcessor().isInitialized ) {
	        		logger.info( "Shutting down connector: " + conn.getName());
        			conn.getProcessor().shutdown();
        		}
		
		systemState = false;
	}
	
	/* (non-Javadoc)
	 * @see com.ca.connector.runtime.ConnectorEventPublisher#getEarliestAvailableBookmark()
	 */
	@Override
	public Object getEarliestAvailableBookmark() throws UCFException {
		// TODO Auto-generated method stub
		return null;
	}

	/* (non-Javadoc)
	 * @see com.ca.connector.runtime.ConnectorEventPublisher#subscribeToEvents(java.lang.String, commonj.sdo.DataObject, com.ca.connector.runtime.ConnectorEventSubscriber)
	 */
	@Override
	public String subscribeToEvents(String arg0, DataObject arg1,
			ConnectorEventSubscriber arg2) throws UCFException {
		// TODO Auto-generated method stub
		return null;
	}

	/* (non-Javadoc)
	 * @see com.ca.connector.runtime.ConnectorEventPublisher#subscribeToEvents(java.lang.String, commonj.sdo.DataObject, java.lang.Object, com.ca.connector.runtime.ConnectorEventSubscriber)
	 */
	@Override
	public String subscribeToEvents(String arg0, DataObject arg1, Object arg2,
			ConnectorEventSubscriber arg3) throws UCFException {
		// TODO Auto-generated method stub
		return null;
	}

	/* (non-Javadoc)
	 * @see com.ca.connector.runtime.ConnectorEventPublisher#unsubscribeFromEvents(java.lang.String)
	 */
	@Override
	public void unsubscribeFromEvents(String arg0) throws UCFException {
		// TODO Auto-generated method stub

	}

	/* (non-Javadoc)
	 * @see com.ca.connector.runtime.EntityChangePublisher#subscribeToChanges(commonj.sdo.DataObject, com.ca.connector.runtime.EntityChangeSubscriber)
	 */
	@Override
	public String subscribeToChanges(DataObject selector,
			EntityChangeSubscriber subscriber) throws UCFException {

		String subscriptionID = changeEvtMgr.addSubscription(selector,subscriber);
		
		logger.info( "Added change subscription for " + subscriber );
		
		// Don't know that we need this
		/*
		final Map<String,String> selectorMap = USMSiloDataFilterObjectType.convertToMap(selector);
		
		IncomingEventListener entityChangeListener = new IncomingEventListener(selectorMap);
		subscriptions.put(subscriptionID, entityChangeListener);		
		entityChangeListener.start();
		*/
	
		return subscriptionID;
	}

	/* (non-Javadoc)
	 * @see com.ca.connector.runtime.EntityChangePublisher#unsubscribeFromChanges(java.lang.String)
	 */
	@Override
	public void unsubscribeFromChanges(String subscriptionID) throws UCFException {
		changeEvtMgr.dropSubscription(subscriptionID);
		/*
		if(subscriptions.containsKey(subscriptionID)) {
			((IncomingEventListener)subscriptions.get(subscriptionID)).shutdown();			
		}
		*/
	}
	
	
	
	 // Sets up log4j logging for this class
    public static void initLogger()
    {
        String configurationFileBase = System.getProperty("IFW_RESOURCES");
        System.out.println( "configurationFileBase = " + configurationFileBase );
        if (configurationFileBase == null)
        	configurationFileBase = ".";
        
        String filePath = configurationFileBase + "/resources/ConnAccel_log4j.xml";
        
        File configFile = new File( filePath );
        if ( !configFile.exists() ) {
        	filePath = configurationFileBase + "/resources/Configurations/log4j/ConnAccel_log4j.xml";
        	configFile = new File( filePath );
        }
        
        if ( configFile.exists() )
        {
            //DOMConfigurator.configureAndWatch(configurationFileBase + File.separator + "resources" + File.separator + "Configurations"
            //                                 + File.separator + "log4j" + File.separator + "ConnAccel_log4j.xml", 30000);
            
        	DOMConfigurator.configureAndWatch( filePath, 60000 );
        }

    }	

    public static void main(String args[]) throws UCFException {
    	// instantiate connector
    	System.setProperty( "IFW_RESOURCES", "." );
        ConnectorAccelerator conn = new ConnectorAccelerator();

        try
            {

            // initialize and configure
            Map<String, String> cfgElements = new HashMap<String, String>();
            cfgElements.put("configFileName", "resources/connaccel-config.xml");
            if ( args.length > 0 )
            	cfgElements.put( "configFileName", args[0] );
            
            DataObject cfg = KwdValuePairType.extractFromMap(cfgElements);
            conn.initialize(UUID.randomUUID(), cfg, null); 
            
            int cnt = 0;
            while ( !conn.isSystemUp() && cnt < 6 )
	            try { 
	            	Thread.sleep( 5000 );
	            	++cnt;
	            }
	            catch ( InterruptedException ex ) {}
	        
            if ( conn.isSystemUp() ) {
	           // Collection<DataObject> ciList = conn.get( null );
            	Collection<DataObject> ciList = null;
	            
	            cnt = 0;
	            Map<String,String> map;
	            /*
	            if ( ciList != null )
		            for ( DataObject ci : ciList ) {
		            	map = USMSiloDataObjectType.convertToMap( ci );
		            	System.out.println( "CI #" + ++cnt + map.toString() );
		            	            	
		            }
	            */
	            try {
	            	Thread.sleep( 5000 );
	            }
	            catch ( InterruptedException ex ) {}
            }
            else
            	System.out.println( "Connector not successfully initialized - isSystemUp is false" );
        }
       
        catch (Exception ex) {
        	ex.printStackTrace();
        }
        
        while ( conn.isSystemUp() ) {
        	System.out.println( new java.util.Date() + ": Heartbeat" );
        	try {
        		Thread.sleep( 30000 );
        	}
        	catch (InterruptedException ex) {}
        }
        
        System.out.println( "Shut down" );
                

    } // main
	
} // end GenericConnector
