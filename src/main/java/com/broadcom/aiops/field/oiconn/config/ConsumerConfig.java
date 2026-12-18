package com.broadcom.aiops.field.oiconn.config;

import java.io.*;
import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.annotation.*;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.data.*;

public class ConsumerConfig {

	static final String[] requiredFields = new String[] { "id", "type", "active", "configfile", "datacategories" };
	static final String[] fileRequiredFields = new String[] { "id", "type", "active" };
	static final String[] requiredMetricFields = new String[] { "configfile", "polltypes" };
	
	private static Logger logger = LoggerFactory.getLogger( ConsumerConfig.class );
	private static ObjectMapper mapper = new ObjectMapper();
	
	private ConsumerType consumerType;
	private String id, type, configFileName, endpoint;
	private ObjectNode loginObj, settingsNode, dataCategoriesObj;
	private JsonObject settingsObj;
	private boolean active;
	private ObjectNode jsonObj;
	private File configFile = null;
	private DataSourceConfig collectorCfg;
	private Map<DataCategory, DataCategoryPollConfig> dataCategoryConfigMap = new HashMap<DataCategory,DataCategoryPollConfig>();
	private List<String> metricPollTypes = new ArrayList<String>();
	private boolean logPayloads;
	private PolledInvRepo invRepo;
	private boolean configOnly = false;
	
	public ConsumerConfig() {
	}
	
	public static ConsumerConfig parse( ObjectNode node, boolean isConfigOnly ) throws InvalidConfigurationException {
		ConsumerConfig config = null;
		
		try { 
			config = mapper.treeToValue( node, ConsumerConfig.class );
			config.setJson( node );
			config.setConfigOnly( isConfigOnly );
		}
		catch ( Exception ex ) {
			throw new InvalidConfigurationException( "Error parsing oiconfig", ex );
		}

		if ( config != null )
			config.validate();
		
		return config;
	}
		
	public void validate() throws InvalidConfigurationException  {
		String invalidMsg = "";
		
		logger.debug( "Validating Consumer Config " + id );
		
		String missingFields;
		if ( type != null && "file".equalsIgnoreCase( type ) )
			missingFields = Utils.validateNotNull( jsonObj, fileRequiredFields );
		else
			missingFields = Utils.validateNotNull( jsonObj, requiredFields );
	
		if ( !missingFields.isEmpty() )
			invalidMsg = "Missing fields for consumer object '" + missingFields + "'";
		else {
			if ( !("file".equalsIgnoreCase( type )) ) {
				if ( isActive() && !configFileFound() )
					invalidMsg = "Unable to locate config file '" + configFileName + "'" ;
				else {
					try {
						consumerType = ConsumerType.valueOf( type.toUpperCase() );
					}
					catch ( IllegalArgumentException ex ) {
						throw new InvalidConfigurationException( "Invalid consumer type - " + type );
					}
				}
			}
			else {
				try {
					consumerType = ConsumerType.valueOf( type.toUpperCase() );
				}
				catch ( IllegalArgumentException ex ) {
					throw new InvalidConfigurationException( "Invalid consumer type - " + type );
				}
			}
		}
		
		if ( !invalidMsg.isEmpty() ) 
			throw new InvalidConfigurationException( invalidMsg );

		// Get Poll Configs by Data Category
		if ( dataCategoriesObj == null )
			dataCategoriesObj = mapper.createObjectNode();
		Iterator<String> categoryNames = dataCategoriesObj.fieldNames();
		while ( categoryNames.hasNext() ) {
			String catName = categoryNames.next();
			try {
				ObjectNode settings = (ObjectNode) dataCategoriesObj.get( catName );
				if ( settings == null )
					continue;
				
				DataCategory cat = DataCategory.valueOf( catName.toUpperCase() );
				//boolean isEnabled = settings.get( "enabled" ).asBoolean();
				//if ( isEnabled ) {
					DataCategoryPollConfig pollCfg = new DataCategoryPollConfig( cat, settings );
					logger.info( "Created " + cat + " consumer config");
					dataCategoryConfigMap.put( cat, pollCfg );
				//}
				//else {
				//	logger.trace( cat + " not enabled for polling" );
				//}
			}
			catch ( Exception ex ) {
				throw new InvalidConfigurationException( "Error parsing data categories - " + ex.getMessage(), ex );
			}
		}
		
		logger.trace( "Poll configuration categories: " + dataCategoryConfigMap.keySet().toString() );
			
		//Data Category validation
		if ( isEnabled( DataCategory.METRICS )) {
			JsonObject catSettings = getPollConfig( DataCategory.METRICS ).getSettings();
			String missingMetFields = Utils.validateNotNull( catSettings.getNode(), requiredMetricFields );
			
			if ( !missingMetFields.isEmpty() ) {
				invalidMsg = "Missing metrics fields '" + missingFields + "'";
				throw new InvalidConfigurationException( invalidMsg );
			}
			
			metricPollTypes = catSettings.getAsList( "polltypes" );
		}
		
		// Convert Settings and pollIntervals to Props
		//settings = Utils.getPropsFromJson( settingsNode );
		settingsObj = new JsonObject( settingsNode );
		if ( settingsNode != null ) {
			//logPayloads = Utils.parseBoolean( Utils.getJsonProperty( settingsObj, "invlog" ), false );
			logPayloads = settingsObj.getAsBool( "invlog", false );
		}
		logger.debug( "logpayloads = " + logPayloads );
	}
	
