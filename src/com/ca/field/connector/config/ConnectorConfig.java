package com.ca.field.connector.config;

import java.io.File;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import org.apache.log4j.*;

import org.jdom2.*;

import com.ca.field.connector.*;
import com.ca.field.connector.data.*;
import com.ca.field.connector.normalize.*;
import com.broadcom.aiops.dxoi.connect.*;
import com.broadcom.aiops.field.utils.*;

public class ConnectorConfig {
	ConnectorType connType;
	String id;
	int ciPollInterval, alertPollInterval;
	String mdrProduct = "CA:77001";
	boolean isMockMode = false;
	boolean isDXOI = false;
	boolean jarvisInv = false;
	boolean postInv;
	String mockDataDir = ".";
	
	private List<Normalizer> allNormalizers = new ArrayList<Normalizer>();
	private Map<String,Normalizer> globalNormalizers = new HashMap<String,Normalizer>();  // Map indexed by evtSource for Normalizers with name="GLOBAL"
	
	Map<String,String> params = new HashMap<String,String>();
	List<Element> listeners = new ArrayList<Element>();
	Class processorClass = BaseMdrProcessor.class;
	Map<QueryType,Element> allScripts = new HashMap<QueryType,Element>();
	Map<QueryType,QueryObject> queryObjs = new HashMap<QueryType,QueryObject>();
	Map<String,String> columnMap = new HashMap<String,String>();
	List<ColumnMap> columnMaps = new ArrayList<ColumnMap>();
	Map<String,String> defaultVals = new HashMap<String,String>();
	List<ValueMap> valueMaps = new ArrayList<ValueMap>();
	List<FilterConfig> filters = new ArrayList<FilterConfig>();
	Map<String,String> arrayCols = new HashMap<String,String>();
	List<EnrichRule> enrichRules = new ArrayList<EnrichRule>();
	
	String scriptPath;
	String apiEndpoint, tasEndpoint, cohortID, tasKey;
	String forwardEndpoint;
	int ttlDays;
	boolean postok = true, forwardok = false;
	
	static final String defaultScriptPath = System.getProperty("IFW_RESOURCES") + "/resources/scripts";
	
	static int defCIPollInterval, defAlertPollInterval;
	
	static Logger logger = Logger.getLogger(ConnectorConfig.class);
	
	//static HashMap<String,ConnectorConfig> allConnectors = new HashMap<String,ConnectorConfig>(); 
	static Map<String,AtomicReference<ConnectorConfig>> allConnectors = new ConcurrentHashMap<>(); 
	
	public ConnectorConfig( ConnectorType _type, String _id, int _ciInterval, int _alertInterval ) {
		connType = _type;
		id = _id;
		ciPollInterval = _ciInterval;
		alertPollInterval = _alertInterval;
	}

	public static AtomicReference<ConnectorConfig> addConnector( Element elem, boolean updateOnly ) 
		throws InvalidConfigurationException {
		
		ConnectorConfig newConn = null;
		
		int ciInterval, alertInterval;
		ConnectorConfig cfg;
		String connID;
		ConnectorType connType;
		
		connID = elem.getAttributeValue( "id" );
		if ( connID == null )
			throw new InvalidConfigurationException( "Invalid connector config - missing 'id'");
		
		// First validate connector type
		connType = ConnectorType.extractType( elem.getAttributeValue( "type" ));
		if ( connType == null )
			throw new InvalidConfigurationException( "Connector type missing or invalid for connector '" + connID + 
					"'. Valid types are 'file', 'script', 'db', 'Java'" );
		
		String cfgstr;
		ciInterval = defCIPollInterval;
		alertInterval = defAlertPollInterval;
		try {
			cfgstr = elem.getAttributeValue( "ciPollInterval" );
			if ( cfgstr != null )
				ciInterval = Integer.parseInt( cfgstr );
				
		}
		catch ( Exception  ex ) {
			// Keep default but warn of problem
			logger.warn( "ciPollInterval invalid in config file" );
		}
		try {
			cfgstr = elem.getAttributeValue( "alertPollInterval" );
			if ( cfgstr != null )
				alertInterval = Integer.parseInt( cfgstr );
		}	
		catch ( Exception  ex ) {
			// Keep default but warn of problem
			logger.warn( "alertPollInterval invalid in config file" );
		}
		
		//JJM 2025-10-15 - Modify to use AtomicReference to support dynamic updating of config
		newConn = new ConnectorConfig( connType, connID, ciInterval, alertInterval );
		AtomicReference<ConnectorConfig> connRef = null; 
		
		// Parse config by type
		if ( !newConn.parseConfig( elem, connRef ))
			newConn = null;
		else {
			if ( !updateOnly ) {
				// Create new connector
				connRef = new AtomicReference( newConn );
				logger.info( "Configured connector '" + connID + "' of type '" + connType + "' - CI poll interval = " + ciInterval 
						 + ", Alert Interval = " + alertInterval + " minutes" );
			
				allConnectors.putIfAbsent( connID, connRef );
			}
			else {
				// Update existing connector
				connRef = allConnectors.get( connID );
				if ( connRef == null )
					throw new InvalidConfigurationException( "Error updatding connector '" + connID + "' - not found" );
				else
					// Update atomic reference
					connRef.set( newConn );
			}
		}

		return connRef;
		
	} // end addConnectors
	
