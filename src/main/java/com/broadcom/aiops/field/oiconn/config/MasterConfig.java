package com.broadcom.aiops.field.oiconn.config;

import java.io.*;
import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.databind.*; 
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.dataformat.yaml.*;
import com.fasterxml.jackson.core.*;

import org.jdom2.*;

import com.broadcom.aiops.field.oiconn.*;
import com.broadcom.aiops.field.utils.*;


public class MasterConfig {

	Logger logger = LoggerFactory.getLogger( MasterConfig.class );
	
	String configFileName;
	boolean isFileConsumer, isPostOk = false;
	Document configDoc;
	JsonNode configRoot;
	Element docRoot;
	Properties settings = new Properties();
	Map<String,List<PayloadFilter>> inputFilterMap = new HashMap<String,List<PayloadFilter>>();
	//Map<String,List<OldNormalizationRule>> normRulesByType = new HashMap<String,List<OldNormalizationRule>>();
	OIConfig oiConfig;
	List<ConsumerConfig> consumerConfigs = new ArrayList<ConsumerConfig>();
	Map<String,DataSourceConfig> collectorMap = new HashMap<String,DataSourceConfig>();
	
	double ttlDays = 7;
	
	public MasterConfig( String _fileName ) throws InvalidConfigurationException {
		configFileName = _fileName;
		configRoot = ConfigUtils.loadAndParseYaml( _fileName );
	}

	public void loadConfig() throws InvalidConfigurationException {
		Set<String> collectorConfigFiles = new HashSet<String>();

		ObjectNode settingsObj = (ObjectNode )configRoot.get( "settings" );
		settings = Utils.getPropsFromJson( settingsObj );
		boolean isConfigOnly = Utils.parseBoolean( settings.getProperty( "configonly" ), false );
		if ( isConfigOnly )
			logger.info( "Running in configonly mode - consumers will not poll");
		
		// Basic parsing succeeded, now validate required objects
		ObjectNode oiConfigNode = (ObjectNode) configRoot.get( "oiconfig" );
		if ( oiConfigNode == null ) 
			logger.warn( "Missing 'oiconfig' entry - Posting to OI will be disabled" );
		else {
			oiConfig = OIConfig.parse( oiConfigNode );
			logger.info( "OI endpoint - " + oiConfig.getTasEndpoint() + ", postOK = " + oiConfig.isPostok() );
		}
		
		ArrayNode consumerArr = (ArrayNode) configRoot.get( "consumers" );
		if ( consumerArr == null )
			throw new InvalidConfigurationException( "No 'consumers' found - nothing to do" );
		
		// Parse Consumers
		for ( JsonNode o : consumerArr ) {
			ConsumerConfig consCfg = ConsumerConfig.parse( (ObjectNode) o, isConfigOnly );
			logger.info( "Loaded consumer definition " + consCfg.toString() );
			logger.debug( "Settings: " + consCfg.getSettings().toStringRaw() );
			consumerConfigs.add( consCfg );
			
			if ( consCfg.isActive() ) {
				try {
					// Atach and parse collector config
					String cfgFile = consCfg.getConfigfile();
					//DataSourceConfig collCfg = collectorMap.get( cfgFile );
					//if ( collCfg == null ) {
					
					// Instantiate the correct implementing class based on the consumer type
					logger.info( "Loading " + consCfg.getType() + " collector config from " + cfgFile );
					DataSourceConfig collCfg = ConsumerType.createConfigObj( consCfg.getType(), consCfg );
					collCfg.loadConfig();
					
					consCfg.setCollectorConfig( collCfg );
					consCfg.createRepo( collCfg.getProduct() );
				}
				catch ( Exception ex ) {
					if ( !( ex instanceof InvalidConfigurationException ) )
						logger.error( "Caught exception " + ex.getMessage(), ex );
					throw new InvalidConfigurationException( "Error loading data source configuration " + ex.getMessage(), ex );
				}
			}
			else {
				logger.info( "Consumer " + consCfg.getId() + " not active - skipping" );
			}
		}
	}
	
	public String getSetting( String name, String defval ) {
		String retval = getSetting( name );
		if ( retval == null )
			retval = defval;
		
		return retval;
	}
	
	
	public String getSetting( String name ) {
		return (String) settings.get( name );
	}
	
	public Integer getSettingAsInt( String name, Integer defval ) {
		Integer retval = getSettingAsInt( name );
		if ( retval == null )
			retval = defval;
		
		return retval;
	}
	
	public Integer getSettingAsInt( String name ) {
		String strVal = getSetting( name );
		Integer retval = null;
		
		if ( strVal != null ) {
			try {
				retval = Integer.parseInt( strVal );
			}
			catch ( NumberFormatException ex ) {
				logger.warn( "Invalid value passed for setting '" + name );
			}
		}
		
		return retval;
	}
	
	public boolean getSettingAsBool( String name, boolean defval ) {
		boolean retval;
		String strval = getSetting( name );
		retval = Utils.parseBoolean( strval, defval );
			
		return retval;
	}
	
	
	public boolean isPostOk() {
		return oiConfig.postOk;
	}
	
	public boolean getIsFileConsumer() {
		return isFileConsumer;
	}
	
	public OIConfig getOIConfig() {
		return oiConfig;
	}
	
	public Element getTag( String tag ) {
		return docRoot.getChild( tag );
	}
	
	public List<ConsumerConfig> getConsumers() {
		return consumerConfigs;
	}
	
	public List<ConsumerConfig> getActiveConsumers() {
		List<ConsumerConfig> retval = new ArrayList<ConsumerConfig>();
		for ( ConsumerConfig cfg : consumerConfigs )
			if ( cfg.isActive() )
				retval.add( cfg );
		return retval;
	}

	public double getTasTtlDays() {
		Integer ttlMins = getSettingAsInt( "tas_ttl_mins" );
		if ( ttlMins != null )
			ttlDays = ttlMins / 60.0 / 24.0;
		else
			ttlDays = 7.0;
			
		return ttlDays;
	}
	
}