	boolean configFileFound() {
		configFile = ConfigUtils.locateConfigFile( configFileName );
		
		return ( configFile != null );
	}
	
	public String toString() {
		return id + " - { active: " + isActive() + ", type: " + getType() + ", configFile: " + getConfigfile() + " }";
	}
	
	public void setCollectorConfig( DataSourceConfig cfg ) {
		collectorCfg = cfg;
	}

	public String getProduct() {
		return collectorCfg.getProduct();
	}
	
	public DataSourceConfig getCollectorConfig() {
		return collectorCfg;
	}

	public DataCategoryPollConfig getPollConfig( DataCategory cat ) {
		return dataCategoryConfigMap.get( cat );
	}
	
	public PolledInvRepo createRepo( String product ) {
		invRepo = new PolledInvRepo( this, product );

		return invRepo;
	}
	
	public void setJson( ObjectNode node ) {
		jsonObj = node;
	}
	
	public String getId() {
	    return id;
	}

	public void setId(String id) {
	    this.id = id;
	}

	public String getType() {
	    return type;
	}

	public void setType(String type) {
	    this.type = type;
	}

	public String getConfigfile() {
	    return configFileName;
	}

	public void setConfigfile(String configFileName) {
	    this.configFileName = configFileName;
	}

	public String getEndpoint() {
	    return endpoint;
	}

	public void setEndpoint(String endpoint) {
	    this.endpoint = endpoint;
	}

	public ObjectNode getLogin() {
	    return loginObj;
	}

	public void setLogin(ObjectNode login) {
	    this.loginObj = login;
	}

	public JsonObject getSettings() {
	    return settingsObj;
	}
	
	public String getSetting( String setting ) {
		return settingsObj.get( setting, null );
	}

	public void setSettings(ObjectNode settings) {
	    this.settingsNode = settings;
	}
	
	public boolean isActive() {
	    return active;
	}

	public void setActive(boolean active) {
	    this.active = active;
	}
	
	@JsonProperty( "datacategories" )
	public void setDatacategories( ObjectNode categories ) {
		dataCategoriesObj = categories;
	}
	
	@JsonProperty( "datacategories" )
	public ObjectNode getDataCategories() {
		return dataCategoriesObj;
	}
	
	public boolean logPayloads() {
		return logPayloads;
	}
	
	public PolledInvRepo getRepo() {
		return invRepo;
	}

	public List<String> getMetricPollTypes() {
		return metricPollTypes;
	}
	
	public void setConfigOnly( boolean flag ) {
		configOnly = flag;
	}
	
	public boolean isConfigOnly() {
		return configOnly;
	}
	
	public boolean isEnabled( DataCategory cat ) {
		boolean retval = false;
		
		DataCategoryPollConfig cfg = dataCategoryConfigMap.get( cat );
		
		if ( cfg != null )
			retval = cfg.isEnabled();
		
		return retval;
	}
}