	public static void setCIPollInterval( int value ) {
		defCIPollInterval = value;
		logger.debug( "Default CI Poll Interval = " + value );
	}
	
	public static void setAlertPollInterval( int value ) {
		defAlertPollInterval = value;
		logger.debug( "Default Alert Poll Interval = " + value );
	}	

	boolean parseConfig( Element elem, AtomicReference<ConnectorConfig> connRef ) throws InvalidConfigurationException {
		boolean retval = false;
		
		// Check/config mockMode
		if ( "true".equalsIgnoreCase( elem.getAttributeValue( "mockData" ))) {
			isMockMode = true;
			mockDataDir = elem.getAttributeValue( "mockDataDir", "." );
		}
		logger.info( "mockMode = " + isMockMode );

		if ( isMockMode && !(( new File( mockDataDir )).exists()) )
			throw new InvalidConfigurationException( "Mock Data Directory '" + mockDataDir + "' does not exist", this );
		
		// Get listeners
		for ( Element listener : elem.getChildren( "Listener" )) 
			listeners.add( listener );
		
		// Get vs
		for ( Element filterConfig : elem.getChildren( "Filter" ))
			filters.add( new FilterConfig( filterConfig ));
		logger.info( filters.size() + " filters loaded" );
		
		// Check for DX OI
		Element dest = elem.getChild( "Destination" );
		if ( dest != null ) {
			String destProd = dest.getAttributeValue( "product" );
			if ( destProd != null && destProd.equalsIgnoreCase( "dxoi" ) )
				isDXOI = true;

			forwardEndpoint = dest.getAttributeValue( "forward_endpoint" );
			String forward = dest.getAttributeValue( "forwarding" );
			forwardok = ( forward != null && forward.equalsIgnoreCase( "on" ));
		}
		
		if ( isDXOI ) {
			logger.info( "Loading DX OI Config" );
			
			Element oiData = elem.getChild( "DXOIConnect" );
			if ( oiData == null )
				throw new InvalidConfigurationException( "Product DX OI selected but DXOIConnect tag missing" );
			
			apiEndpoint = oiData.getAttributeValue( "api_endpoint" );
			tasEndpoint = oiData.getAttributeValue( "tas_endpoint" );
			cohortID = oiData.getAttributeValue( "cohort_id" );
			tasKey = oiData.getAttributeValue( "taskey" );
			
			try { 
				ttlDays = Integer.parseInt( oiData.getAttributeValue( "ttldays" ));
			}
			catch (Exception ex ) {
				ttlDays = 30;
			}
			String postokStr = oiData.getAttributeValue( "postok" );
			if ( postokStr != null && postokStr.equalsIgnoreCase( "false" )) 
				postok = false;
			OIUtils.setPostOk( postok );
			String jarvisInvStr = oiData.getAttributeValue( "jarvisinv" );
			jarvisInv = ( jarvisInvStr != null && jarvisInvStr.equalsIgnoreCase( "true" ) );
			String postInvStr = oiData.getAttributeValue( "postinv", "true" );
			postInv = postInvStr.equalsIgnoreCase( "true" );
			
			if ( apiEndpoint == null || tasEndpoint == null || cohortID == null || tasKey == null )
				throw new InvalidConfigurationException( "DXOIConnect data invalid - required attributes are api_endpoint, tas_endpoint, cohort_id, taskey" );
				
			if ( postok ) {
				// Test OI Connectivity
				logger.info( "Testing connection to DX OI" );
				TASConnection tasconn = new TASConnection( tasEndpoint, cohortID );
				tasconn.setToken( tasKey );
				
				if ( !tasconn.testConnect() )
					throw new InvalidConfigurationException( "Unable to connect to DX OI TAS at " + tasEndpoint );
				
				JarvisConnection jarvisconn = new JarvisConnection( apiEndpoint, cohortID );
				//if ( !jarvisconn.testConnect() )
				//	throw new InvalidConfigurationException( "Unable to connect to DX OI API at " + apiEndpoint );
				
				logger.info( "DX OI Connect Successful" );
			}
		}
		
		Element paramData = elem.getChild( "Params" );
		
		if ( paramData != null ) 
			for ( Attribute attr : paramData.getAttributes() )
				params.put( attr.getName(), attr.getValue() );

		// Default values
		for ( Element defentry : elem.getChildren( "Default" )) 
			validateDefault( defentry );
		
		// Column/attribute map
		for ( Element column : elem.getChildren( "ColumnMap" )) {
			//validateColumn( column );
			ColumnMap columnMap = new ColumnMap( column );
			columnMaps.add( columnMap );
			if ( columnMap.isArray ) 
				arrayCols.put( columnMap.getToCol(), columnMap.getArrayDelim());
		}
		
		// ValueMaps
		for ( Element valuemap : elem.getChildren( "ValueMap" )) 
			validateValueMap( valuemap );

		// Parse Normalizers
		for ( Element normElem : elem.getChildren( "Normalize" ))  
			allNormalizers.add( new Normalizer( this, normElem) );

		
		logger.info( allNormalizers.size() + " normalizers added" );
		
		
		//Type Specific config parsing
		switch( connType ) {
			case DB:
				List<Element> queryElems = elem.getChildren( "Query" );
				if ( queryElems == null || queryElems.size() == 0 )
					throw new InvalidConfigurationException( "Missing queries", this );
				
				for ( Element queryElem : queryElems ) 
					validateQuery( queryElem );
				
				QueryObject qInit;
				qInit = queryObjs.get( QueryType.CI_INITIAL );
				if ( qInit == null )
					throw new InvalidConfigurationException( "Missing query CIInitial", this );
			
				QueryObject qobj;
				qobj = queryObjs.get( QueryType.CI_UPDATE );
				if ( qobj == null )
					queryObjs.put( QueryType.CI_UPDATE, qInit );
				
				qInit = queryObjs.get( QueryType.ALERT_INITIAL );
				if ( qInit != null ) {
					//throw new InvalidConfigurationException( "Missing query AlertInitial", this );
				
					qobj = queryObjs.get( QueryType.ALERT_UPDATE );
					if ( qobj == null )
						queryObjs.put( QueryType.ALERT_UPDATE, qInit );
				}
				
				break;
			case BASE:
				break;
			case FILE:
				validateFormat( elem.getAttributeValue( "format" ));
				validateFile( elem, "cipath" );
				//validateFile( elem, "alertpath" );  // Not Required
				break;
			case CMD:
				validateFormat( elem.getAttributeValue( "format" ));
				scriptPath = elem.getAttributeValue( "path" );
				if ( scriptPath == null )
					scriptPath = defaultScriptPath;

				List<Element> scriptElems = elem.getChildren( "Script" );
				if ( scriptElems == null || scriptElems.size() == 0 )
					throw new InvalidConfigurationException( "Missing Script configuration(s)", this );
				
				for ( Element scriptElem: scriptElems ) 
					validateScript( scriptElem );

				if ( allScripts.get( QueryType.CI_INITIAL ) == null )
					throw new InvalidConfigurationException( "Missing Script configuration for " + QueryType.CI_INITIAL, this );
				break;
			case JAVA:
				validateClass( elem );
				break;
		}
				
			
		return true;
	}
	
