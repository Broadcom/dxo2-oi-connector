package com.broadcom.aiops.field.oiconn.config;

import java.io.File;
import java.util.*;

import org.slf4j.*;

import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*; 
import com.fasterxml.jackson.databind.node.*;
import com.fasterxml.jackson.dataformat.yaml.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import com.broadcom.aiops.field.utils.*;
import com.broadcom.aiops.field.datautils.*;
import com.broadcom.aiops.field.oiconn.data.DataCategory;

public class DataSourceConfig {
	
	public static Logger logger = LoggerFactory.getLogger( DataSourceConfig.class );
	
	static final String[] rootFields = new String[] { "id", "product" };
	static JsonNodeFactory nf = JsonNodeFactory.instance;
	
	String id, product;
	
	protected Map<DataCategory,MdrDataProcessorConfig> dataProcessors = new HashMap<DataCategory,MdrDataProcessorConfig>();
	protected ConsumerConfig consCfg;

	JsonNode configRoot;
	JsonObject settingsObj;
	
	public DataSourceConfig( ConsumerConfig config ) throws InvalidConfigurationException {
		consCfg = config;
		String configFileName = consCfg.getConfigfile(); 
		configRoot = ConfigUtils.loadAndParseYaml( configFileName );

		String missingFields = Utils.validateNotNull( (ObjectNode) configRoot, rootFields );
		
		if ( !missingFields.isEmpty() )
			throw new InvalidConfigurationException( "Missing " + missingFields + " in " + configFileName );
		
		id = configRoot.get( "id" ).asText();
		product = configRoot.get( "product" ).asText();
	}

	protected void loadConfig() throws InvalidConfigurationException {
		try {
			for ( DataCategory cat : DataCategory.values() ) {
				JsonNode objNode = configRoot.get( cat.toString().toLowerCase() );
				if ( objNode != null ) {
					logger.info( "Adding " + cat.toString() + " processor config" );
					MdrDataProcessorConfig dpCfg = new MdrDataProcessorConfig( product, cat, objNode );
					dataProcessors.put( cat, dpCfg );
				}
			}
			
			JsonNode node = configRoot.get( "settings" );
			if ( node == null )
				node = nf.objectNode();
			
			settingsObj = new JsonObject( (ObjectNode) node );
			
		}
		catch ( Exception ex ) {
			logger.error( "Error parsing data source " + ex.getMessage(), ex );
			throw new InvalidConfigurationException( "Faliure loading configuration" );
		}
	}
	
	public String getId() {
		return id;
	}
	
	public String getProduct() {
		return product;
	}
	
	public JsonObject getSettings() {
		return settingsObj;
	}
	
	public MdrDataProcessorConfig getDPConfigForType( DataCategory cat ) {
		return dataProcessors.get( cat );
	}
	
	
}