	void validateFormat( String formatStr ) throws InvalidConfigurationException {
		
		FormatType type = null;
		if ( formatStr != null ) {
			type = FormatType.extractType( formatStr );
		}
		
		if ( type == null )
			throw new InvalidConfigurationException( "'format' is missing or invalid", this, "xml, csv, namevalue" );
		
		params.put( "format", formatStr );
	}
	
	void validateCommand( String cmdStr ) throws InvalidConfigurationException { 
		
		if ( cmdStr == null ) 
			throw new InvalidConfigurationException( "'cicmd' is missing or invalid", this );
/*
		else
			params.put( "command", cmdStr );
*/
		
	}
	
	void validateFile( Element elem, String attrName ) throws InvalidConfigurationException {
		
		String fileName = elem.getAttributeValue( attrName );
		
		if ( fileName == null )
			throw new InvalidConfigurationException( "'" + attrName + "' is missing", this );
		
		File file = new File( fileName );
		
		if ( !file.exists() )
			throw new InvalidConfigurationException( "File '" + fileName + "' does not exist", this) ;
		
		params.put( attrName, fileName );
	}
	
	void validateQuery( Element queryElem ) throws InvalidConfigurationException {
		
		// Validate type
		QueryType qType = null;
		String queryTypeStr = queryElem.getAttributeValue( "type" );
		if ( queryTypeStr != null ) 
			qType = QueryType.extractType( queryTypeStr );
		
		if ( qType == null )
			throw new InvalidConfigurationException( "Query type missing or invalid", this );
		
		// Set Query String
		String queryStr = queryElem.getAttributeValue( "querystr" );
		if ( queryStr == null )
			throw new InvalidConfigurationException( "Query entry missing attribute 'querystr'" );
		
		// Validate ColumnMap
		Map<String,String> colMap = parseColumnMap( queryElem, false );
		
		QueryObject qobj = new QueryObject( queryStr );
		if ( colMap != null )
			qobj.setColumnMap( colMap );
		
		// Add to all query objects
		queryObjs.put( qType, qobj );
		logger.info( "Adding " + qType + " query for connector " + id );
			
	}
	
	void validateScript( Element scriptElem ) {
		// Validate type
		QueryType qType = null;
		String queryTypeStr = scriptElem.getAttributeValue( "type" );
		if ( queryTypeStr != null ) 
			qType = QueryType.extractType( queryTypeStr );
		
		if ( qType == null )
			throw new InvalidConfigurationException( "Query type missing or invalid", this );
		
		// Set Query String
		String command = scriptElem.getAttributeValue( "command" );
		if ( command == null )
			throw new InvalidConfigurationException( "Script element " + qType + " missing attribute 'command'" );

		String script = scriptElem.getAttributeValue( "script" );
		if ( script == null )
			throw new InvalidConfigurationException( "Script element " + qType + " missing attribute 'script'" );

		File file = new File( scriptPath + "/" + script );
		if ( !file.exists() )
			throw new InvalidConfigurationException( "Script " + file + " does not exist " );
		
		// Add to all query objects
		allScripts.put( qType, scriptElem );
		logger.info( "Adding " + qType + " script for connector " + id );
		
	}
	
	void validateClass( Element elem ) {
		
		Element classElem = elem.getChild( "Class" ) ;
		if ( classElem == null )
			throw new InvalidConfigurationException( "Missing 'Class' tag", this );
		
		String fullName;
		String className = classElem.getAttributeValue( "name" );
		
		if ( className == null )
			throw new InvalidConfigurationException( "Class 'name' attribute missing", this );
		
		if ( className.equals( "AutoSys"))
			fullName = "com.ca.field.connector.autosys.AutoSysProcessor";
		else
			fullName = className;
	
		try {
			processorClass = Class.forName( fullName );
		}
		catch (ClassNotFoundException ex) {
			throw new InvalidConfigurationException( "The class \"" + fullName + "\" was not found in the classpath", this );
		}
		
	}

	void validateColumn( Element column ) {
		String from = column.getAttributeValue( "from" );
		String to = column.getAttributeValue( "to" );
		logger.debug( column.toString() );
		
		if ( from == null || to == null ) {
			throw new InvalidConfigurationException( "Invalid ColumnMap entry - missing 'from' or 'to'", this );
		}
		
		columnMap.put( from, to );
	}
	
	void validateDefault( Element defentry ) {
		String attr = defentry.getAttributeValue( "attr" );
		String value = defentry.getAttributeValue( "value" );
		
		if ( attr == null || value == null )
			throw new InvalidConfigurationException( "Invalid Default entry - missing 'attr' or 'value'", this );
		
		defaultVals.put( attr, value );
		logger.debug( "Default " + attr + " = " + value );
	}
	
	void validateValueMap( Element valMap ) {
		String inCol = valMap.getAttributeValue( "input" );
		String outCol = valMap.getAttributeValue( "output" );
		
		if ( inCol == null || outCol == null ) 
			throw new InvalidConfigurationException( "Invalid ValueMap entry - missing 'input' or 'outout'", this );
		
		List<Element> valMapEntries = valMap.getChildren( "mapentry" );
		if ( valMapEntries == null )
			throw new InvalidConfigurationException( "ValueMap missing mapentry entries for " + inCol, this );
		
		valueMaps.add( new ValueMap( inCol, outCol, valMapEntries ) );
		logger.info( "Added ValueMap for " + inCol + " to " + outCol );
		
	}
	
	public Map<String,String> parseColumnMap( Element elem, boolean isRequired ) {
		
		Element colMapElem = elem.getChild( "ColumnMap" );
		Map<String,String> colMap = null;
		String mapin, mapout;
		
		if ( colMapElem == null ) {
			if ( isRequired )
				throw new InvalidConfigurationException( "Missing ColumnMap", this );
		}
		else {
			colMap = new HashMap<String,String>();
			for ( Element colElem : colMapElem.getChildren( "Column" ) ) {
				mapin = colElem.getAttributeValue( "mapin" );
				mapout = colElem.getAttributeValue( "mapout" );
				
				if ( mapin == null || mapout == null ) 
					throw new InvalidConfigurationException( "mapin or mapout missing in ColumnMap", this );
				
				colMap.put( mapin.toUpperCase(), mapout.toUpperCase() );
			}
		}		
			
		return colMap;
	}
	
	public void normalize( String evtSource, Map<String,String> map, Set<String> mappedAttrs, BooleanRef useAlertKeyRef ) {

		logger.debug( "Processing normalization for event source - " + evtSource );
		
		// First get global Normalizer for the event source
		Normalizer globalNorm = globalNormalizers.get( evtSource );
		if ( globalNorm != null ) {
			logger.debug( "Processing global normalization for " + evtSource );
			globalNorm.normalize( map, mappedAttrs, useAlertKeyRef );
			if ( logger.isTraceEnabled() )
				logger.trace( "Map after global normalization: " + map.toString() );
		}
		
		Normalizer norm = matchNormalizer( evtSource, map );
		if ( norm != null ) {
			logger.debug( "Processing rule specific normalization for " + norm.getName() );
			norm.normalize( map, mappedAttrs, useAlertKeyRef );
			if ( logger.isTraceEnabled() ) 
				logger.trace( "Map after rule-specific normalization: " + map.toString() );
		}
		else
			logger.trace( "No type-specific rules matched" );
		
	}

	
	private Normalizer matchNormalizer( String evtSource, Map<String,String> map ) {
		Normalizer retval = null;
		
		//2025-06-15 - Fix broken logic for multiple match rules in one normalizer
		for ( Normalizer norm : getAllNormalizers() ) {
			if ( norm.matches( evtSource, map ) ) { 
				retval = norm;
				break;
			}
		}
		
		return retval;
	}

	public Boolean doPostInv( String evtSource ) {
		Boolean postInv = null;
		
		Normalizer globalNorm = globalNormalizers.get( evtSource );
		if ( globalNorm != null )
			postInv = globalNorm.doPostInv();
		
		return postInv;
	}
	
	public boolean excludeByFilter( Map<String,String> map ) {		
		boolean retVal = false;
		
		logger.debug( "Checking " + filters.size() + " for exclusion" );
		
		// Look for match - stop when found
		for ( FilterConfig filter : filters ) {
			if ( filter.isExcluded( map )) {
				retVal = true;
				break;
			}
		}
		
		return retVal;
	}
	
	public static void checkAttributes( Element elem, String[] attrlist ) {
		if ( elem == null )
			throw new InvalidConfigurationException( "checkAttributes passed null element" );
		
		for ( String attr : attrlist) 
			if ( elem.getAttributeValue( attr ) == null )
				throw new InvalidConfigurationException( elem.getName() + " missing attribute '" + attr + "'" );
	}
	
	public boolean isMockMode() {
		return isMockMode;
	}
	
	public List<Normalizer> getAllNormalizers() {
		return allNormalizers;
	}
	
	public boolean isDXOI() {
		return isDXOI;
	}
	
	public ConnectorType getType() {
		return connType;
	}
	
	public Map<String,String> getParams() {
		return params;
	}
	
	public boolean prodInId() {
		return Utils.parseBoolean( params.get( "productInId" ), true );
	}
	
	//JJM 2025-10-15 - Modify to use AtomicReference
	public static ConnectorConfig find( String _id ) {
		AtomicReference<ConnectorConfig> ref = allConnectors.get( _id );
		if ( ref == null )
			return null;
		else
			return ref.get();
	}
	
	public int getCIPollInterval() {
		return ciPollInterval;
	}
	
	public int getAlertPollInterval() {
		return alertPollInterval;
	}
	
	public String get( String configAttr ) {
		return params.get( configAttr );
	}
	
	public QueryObject getQueryObject( String type ) {
		return queryObjs.get( QueryType.extractType( type ));
	}
	
	public QueryObject getQueryObject( QueryType type ) {
		return queryObjs.get( type );
	}
	
	public Collection<QueryObject> getQueryObjects() {
		return queryObjs.values();
	}
	
	public int getTtlDays() {
		return ttlDays;
	}
	
	public String getScriptCmd( QueryType type ) {
		String retval = null;
		
		Element scriptElem = allScripts.get( type );
		
		// This code assumes that the attributes in the Element have already been validated
		if ( scriptElem != null ) 
			retval = scriptElem.getAttributeValue( "command" ) + " " + scriptPath + "/" + 
					 scriptElem.getAttributeValue( "script" );
		
		return retval;
	}
	
	/*
	public Map<String,String> getColumnMap() {
		return columnMap;
	}
	*/
	
	public List<ColumnMap> getColumnMaps() {
		return columnMaps;
	}
	
	public List<ValueMap> getValueMaps() {
		return valueMaps;
	}
	
	public String translateColumn( String fromCol ) {
		String toCol = columnMap.get( fromCol );
		
		if ( toCol == null )
			return fromCol;
		else
			return toCol;
	}
	
	public Map<String,String> translateMap( Map<String,String> inMap ) {
		Map<String,String> outMap = new HashMap<String,String>();

		// Start with defaults
		outMap.putAll( defaultVals );
		
		// Apply column maps
		logger.debug( "translateMap: inMap = " + inMap.toString());
		
		for ( ColumnMap colMap : columnMaps )
			colMap.applyColumnMap( inMap, outMap); 

		// Special processing for key column
		String keyColName = get( "keyColName" );
		if ( keyColName != null ) {
			String[] keyCols = keyColName.split( ",");
			StringBuilder sb = new StringBuilder();
			sb.append( outMap.get( keyCols[0] ) );
			for ( int j = 1; j < keyCols.length; ++ j )
				sb.append( ":" + outMap.get( keyCols[j] ) );
			outMap.put( ( isDXOI() ? "ci_unique_id" : "MdrElementID" ), sb.toString() );
		}

		// Apply Value Maps
		for ( ValueMap valueMap : valueMaps )
			valueMap.applyMap( inMap, outMap );		
		
		return outMap;
	}
	
	public void addGlobalNormalizer( String evtSource, Normalizer norm ) {
		globalNormalizers.put( evtSource, norm );
	}

	/*
	 * Looks for global normalizer to see if it overrides the useAlertKey setting
	 */
	public Boolean getUseAlertKey( String evtSource ) {
		Boolean retval = null;
		
		Normalizer norm = globalNormalizers.get( evtSource );
		if ( norm != null ) 
			retval = norm.getUseAlertKey();
	
		return retval;
	}
	
	//JJM 2026-07-18 - Add ability to find a particular column map
	public ColumnMap findColumnMap( String colName ) {
		ColumnMap retval = null;
		
		for ( ColumnMap map : columnMaps ) {
			if ( map.fromCol.equals( colName )) {
				retval = map;
				break;
			}
		}
		
		return retval;
	}
	
	public Map<String,String> getDefaults() {
		return defaultVals;
	}
	
	public String getID() {
		return id;
	}

	public Class getProcClass() {
		return processorClass;
	}

	public String getProduct() {
		return mdrProduct;
	}
	
	public String getCohortID() {
		return cohortID;
	}
	
	public String getTASKey() { 
		return tasKey;
	}
	
	public boolean isPostOK() {
		return postok;
	}
	
	public boolean postJarvisInv() {
		return jarvisInv;
	}

	public boolean postInv() {
		return postInv;
	}
	
	public String getApiEndpoint() {
		return apiEndpoint;
	}
	
	public String getTasEndpoint() {
		return tasEndpoint;
	}
	
	public List<Element> getListeners() {
		return listeners;
	}
	
	public boolean isForwardOk() {
		return forwardok;
	}
	
	public String getForwardEndpoint() {
		return forwardEndpoint;
	}

} // end ConnectorConfig
